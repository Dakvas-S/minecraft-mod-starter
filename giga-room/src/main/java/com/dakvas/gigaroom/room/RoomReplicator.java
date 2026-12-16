package com.dakvas.gigaroom.room;

import com.dakvas.gigaroom.GigaRoomMod;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Giga Room — бесконечная комната-ловушка.
 *
 * <p>Ловушка активируется касанием блока {@code gigaroom:purple_light}. Игрок
 * телепортируется в пустое измерение {@code gigaroom:void} внутрь комнаты
 * 7×7×7 (воздух, 1–3 факела на полу или стенах). Вокруг комнаты в сетке с шагом 8 (комната 7 + общая стена 1)
 * генерируются 6 соседних комнат. Пространство между комнатами заполняется
 * случайными каменными блоками палитрой моста/колонн, внешние грани и рёбра —
 * бедроком. Когда игрок прокапывает стену в соседнюю комнату, для неё
 * достраиваются недостающие соседние комнаты; старые комнаты не заменяются.</p>
 *
 * <p>Ловушка не проверяется каждый тик: расширение комнат запускается событием
 * разрушения блока ({@link PlayerBlockBreakEvents#AFTER}). Единственный выход —
 * смерть (или выход из мира): сгенерированные блоки стираются в воздух.</p>
 */
public final class RoomReplicator {
	public static final ResourceKey<Level> VOID_DIMENSION = ResourceKey.create(
			Registries.DIMENSION,
			Identifier.fromNamespaceAndPath(GigaRoomMod.MOD_ID, "void")
	);

	private static final int ROOM_SIZE = 7;          // 7x7x7 interior
	private static final int ROOM_CENTER = ROOM_SIZE / 2;
	private static final int PITCH = ROOM_SIZE + 1;  // room (7) + shared wall (1)
	private static final int SHELL_MIN = -1;         // 1-block shell around interior
	private static final int SHELL_MAX = ROOM_SIZE;  // offsets -1..7 relative to interior min

	private static final BlockState AIR = Blocks.AIR.defaultBlockState();
	private static final BlockState BEDROCK = Blocks.BEDROCK.defaultBlockState();
	private static final BlockState TORCH = Blocks.TORCH.defaultBlockState();
	private static final BlockState[] PALETTE = {
			Blocks.POLISHED_DIORITE.defaultBlockState(),
			Blocks.CALCITE.defaultBlockState(),
			Blocks.SMOOTH_QUARTZ.defaultBlockState(),
			Blocks.QUARTZ_BLOCK.defaultBlockState(),
			Blocks.WHITE_CONCRETE.defaultBlockState(),
			Blocks.STRIPPED_PALE_OAK_WOOD.defaultBlockState(),
			Blocks.STRIPPED_PALE_OAK_LOG.defaultBlockState()
	};
	private static final int[] WEIGHTS = {4, 3, 2, 2, 2, 2, 1};

	private static final Map<UUID, Trap> TRAPS = new ConcurrentHashMap<>();
	private static final Set<UUID> PENDING_ACTIVATIONS = ConcurrentHashMap.newKeySet();

	private RoomReplicator() {
	}

	/** Room lattice cell; world interior min = base + cell * PITCH. */
	private record RoomCell(int x, int y, int z) {
	}

	/** Active trap for one player. */
	private static final class Trap {
		final int baseX;
		final int baseY;
		final int baseZ;
		final Set<RoomCell> rooms = new HashSet<>();
		final Set<Long> generated = new HashSet<>();

		Trap(int baseX, int baseY, int baseZ) {
			this.baseX = baseX;
			this.baseY = baseY;
			this.baseZ = baseZ;
		}
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(RoomReplicator::onLevelTick);

		// The player died: wipe the generated rooms from the void dimension.
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				clearTrap(player.level().getServer(), player.getUUID(), "death");
			}
		});

		// The player left the world: wipe the generated rooms as well.
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
				clearTrap(server, handler.getPlayer().getUUID(), "disconnect"));

		// Trigger: digging a wall to a neighbouring room expands that room.
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) ->
				onBlockBreak(level, player, pos));
	}

	/**
	 * Queues activation from the block's {@code entityInside} callback; the actual
	 * teleport happens at the end of the level tick, outside entity movement code.
	 */
	public static void queueActivation(ServerPlayer player) {
		if (player == null || player.isSpectator() || TRAPS.containsKey(player.getUUID())) {
			return;
		}
		if (player.level().dimension().equals(VOID_DIMENSION)) {
			return;
		}
		PENDING_ACTIVATIONS.add(player.getUUID());
	}

	/**
	 * Activates the trap: teleports the player into the void dimension and
	 * generates the initial 7 rooms (the player's room plus 6 face neighbours).
	 */
	private static void activate(ServerPlayer player) {
		if (player == null || player.isSpectator()) {
			return;
		}
		if (TRAPS.containsKey(player.getUUID())) {
			return;
		}
		ServerLevel fromLevel = player.level();
		if (fromLevel.dimension().equals(VOID_DIMENSION)) {
			return;
		}

		ServerLevel voidLevel = fromLevel.getServer().getLevel(VOID_DIMENSION);
		if (voidLevel == null) {
			GigaRoomMod.LOGGER.warn("Void dimension {} is missing, room trap cancelled", VOID_DIMENSION.identifier());
			return;
		}

		BlockPos feet = player.blockPosition();
		int baseX = feet.getX() - ROOM_CENTER;
		int baseZ = feet.getZ() - ROOM_CENTER;
		int baseY = Math.max(voidLevel.getMinY() + 1, Math.min(voidLevel.getMaxY() - 1, feet.getY()));

		Vec3 target = new Vec3(baseX + ROOM_CENTER + 0.5, baseY, baseZ + ROOM_CENTER + 0.5);
		ServerPlayer moved = player.teleport(new TeleportTransition(
				voidLevel, target, Vec3.ZERO, player.getYRot(), player.getXRot(), TeleportTransition.DO_NOTHING));
		if (moved == null) {
			return;
		}

		Trap trap = new Trap(baseX, baseY, baseZ);
		TRAPS.put(moved.getUUID(), trap);

		List<RoomCell> initial = new ArrayList<>();
		initial.add(new RoomCell(0, 0, 0));
		for (Direction dir : Direction.values()) {
			initial.add(new RoomCell(dir.getStepX(), dir.getStepY(), dir.getStepZ()));
		}
		generateRooms(voidLevel, trap, initial);

		GigaRoomMod.LOGGER.info("Giga Room: trap activated for {} at {}, base=({}, {}, {})",
				moved.getName().getString(), moved.blockPosition(), baseX, baseY, baseZ);
	}

	private static void onLevelTick(ServerLevel level) {
		if (!PENDING_ACTIVATIONS.isEmpty() && !level.dimension().equals(VOID_DIMENSION)) {
			for (UUID id : new ArrayList<>(PENDING_ACTIVATIONS)) {
				if (level.getPlayerByUUID(id) instanceof ServerPlayer player) {
					PENDING_ACTIVATIONS.remove(id);
					if (!player.isSpectator() && !TRAPS.containsKey(id)) {
						activate(player);
					}
				}
			}
		}

		if (!level.dimension().equals(VOID_DIMENSION) || TRAPS.isEmpty()) {
			return;
		}
		// Fallback cleanup: traps of players that are no longer in the void level.
		List<UUID> stale = new ArrayList<>();
		for (Map.Entry<UUID, Trap> entry : TRAPS.entrySet()) {
			if (level.getPlayerByUUID(entry.getKey()) == null) {
				stale.add(entry.getKey());
			}
		}
		for (UUID id : stale) {
			clearTrap(level.getServer(), id, "left dimension");
		}
	}

	/**
	 * Trigger on block break: if the broken block borders room interiors, make
	 * sure those rooms have all 6 neighbours generated.
	 */
	private static void onBlockBreak(Level level, Player player, BlockPos pos) {
		if (!(level instanceof ServerLevel serverLevel) || !(player instanceof ServerPlayer serverPlayer)) {
			return;
		}
		if (!serverLevel.dimension().equals(VOID_DIMENSION)) {
			return;
		}
		Trap trap = TRAPS.get(serverPlayer.getUUID());
		if (trap == null) {
			return;
		}

		Set<RoomCell> touchedRooms = new HashSet<>();
		collectRoomAt(trap, pos, touchedRooms);
		for (Direction dir : Direction.values()) {
			collectRoomAt(trap, pos.relative(dir), touchedRooms);
		}
		collectRoomAt(trap, serverPlayer.blockPosition(), touchedRooms);

		Set<RoomCell> missing = new LinkedHashSet<>();
		for (RoomCell room : touchedRooms) {
			if (!trap.rooms.contains(room)) {
				continue;
			}
			for (Direction dir : Direction.values()) {
				RoomCell neighbour = new RoomCell(
						room.x() + dir.getStepX(),
						room.y() + dir.getStepY(),
						room.z() + dir.getStepZ());
				if (!trap.rooms.contains(neighbour)) {
					missing.add(neighbour);
				}
			}
		}
		if (!missing.isEmpty()) {
			int before = trap.rooms.size();
			generateRooms(serverLevel, trap, missing);
			GigaRoomMod.LOGGER.info("Giga Room: expanded rooms {} -> {}",
					before, trap.rooms.size());
		}
	}

	private static void collectRoomAt(Trap trap, BlockPos pos, Set<RoomCell> out) {
		int relX = pos.getX() - trap.baseX;
		int relY = pos.getY() - trap.baseY;
		int relZ = pos.getZ() - trap.baseZ;
		int cellX = Math.floorDiv(relX, PITCH);
		int cellY = Math.floorDiv(relY, PITCH);
		int cellZ = Math.floorDiv(relZ, PITCH);
		int localX = Math.floorMod(relX, PITCH);
		int localY = Math.floorMod(relY, PITCH);
		int localZ = Math.floorMod(relZ, PITCH);
		if (localX < ROOM_SIZE && localY < ROOM_SIZE && localZ < ROOM_SIZE) {
			out.add(new RoomCell(cellX, cellY, cellZ));
		}
	}

	/** Adds all missing cells to the trap, then fills each new room. */
	private static void generateRooms(ServerLevel level, Trap trap, Collection<RoomCell> cells) {
		List<RoomCell> fresh = new ArrayList<>();
		for (RoomCell cell : cells) {
			if (trap.rooms.add(cell)) {
				fresh.add(cell);
			}
		}
		// All new cells are known before filling, so walls shared between two
		// newly generated rooms are immediately stone rather than bedrock.
		for (RoomCell cell : fresh) {
			fillRoom(level, trap, cell);
		}
	}

	private static void fillRoom(ServerLevel level, Trap trap, RoomCell cell) {
		int minX = trap.baseX + cell.x() * PITCH;
		int minY = trap.baseY + cell.y() * PITCH;
		int minZ = trap.baseZ + cell.z() * PITCH;
		int levelMinY = level.getMinY();
		int levelMaxY = level.getMaxY();
		Map<Long, BlockState> torches = pickTorches(cell, minX, minY, minZ);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

		for (int dx = SHELL_MIN; dx <= SHELL_MAX; dx++) {
			int x = minX + dx;
			for (int dy = SHELL_MIN; dy <= SHELL_MAX; dy++) {
				int y = minY + dy;
				if (y < levelMinY || y > levelMaxY) {
					continue;
				}
				for (int dz = SHELL_MIN; dz <= SHELL_MAX; dz++) {
					int z = minZ + dz;
					pos.set(x, y, z);

					boolean interior = dx >= 0 && dx < ROOM_SIZE
							&& dy >= 0 && dy < ROOM_SIZE
							&& dz >= 0 && dz < ROOM_SIZE;

					long key = BlockPos.asLong(x, y, z);
					BlockState target;
					if (y == levelMinY || y == levelMaxY) {
						// Unbreakable world floor and roof.
						target = BEDROCK;
					} else if (interior) {
						target = AIR;
					} else {
						target = shellState(trap, cell, minX, minY, minZ, dx, dy, dz);
					}

					boolean firstTime = trap.generated.add(key);
					BlockState current = level.getBlockState(pos);
					if (target.equals(current)) {
						continue;
					}
					if (!firstTime) {
						// Old rooms are never replaced. The only allowed change is
						// opening a new passage: a frontier bedrock wall becomes stone
						// when the room behind it is generated.
						if (!current.equals(BEDROCK) || target.equals(BEDROCK)) {
							continue;
						}
					}
					level.setBlock(pos, target, 3);
				}
			}
		}

		// Torches are placed after the room blocks so their support walls/floor exist.
		for (Map.Entry<Long, BlockState> entry : torches.entrySet()) {
			BlockPos p = BlockPos.of(entry.getKey());
			pos.set(p.getX(), p.getY(), p.getZ());
			if (level.getBlockState(pos).isAir()) {
				level.setBlock(pos, entry.getValue(), 3);
			}
		}
	}

	/**
	 * Picks 1..3 distinct torches for a room: each is either a standing torch on
	 * the floor or a wall torch on one of the four walls (at a random side, cell
	 * along the wall and height). Deterministic per room position. In the
	 * starting room the player's spawn cell is kept free.
	 */
	private static Map<Long, BlockState> pickTorches(RoomCell cell, int minX, int minY, int minZ) {
		long seed = minX * 0x9E3779B97F4A7C15L
				^ minY * 0xC2B2AE3D27D4EB4FL
				^ minZ * 0x165667B19E3779F9L;
		java.util.Random random = new java.util.Random(seed);
		int count = 1 + random.nextInt(3);
		Map<Long, BlockState> picked = new HashMap<>();
		while (picked.size() < count) {
			int lx;
			int ly;
			int lz;
			BlockState state;
			if (random.nextBoolean()) {
				// Standing torch on the floor.
				lx = random.nextInt(ROOM_SIZE);
				ly = 0;
				lz = random.nextInt(ROOM_SIZE);
				if (cell.x() == 0 && cell.y() == 0 && cell.z() == 0
						&& lx == ROOM_CENTER && lz == ROOM_CENTER) {
					continue;
				}
				state = TORCH;
			} else {
				// Wall torch: pick one of the four walls, a cell along it and a height.
				int side = random.nextInt(4);
				int along = random.nextInt(ROOM_SIZE);
				ly = 1 + random.nextInt(ROOM_SIZE - 2);
				switch (side) {
					case 0 -> {
						// West wall at local x=-1: torch sits at x=0 and faces east.
						lx = 0;
						lz = along;
						state = Blocks.WALL_TORCH.defaultBlockState()
								.setValue(WallTorchBlock.FACING, Direction.EAST);
					}
					case 1 -> {
						// East wall at local x=ROOM_SIZE: torch at x=ROOM_SIZE-1 faces west.
						lx = ROOM_SIZE - 1;
						lz = along;
						state = Blocks.WALL_TORCH.defaultBlockState()
								.setValue(WallTorchBlock.FACING, Direction.WEST);
					}
					case 2 -> {
						// North wall at local z=-1: torch sits at z=0 and faces south.
						lx = along;
						lz = 0;
						state = Blocks.WALL_TORCH.defaultBlockState()
								.setValue(WallTorchBlock.FACING, Direction.SOUTH);
					}
					default -> {
						// South wall at local z=ROOM_SIZE: torch at z=ROOM_SIZE-1 faces north.
						lx = along;
						lz = ROOM_SIZE - 1;
						state = Blocks.WALL_TORCH.defaultBlockState()
								.setValue(WallTorchBlock.FACING, Direction.NORTH);
					}
				}
			}
			long key = BlockPos.asLong(minX + lx, minY + ly, minZ + lz);
			picked.putIfAbsent(key, state);
		}
		return picked;
	}

	/**
	 * Material of a shell block around a room.
	 *
	 * <ul>
	 *   <li>Face slab facing an already generated room: random stone palette
	 *       (diggable wall between rooms).</li>
	 *   <li>Face slab facing ungenerated space: bedrock (outer face).</li>
	 *   <li>Edges and corners between rooms: bedrock, so diagonal ungenerated
	 *       rooms are never visible and cannot be reached.</li>
	 * </ul>
	 */
	private static BlockState shellState(Trap trap, RoomCell cell,
			int minX, int minY, int minZ, int dx, int dy, int dz) {
		boolean bx = dx == SHELL_MIN || dx == SHELL_MAX;
		boolean by = dy == SHELL_MIN || dy == SHELL_MAX;
		boolean bz = dz == SHELL_MIN || dz == SHELL_MAX;
		int boundaryAxes = (bx ? 1 : 0) + (by ? 1 : 0) + (bz ? 1 : 0);
		if (boundaryAxes >= 2) {
			return BEDROCK;
		}

		int nx = cell.x();
		int ny = cell.y();
		int nz = cell.z();
		if (dx == SHELL_MIN) {
			nx--;
		} else if (dx == SHELL_MAX) {
			nx++;
		}
		if (dy == SHELL_MIN) {
			ny--;
		} else if (dy == SHELL_MAX) {
			ny++;
		}
		if (dz == SHELL_MIN) {
			nz--;
		} else if (dz == SHELL_MAX) {
			nz++;
		}

		RoomCell neighbour = new RoomCell(nx, ny, nz);
		if (trap.rooms.contains(neighbour)) {
			return palette(minX + dx, minY + dy, minZ + dz);
		}
		return BEDROCK;
	}

	private static void clearTrap(MinecraftServer server, UUID id, String reason) {
		PENDING_ACTIVATIONS.remove(id);
		Trap trap = TRAPS.remove(id);
		if (trap == null || server == null) {
			return;
		}
		ServerLevel level = server.getLevel(VOID_DIMENSION);
		if (level == null) {
			return;
		}
		int cleared = clearGenerated(level, trap);
		GigaRoomMod.LOGGER.info("Giga Room: trap cleared ({}), {} blocks wiped in void dimension", reason, cleared);
	}

	/**
	 * Wipes every block generated by the trap (air interior included, so player
	 * modifications inside the rooms are removed too) in the void dimension.
	 */
	private static int clearGenerated(ServerLevel level, Trap trap) {
		BlockState air = Blocks.AIR.defaultBlockState();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int cleared = 0;
		for (long key : trap.generated) {
			BlockPos p = BlockPos.of(key);
			// Make sure the chunk is loaded before touching it.
			level.getChunk(p.getX() >> 4, p.getZ() >> 4);
			pos.set(p.getX(), p.getY(), p.getZ());
			if (!level.getBlockState(pos).isAir()) {
				level.setBlock(pos, air, 3);
				cleared++;
			}
		}
		trap.generated.clear();
		trap.rooms.clear();
		return cleared;
	}

	/** Deterministic weighted random stone mix; same palette as Giga Bridge/Columns. */
	private static BlockState palette(int x, int y, int z) {
		int total = 0;
		for (int weight : WEIGHTS) {
			total += weight;
		}
		long h = x * 0x9E3779B97F4A7C15L;
		h ^= y * 0xC2B2AE3D27D4EB4FL;
		h ^= z * 0x165667B19E3779F9L;
		h ^= h >>> 29;
		h *= 0xBF58476D1CE4E5B9L;
		h ^= h >>> 32;
		h *= 0x94D049BB133111EBL;
		h ^= h >>> 29;
		int v = Math.floorMod(h, total);
		int acc = 0;
		for (int i = 0; i < WEIGHTS.length; i++) {
			acc += WEIGHTS[i];
			if (v < acc) {
				return PALETTE[i];
			}
		}
		return PALETTE[0];
	}
}
