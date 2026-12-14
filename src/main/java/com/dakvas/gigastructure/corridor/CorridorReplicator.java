package com.dakvas.gigastructure.corridor;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Giga Corridor.
 *
 * <p>Works in every world type.</p>
 *
 * <ol>
 *   <li>When a player is inside a closed 1x2 corridor (doors at both ends, solid
 *       walls, floor and ceiling), the trap activates once; corridor detection
 *       for that player stops.</li>
 *   <li>A 17x17x17 cube (radius 8 around the player) is filled with the same
 *       corridor pattern (periodic tiling anchored to the player's corridor).</li>
 *   <li>The cube follows the player: whenever the player moves, cells that newly
 *       enter the cube are generated as corridor. Cells generated earlier are
 *       never touched again, so broken blocks stay broken.</li>
 *   <li>If the player suddenly leaves the cube (teleport, respawn, etc.), the
 *       trap ends and nothing more is generated.</li>
 * </ol>
 */
public final class CorridorReplicator {
	private static final int RADIUS = 8;              // cube half-size: 17x17x17
	private static final int CHECK_INTERVAL = 10;     // ticks between detection attempts
	private static final int IDLE_RECHECK = 20;       // recheck a standing player at least this often
	private static final int MAX_DOOR_SEARCH = 64;

	private static final int NO_DOOR = Integer.MIN_VALUE;

	private static final Map<UUID, Trap> TRAPS = new ConcurrentHashMap<>();
	private static final Map<UUID, BlockPos> LAST_CHECK_POS = new ConcurrentHashMap<>();
	private static final Map<UUID, Long> LAST_CHECK_TIME = new ConcurrentHashMap<>();

	private CorridorReplicator() {
	}

	/** Active trap for one player: corridor pattern + cube state. */
	private static final class Trap {
		final ResourceKey<Level> dimension;
		final boolean xAxis;
		final int anchor;
		final int period;
		final int sideOrigin;
		final int floorY;
		final BlockState wall;
		final BlockState leftLower;
		final BlockState leftUpper;
		final BlockState rightLower;
		final BlockState rightUpper;
		final Set<Long> generated = new HashSet<>();
		BlockPos center;

		Trap(ResourceKey<Level> dimension, boolean xAxis, int anchor, int period, int sideOrigin, int floorY,
				BlockState wall, BlockState leftLower, BlockState leftUpper,
				BlockState rightLower, BlockState rightUpper, BlockPos center) {
			this.dimension = dimension;
			this.xAxis = xAxis;
			this.anchor = anchor;
			this.period = period;
			this.sideOrigin = sideOrigin;
			this.floorY = floorY;
			this.wall = wall;
			this.leftLower = leftLower;
			this.leftUpper = leftUpper;
			this.rightLower = rightLower;
			this.rightUpper = rightUpper;
			this.center = center;
		}
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(CorridorReplicator::onLevelTick);
	}

	private static void onLevelTick(ServerLevel level) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

		// Clean up traps of players that are no longer in this level.
		Iterator<Map.Entry<UUID, Trap>> it = TRAPS.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Trap> entry = it.next();
			Trap trap = entry.getValue();
			if (trap.dimension.equals(level.dimension()) && level.getPlayerByUUID(entry.getKey()) == null) {
				it.remove();
				LAST_CHECK_POS.remove(entry.getKey());
				LAST_CHECK_TIME.remove(entry.getKey());
			}
		}

		long gameTime = level.getGameTime();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			UUID id = player.getUUID();
			Trap trap = TRAPS.get(id);
			if (trap != null) {
				// Step 4/5: the cube follows the player; leaving it ends the trap.
				updateTrap(level, player, trap, pos);
			} else if (gameTime % CHECK_INTERVAL == 0 && shouldCheck(player, id, gameTime)) {
				// Step 1: one-time detection. Once activated, detection stops for this player.
				Trap activated = detect(level, player, pos);
				if (activated != null) {
					TRAPS.put(id, activated);
					LAST_CHECK_POS.remove(id);
					LAST_CHECK_TIME.remove(id);
					fillCube(level, activated, pos);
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

	private static void updateTrap(ServerLevel level, ServerPlayer player, Trap trap, BlockPos.MutableBlockPos pos) {
		BlockPos feet = player.blockPosition();
		BlockPos center = trap.center;

		// Step 5: if the player suddenly left the generated cube (teleport, respawn...), the trap ends.
		if (Math.abs(feet.getX() - center.getX()) > RADIUS
				|| Math.abs(feet.getY() - center.getY()) > RADIUS
				|| Math.abs(feet.getZ() - center.getZ()) > RADIUS) {
			TRAPS.remove(player.getUUID());
			return;
		}

		// Step 4: the cube follows the player and extends the corridor ahead of him.
		if (!feet.equals(center)) {
			trap.center = feet.immutable();
			fillCube(level, trap, pos);
		}
	}

	/**
	 * Generates corridor blocks in the cube around {@code trap.center}. Only cells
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
					long key = BlockPos.asLong(x, y, z);
					if (!trap.generated.add(key)) {
						continue;   // already generated earlier: never overwrite
					}
					BlockState target = pattern(trap, x, y, z);
					pos.set(x, y, z);
					if (!level.getBlockState(pos).equals(target)) {
						level.setBlock(pos, target, 3);
					}
				}
			}
		}
	}

	/** The corridor pattern at any world position (periodic tiling anchored to the original corridor). */
	private static BlockState pattern(Trap trap, int x, int y, int z) {
		int along = trap.xAxis ? x : z;
		int perp = (trap.xAxis ? z : x) - trap.sideOrigin;

		int rel = Math.floorMod(along - trap.anchor, trap.period);
		int periodIndex = Math.floorDiv(along - trap.anchor, trap.period);
		boolean doorCell = rel == 0;

		int yr = Math.floorMod(y - trap.floorY, 3);

		// Solid: walls (odd perpendicular columns) and floor/ceiling layers (yr == 0).
		if (Math.floorMod(perp, 2) != 0 || yr == 0) {
			return trap.wall;
		}
		// Doors at period boundaries, alternating facing so corridors face each other.
		if (doorCell) {
			boolean useLeft = Math.floorMod(periodIndex, 2) == 0;
			if (yr == 1) {
				return useLeft ? trap.leftLower : trap.rightLower;
			}
			return useLeft ? trap.leftUpper : trap.rightUpper;
		}
		return Blocks.AIR.defaultBlockState();
	}

	/** Looks for a closed 1x2 corridor around the player. Returns the trap description or null. */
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

		int lx = xAxis ? left : px;
		int lz = xAxis ? pz : left;
		int rx = xAxis ? right : px;
		int rz = xAxis ? pz : right;
		BlockState leftLower = level.getBlockState(pos.set(lx, py, lz));
		BlockState leftUpper = level.getBlockState(pos.set(lx, py + 1, lz));
		BlockState rightLower = level.getBlockState(pos.set(rx, py, rz));
		BlockState rightUpper = level.getBlockState(pos.set(rx, py + 1, rz));

		// Wall material is taken from the side wall next to the player.
		BlockState wall = level.getBlockState(pos.set(xAxis ? px : px - 1, py, xAxis ? pz - 1 : pz));
		if (!isWall(wall)) {
			wall = level.getBlockState(pos.set(xAxis ? px : px + 1, py, xAxis ? pz + 1 : pz));
		}
		if (!isWall(wall)) {
			return null;
		}

		int sideOrigin = xAxis ? pz : px;
		return new Trap(
				level.dimension(), xAxis, left, period, sideOrigin, py - 1,
				wall.getBlock().defaultBlockState(),
				leftLower.setValue(DoorBlock.OPEN, false),
				leftUpper.setValue(DoorBlock.OPEN, false),
				rightLower.setValue(DoorBlock.OPEN, false),
				rightUpper.setValue(DoorBlock.OPEN, false),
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
