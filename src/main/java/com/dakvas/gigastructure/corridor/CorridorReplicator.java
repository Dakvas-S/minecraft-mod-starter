package com.dakvas.gigastructure.corridor;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

/**
 * Giga Corridor trap.
 *
 * <p>Works in every world type. If a player is stuck in a 1-wide, 2-high closed
 * corridor with an opaque door behind and ahead and solid walls all around, the
 * corridor starts copying itself in every direction: along its axis, sideways
 * (behind the walls), and up/down (above the ceiling and below the floor).</p>
 *
 * <p>The replication is a periodic tiling: along the corridor axis with the same
 * distance between doors, sideways every 2 blocks (corridor, wall, corridor...),
 * vertically every 3 blocks (floor, feet, head, floor...).</p>
 */
public final class CorridorReplicator {
	private static final int CHECK_INTERVAL = 10;   // ticks between checks
	private static final int ALONG_RADIUS = 48;     // blocks along the corridor to fill
	private static final int SIDE_RADIUS = 16;      // blocks sideways to fill
	private static final int VERTICAL_RADIUS = 16;  // blocks up/down to fill
	private static final int MAX_DOOR_SEARCH = 64;

	private static final int NO_DOOR = Integer.MIN_VALUE;

	private CorridorReplicator() {
	}

	public static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(CorridorReplicator::onLevelTick);
	}

	private static void onLevelTick(ServerLevel level) {
		if (level.getGameTime() % CHECK_INTERVAL != 0) {
			return;
		}
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator()) {
				continue;
			}
			replicateIfTrapped(level, player, pos);
		}
	}

	private static void replicateIfTrapped(ServerLevel level, ServerPlayer player, BlockPos.MutableBlockPos pos) {
		BlockPos feet = player.blockPosition();
		int px = feet.getX();
		int py = feet.getY();
		int pz = feet.getZ();

		if (!isOpenSpace(level.getBlockState(pos.set(px, py, pz)))
				|| !isOpenSpace(level.getBlockState(pos.set(px, py + 1, pz)))) {
			return;
		}

		if (!tryAxis(level, px, py, pz, true, pos)) {
			tryAxis(level, px, py, pz, false, pos);
		}
	}

	/**
	 * Checks the corridor along one horizontal axis (X when {@code xAxis} is true,
	 * otherwise Z) and, if it is closed and has doors on both ends, replicates it.
	 */
	private static boolean tryAxis(ServerLevel level, int px, int py, int pz, boolean xAxis, BlockPos.MutableBlockPos pos) {
		int left = findDoor(level, px, py, pz, -1, xAxis, pos);
		if (left == NO_DOOR) {
			return false;
		}
		int right = findDoor(level, px, py, pz, 1, xAxis, pos);
		if (right == NO_DOOR) {
			return false;
		}
		int period = right - left;
		if (period < 2) {
			return false;
		}

		// Every cell between the doors must be an air corridor cell with solid
		// floor, ceiling and both side walls.
		for (int c = left + 1; c < right; c++) {
			int x = xAxis ? c : px;
			int z = xAxis ? pz : c;
			if (!isOpenSpace(level.getBlockState(pos.set(x, py, z)))
					|| !isOpenSpace(level.getBlockState(pos.set(x, py + 1, z)))) {
				return false;
			}
			if (!isWall(level.getBlockState(pos.set(x, py - 1, z)))
					|| !isWall(level.getBlockState(pos.set(x, py + 2, z)))) {
				return false;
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
					return false;
				}
			}
		}

		// Door states at both ends.
		int lx = xAxis ? left : px;
		int lz = xAxis ? pz : left;
		int rx = xAxis ? right : px;
		int rz = xAxis ? pz : right;
		BlockState leftLower = level.getBlockState(pos.set(lx, py, lz));
		BlockState leftUpper = level.getBlockState(pos.set(lx, py + 1, lz));
		BlockState rightLower = level.getBlockState(pos.set(rx, py, rz));
		BlockState rightUpper = level.getBlockState(pos.set(rx, py + 1, rz));

		// Wall material is taken from the wall right next to the player.
		BlockState wall = level.getBlockState(pos.set(xAxis ? px : px - 1, py, xAxis ? pz - 1 : pz));
		if (!isWall(wall)) {
			wall = level.getBlockState(pos.set(xAxis ? px : px + 1, py, xAxis ? pz + 1 : pz));
		}
		if (!isWall(wall)) {
			return false;
		}
		BlockState wallState = wall.getBlock().defaultBlockState();

		replicate(level, px, py, pz, xAxis, left, period, leftLower, leftUpper, rightLower, rightUpper, wallState, pos);
		return true;
	}

	private static void replicate(ServerLevel level, int px, int py, int pz, boolean xAxis,
			int anchor, int period, BlockState leftLower, BlockState leftUpper,
			BlockState rightLower, BlockState rightUpper, BlockState wallState, BlockPos.MutableBlockPos pos) {
		int floorY = py - 1;
		int minY = Math.max(level.getMinY(), py - VERTICAL_RADIUS);
		int maxY = Math.min(level.getMaxY(), py + VERTICAL_RADIUS + 1);

		// Closed doors only.
		leftLower = leftLower.setValue(DoorBlock.OPEN, false);
		leftUpper = leftUpper.setValue(DoorBlock.OPEN, false);
		rightLower = rightLower.setValue(DoorBlock.OPEN, false);
		rightUpper = rightUpper.setValue(DoorBlock.OPEN, false);

		BlockState air = Blocks.AIR.defaultBlockState();

		for (int c = (xAxis ? px : pz) - ALONG_RADIUS; c <= (xAxis ? px : pz) + ALONG_RADIUS; c++) {
			int rel = Math.floorMod(c - anchor, period);
			int periodIndex = Math.floorDiv(c - anchor, period);
			boolean doorCell = rel == 0;
			boolean useLeft = Math.floorMod(periodIndex, 2) == 0;
			BlockState doorLower = useLeft ? leftLower : rightLower;
			BlockState doorUpper = useLeft ? leftUpper : rightUpper;

			for (int s = -SIDE_RADIUS; s <= SIDE_RADIUS; s++) {
				boolean wallColumn = Math.floorMod(s, 2) != 0;
				int x = xAxis ? c : px + s;
				int z = xAxis ? pz + s : c;

				for (int y = minY; y <= maxY; y++) {
					int yr = Math.floorMod(y - floorY, 3);
					BlockState target;
					if (wallColumn || yr == 0) {
						target = wallState;
					} else if (doorCell) {
						target = (yr == 1) ? doorLower : doorUpper;
					} else {
						target = air;
					}

					pos.set(x, y, z);
					if (!level.getBlockState(pos).equals(target)) {
						level.setBlock(pos, target, 3);
					}
				}
			}
		}
	}

	/**
	 * Looks for a door along one direction from the player. Only air corridor
	 * cells may lie between the player and that door.
	 */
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
