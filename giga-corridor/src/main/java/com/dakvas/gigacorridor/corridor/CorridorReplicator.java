package com.dakvas.gigacorridor.corridor;

import com.dakvas.gigacorridor.GigaCorridorMod;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Giga Corridor.
 *
 * <ol>
 *   <li>One-time detection: a player inside a closed 1x2 corridor (doors at both
 *       ends, solid floor/ceiling/walls) activates the trap. Detection stops.</li>
 *   <li>The original corridor is captured block-by-block (floor, ceiling, both
 *       walls for every column between the doors, plus the door states).</li>
 *   <li>The player is teleported into the empty void dimension
 *       ({@code gigacorridor:void}) at the same coordinates; the client fades
 *       the screen. Around him a 17x17x17 cube (radius 8) is filled with the
 *       captured corridor pattern.</li>
 *   <li>The cube follows the player: only cells entering the cube for the first
 *       time are generated; previously generated cells are never overwritten.</li>
 *   <li>There is no escape check: the only way out is death (respawn moves the
 *       player back to the overworld and the trap is cleaned up).</li>
 * </ol>
 */
public final class CorridorReplicator {
	public static final ResourceKey<Level> VOID_DIMENSION = ResourceKey.create(
			Registries.DIMENSION,
			Identifier.fromNamespaceAndPath(GigaCorridorMod.MOD_ID, "void")
	);

	private static final int RADIUS = 8;              // cube half-size: 17x17x17
	private static final int CHECK_INTERVAL = 10;     // ticks between detection attempts
	private static final int IDLE_RECHECK = 20;       // recheck a standing player at least this often
	private static final int MAX_DOOR_SEARCH = 64;

	private static final int NO_DOOR = Integer.MIN_VALUE;

	/**
	 * Doors whose top and bottom textures are fully opaque (checked against the
	 * vanilla 26.1.2 textures — no transparent pixels, so the outside world is not
	 * visible through them). Doors with window holes (oak, acacia, cherry, copper,
	 * iron, jungle, bamboo and all modded doors) are not accepted.
	 */
	private static final Set<net.minecraft.world.level.block.Block> OPAQUE_DOORS = Set.of(
			Blocks.BIRCH_DOOR,
			Blocks.SPRUCE_DOOR,
			Blocks.DARK_OAK_DOOR,
			Blocks.MANGROVE_DOOR,
			Blocks.PALE_OAK_DOOR,
			Blocks.CRIMSON_DOOR,
			Blocks.WARPED_DOOR
	);

	private static final Map<UUID, Trap> TRAPS = new ConcurrentHashMap<>();
	private static final Map<UUID, BlockPos> LAST_CHECK_POS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_CHECK_TIME = new ConcurrentHashMap<>();

	private CorridorReplicator() {
	}

	/** Active trap for one player: captured corridor template + cube state. */
	private static final class Trap {
		ResourceKey<Level> dimension;
		final boolean xAxis;
		final int anchor;
		final int period;
		final int sideOrigin;
		final int floorY;
		final BlockState leftLower;
		final BlockState leftUpper;
		final BlockState rightLower;
		final BlockState rightUpper;
		/** Per column between the doors (period cells, r = 0 is a door column). */
		final BlockState[] floor;
		final BlockState[] ceiling;
		final BlockState[] wallLeftLower;
		final BlockState[] wallLeftUpper;
		final BlockState[] wallRightLower;
		final BlockState[] wallRightUpper;
		final Set<Long> generated = new HashSet<>();
		BlockPos center;

		Trap(ResourceKey<Level> dimension, boolean xAxis, int anchor, int period, int sideOrigin, int floorY,
				BlockState leftLower, BlockState leftUpper, BlockState rightLower, BlockState rightUpper,
				BlockState[] floor, BlockState[] ceiling,
				BlockState[] wallLeftLower, BlockState[] wallLeftUpper,
				BlockState[] wallRightLower, BlockState[] wallRightUpper, BlockPos center) {
			this.dimension = dimension;
			this.xAxis = xAxis;
			this.anchor = anchor;
			this.period = period;
			this.sideOrigin = sideOrigin;
			this.floorY = floorY;
			this.leftLower = leftLower;
			this.leftUpper = leftUpper;
			this.rightLower = rightLower;
			this.rightUpper = rightUpper;
			this.floor = floor;
			this.ceiling = ceiling;
			this.wallLeftLower = wallLeftLower;
			this.wallLeftUpper = wallLeftUpper;
			this.wallRightLower = wallRightLower;
			this.wallRightUpper = wallRightUpper;
			this.center = center;
		}
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(CorridorReplicator::onLevelTick);

		// The player died: wipe the generated corridor from the void dimension.
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				clearTrap(player.level().getServer(), player.getUUID(), "death");
			}
		});

		// The player left the world: wipe the generated corridor as well.
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
				clearTrap(server, handler.getPlayer().getUUID(), "disconnect"));
	}

	/**
	 * Removes the trap of a player and wipes every block it generated in the void
	 * dimension. Safe to call multiple times.
	 */
	private static void clearTrap(MinecraftServer server, UUID id, String reason) {
		Trap trap = TRAPS.remove(id);
		LAST_CHECK_POS.remove(id);
		LAST_CHECK_TIME.remove(id);
		if (trap == null || server == null) {
			return;
		}
		ServerLevel level = server.getLevel(VOID_DIMENSION);
		if (level == null) {
			return;
		}
		int cleared = clearGenerated(level, trap);
		GigaCorridorMod.LOGGER.info("Giga Corridor: trap cleared ({}), {} blocks wiped in void dimension", reason, cleared);
	}

	private static void onLevelTick(ServerLevel level) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

		// Fallback cleanup: traps of players that are no longer in this level.
		List<UUID> stale = new ArrayList<>();
		for (Map.Entry<UUID, Trap> entry : TRAPS.entrySet()) {
			Trap trap = entry.getValue();
			if (trap.dimension.equals(level.dimension()) && level.getPlayerByUUID(entry.getKey()) == null) {
				stale.add(entry.getKey());
			}
		}
		for (UUID id : stale) {
			clearTrap(level.getServer(), id, "left dimension");
		}

		// Copy: teleporting a player modifies the level's player list.
		List<ServerPlayer> players = new ArrayList<>(level.players());
		long gameTime = level.getGameTime();
		boolean isVoid = level.dimension().equals(VOID_DIMENSION);

		for (ServerPlayer player : players) {
			if (player.isSpectator() && !TRAPS.containsKey(player.getUUID())) {
				continue;
			}
			UUID id = player.getUUID();
			Trap trap = TRAPS.get(id);
			if (trap != null) {
				if (trap.dimension.equals(level.dimension())) {
					updateTrap(level, player, trap, pos);
				}
			} else if (!isVoid && gameTime % CHECK_INTERVAL == 0 && shouldCheck(player, id, gameTime)) {
				Trap activated = detect(level, player, pos);
				if (activated != null) {
					activate(level, player, activated, pos);
				}
			}
		}
	}

	/** Cheap re-check throttle: skip if the player stands still and was checked recently. */
	private static boolean shouldCheck(ServerPlayer player, UUID id, long gameTime) {
		BlockPos current = player.blockPosition();
		BlockPos last = LAST_CHECK_POS.get(id);
		Long lastTime = LAST_CHECK_TIME.get(id);
		boolean moved = last == null || !last.equals(current);
		boolean due = lastTime == null || gameTime - lastTime >= IDLE_RECHECK;
		if (!moved && !due) {
			return false;
		}
		LAST_CHECK_POS.put(id, current.immutable());
		LAST_CHECK_TIME.put(id, gameTime);
		return true;
	}

	/**
	 * Step 2-3: teleport the player into the void dimension and build the first
	 * cube around him. From now on the detection never runs for this player.
	 */
	private static void activate(ServerLevel fromLevel, ServerPlayer player, Trap trap, BlockPos.MutableBlockPos pos) {
		ServerLevel voidLevel = fromLevel.getServer().getLevel(VOID_DIMENSION);
		if (voidLevel == null) {
			GigaCorridorMod.LOGGER.warn("Void dimension {} is missing, corridor trap cancelled", VOID_DIMENSION.identifier());
			return;
		}
		Vec3 target = new Vec3(player.getX(), player.getY(), player.getZ());
		ServerPlayer moved = player.teleport(new TeleportTransition(
				voidLevel, target, Vec3.ZERO, player.getYRot(), player.getXRot(), TeleportTransition.DO_NOTHING));
		if (moved == null) {
			return;
		}

		trap.dimension = VOID_DIMENSION;
		trap.center = moved.blockPosition().immutable();
		TRAPS.put(moved.getUUID(), trap);
		LAST_CHECK_POS.remove(moved.getUUID());
		LAST_CHECK_TIME.remove(moved.getUUID());

		GigaCorridorMod.LOGGER.info("Giga Corridor: trap activated for {} in {} at {}, axis={}, period={}",
				moved.getName().getString(), VOID_DIMENSION.identifier(), trap.center,
				trap.xAxis ? "X" : "Z", trap.period);

		fillCube(voidLevel, trap, pos);
	}

	/** Step 4: the cube follows the player. There is no escape check — only death frees the player. */
	private static void updateTrap(ServerLevel level, ServerPlayer player, Trap trap, BlockPos.MutableBlockPos pos) {
		BlockPos feet = player.blockPosition();
		if (!feet.equals(trap.center)) {
			trap.center = feet.immutable();
			fillCube(level, trap, pos);
		}
	}

	/**
	 * Wipes every block generated by the trap (corridor + bedrock layers) in the
	 * void dimension, returning the number of removed blocks. Chunks are loaded on
	 * demand so the clearing also works after the player has left the dimension.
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
		return cleared;
	}

	/**
	 * Generates the corridor in the cube around {@code trap.center}. Only cells
	 * that were never generated before are touched; everything else stays as-is.
	 */
	private static void fillCube(ServerLevel level, Trap trap, BlockPos.MutableBlockPos pos) {
		BlockPos center = trap.center;
		int minY = level.getMinY();
		int maxY = level.getMaxY();

		for (int dx = -RADIUS; dx <= RADIUS; dx++) {
			int x = center.getX() + dx;
			for (int dz = -RADIUS; dz <= RADIUS; dz++) {
				int z = center.getZ() + dz;
				for (int dy = -RADIUS; dy <= RADIUS; dy++) {
					int y = center.getY() + dy;
					if (y < minY || y > maxY) {
						continue;
					}
					pos.set(x, y, z);
					// Unbreakable bedrock layers at the very bottom and top of the world.
					if (y == minY || y == maxY) {
						trap.generated.add(BlockPos.asLong(x, y, z));
						BlockState bedrock = Blocks.BEDROCK.defaultBlockState();
						if (!level.getBlockState(pos).equals(bedrock)) {
							level.setBlock(pos, bedrock, 3);
						}
						continue;
					}
					long key = BlockPos.asLong(x, y, z);
					if (!trap.generated.add(key)) {
						continue;   // already generated earlier: never overwrite
					}
					BlockState target = pattern(trap, x, y, z);
					if (!level.getBlockState(pos).equals(target)) {
						level.setBlock(pos, target, 3);
					}
				}
			}
		}
	}

	/**
	 * The corridor pattern at any world position: a periodic tiling of the captured
	 * original corridor (per-column floor/ceiling/walls, doors every {@code period}
	 * blocks along the axis, walls every 2 blocks sideways, floors/ceilings every
	 * 3 blocks vertically).
	 */
	private static BlockState pattern(Trap trap, int x, int y, int z) {
		int along = trap.xAxis ? x : z;
		int perp = (trap.xAxis ? z : x) - trap.sideOrigin;

		int rel = Math.floorMod(along - trap.anchor, trap.period);
		int periodIndex = Math.floorDiv(along - trap.anchor, trap.period);
		int yr = Math.floorMod(y - trap.floorY, 3);
		int layer = Math.floorDiv(y - trap.floorY, 3);

		// Solid horizontal layers: floor on even layers, ceiling on odd layers —
		// matches the original corridor (floor at floorY, ceiling 3 blocks above).
		if (yr == 0) {
			return Math.floorMod(layer, 2) == 0 ? trap.floor[rel] : trap.ceiling[rel];
		}

		// Wall columns (odd perpendicular offset): alternate left/right wall materials.
		if (Math.floorMod(perp, 2) != 0) {
			int owner = Math.floorDiv(perp - 1, 2);
			boolean useRight = Math.floorMod(owner, 2) == 0;
			if (yr == 1) {
				return useRight ? trap.wallRightLower[rel] : trap.wallLeftLower[rel];
			}
			return useRight ? trap.wallRightUpper[rel] : trap.wallLeftUpper[rel];
		}

		// Corridor column: doors at period boundaries (alternating facing), air otherwise.
		if (rel == 0) {
			boolean useLeft = Math.floorMod(periodIndex, 2) == 0;
			if (yr == 1) {
				return useLeft ? trap.leftLower : trap.rightLower;
			}
			return useLeft ? trap.leftUpper : trap.rightUpper;
		}
		return Blocks.AIR.defaultBlockState();
	}

	/** Looks for a closed 1x2 corridor around the player and captures its blocks. */
	private static Trap detect(ServerLevel level, ServerPlayer player, BlockPos.MutableBlockPos pos) {
		BlockPos feet = player.blockPosition();
		int px = feet.getX();
		int py = feet.getY();
		int pz = feet.getZ();

		if (!isOpenSpace(level.getBlockState(pos.set(px, py, pz)))
				|| !isOpenSpace(level.getBlockState(pos.set(px, py + 1, pz)))) {
			return null;
		}

		Trap trap = tryAxis(level, px, py, pz, true, pos);
		if (trap != null) {
			return trap;
		}
		return tryAxis(level, px, py, pz, false, pos);
	}

	private static Trap tryAxis(ServerLevel level, int px, int py, int pz, boolean xAxis, BlockPos.MutableBlockPos pos) {
		int left = findDoor(level, px, py, pz, -1, xAxis, pos);
		if (left == NO_DOOR) {
			return null;
		}
		int right = findDoor(level, px, py, pz, 1, xAxis, pos);
		if (right == NO_DOOR) {
			return null;
		}
		int period = right - left;
		if (period < 2) {
			return null;
		}

		// Every cell between the doors must be open corridor with solid floor, ceiling and side walls.
		for (int c = left + 1; c < right; c++) {
			int x = xAxis ? c : px;
			int z = xAxis ? pz : c;
			if (!isOpenSpace(level.getBlockState(pos.set(x, py, z)))
					|| !isOpenSpace(level.getBlockState(pos.set(x, py + 1, z)))) {
				return null;
			}
			if (!isWall(level.getBlockState(pos.set(x, py - 1, z)))
					|| !isWall(level.getBlockState(pos.set(x, py + 2, z)))) {
				return null;
			}
			int sx1;
			int sz1;
			int sx2;
			int sz2;
			if (xAxis) {
				sx1 = x;
				sz1 = z - 1;
				sx2 = x;
				sz2 = z + 1;
			} else {
				sx1 = x - 1;
				sz1 = z;
				sx2 = x + 1;
				sz2 = z;
			}
			for (int y = py; y <= py + 1; y++) {
				if (!isWall(level.getBlockState(pos.set(sx1, y, sz1)))
						|| !isWall(level.getBlockState(pos.set(sx2, y, sz2)))) {
					return null;
				}
			}
		}

		// Capture the full original corridor: doors + per-column floor/ceiling/walls.
		int lx = xAxis ? left : px;
		int lz = xAxis ? pz : left;
		int rx = xAxis ? right : px;
		int rz = xAxis ? pz : right;
		BlockState leftLower = level.getBlockState(pos.set(lx, py, lz)).setValue(DoorBlock.OPEN, false);
		BlockState leftUpper = level.getBlockState(pos.set(lx, py + 1, lz)).setValue(DoorBlock.OPEN, false);
		BlockState rightLower = level.getBlockState(pos.set(rx, py, rz)).setValue(DoorBlock.OPEN, false);
		BlockState rightUpper = level.getBlockState(pos.set(rx, py + 1, rz)).setValue(DoorBlock.OPEN, false);

		BlockState[] floor = new BlockState[period];
		BlockState[] ceiling = new BlockState[period];
		BlockState[] wallLeftLower = new BlockState[period];
		BlockState[] wallLeftUpper = new BlockState[period];
		BlockState[] wallRightLower = new BlockState[period];
		BlockState[] wallRightUpper = new BlockState[period];

		for (int r = 0; r < period; r++) {
			int c = left + r;
			int xm = xAxis ? c : px;
			int zm = xAxis ? pz : c;
			floor[r] = level.getBlockState(pos.set(xm, py - 1, zm));
			ceiling[r] = level.getBlockState(pos.set(xm, py + 2, zm));

			int xl = xAxis ? c : px - 1;
			int zl = xAxis ? pz - 1 : c;
			wallLeftLower[r] = level.getBlockState(pos.set(xl, py, zl));
			wallLeftUpper[r] = level.getBlockState(pos.set(xl, py + 1, zl));

			int xr = xAxis ? c : px + 1;
			int zr = xAxis ? pz + 1 : c;
			wallRightLower[r] = level.getBlockState(pos.set(xr, py, zr));
			wallRightUpper[r] = level.getBlockState(pos.set(xr, py + 1, zr));
		}

		int sideOrigin = xAxis ? pz : px;
		return new Trap(
				level.dimension(), xAxis, left, period, sideOrigin, py - 1,
				leftLower, leftUpper, rightLower, rightUpper,
				floor, ceiling, wallLeftLower, wallLeftUpper, wallRightLower, wallRightUpper,
				new BlockPos(px, py, pz)
		);
	}

	private static int findDoor(ServerLevel level, int px, int py, int pz, int dir, boolean xAxis, BlockPos.MutableBlockPos pos) {
		for (int d = 1; d <= MAX_DOOR_SEARCH; d++) {
			int c = (xAxis ? px : pz) + dir * d;
			int x = xAxis ? c : px;
			int z = xAxis ? pz : c;
			BlockState lower = level.getBlockState(pos.set(x, py, z));
			BlockState upper = level.getBlockState(pos.set(x, py + 1, z));
			if (lower.getBlock() instanceof DoorBlock && upper.getBlock() instanceof DoorBlock) {
				if (!OPAQUE_DOORS.contains(lower.getBlock())) {
					return NO_DOOR;   // see-through door: the corridor must not activate
				}
				if (lower.getValue(DoorBlock.OPEN) || upper.getValue(DoorBlock.OPEN)) {
					return NO_DOOR;   // open door: the corridor is not sealed
				}
				if (lower.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
						&& upper.getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER) {
					return c;
				}
				return NO_DOOR;
			}
			if (!isOpenSpace(lower) || !isOpenSpace(upper)) {
				return NO_DOOR;
			}
		}
		return NO_DOOR;
	}

	private static boolean isWall(BlockState state) {
		return state.isSolid() && state.blocksMotion() && !(state.getBlock() instanceof DoorBlock);
	}

	/** Air, including the invisible light blocks left over from world generation. */
	private static boolean isOpenSpace(BlockState state) {
		return state.isAir() || state.is(Blocks.LIGHT);
	}
}
