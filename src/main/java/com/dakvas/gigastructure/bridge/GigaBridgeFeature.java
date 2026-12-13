package com.dakvas.gigastructure.bridge;

import com.dakvas.gigastructure.GigaStructureMod;
import com.mojang.serialization.Codec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

/**
 * A gigantic, perfectly straight arcade bridge along the X axis, generated only
 * in the Giga Bridge world type.
 *
 * <p>The 125-wide deck is carried by three rows of round columns joined by
 * large arches. On top, above the outer column rows, tall round spires taper to
 * a point, and their tips are linked by thin sagging chains of white blocks.
 * Every exposed surface is wrapped in invisible light blocks.</p>
 */
public class GigaBridgeFeature extends Feature<NoneFeatureConfiguration> {
	private static final ResourceKey<NoiseGeneratorSettings> GIGA_OCEAN = ResourceKey.create(
			Registries.NOISE_SETTINGS,
			Identifier.fromNamespaceAndPath(GigaStructureMod.MOD_ID, "giga_ocean")
	);

	private static final int HALF_WIDTH = 62;
	private static final int DECK_BOTTOM = 118;
	private static final int DECK_TOP = 121;
	private static final int SURFACE = 122;

	private static final int COL_PERIOD = 64;
	private static final int COL_RADIUS = 6;
	private static final int COL_BODY = 2 * COL_RADIUS;          // 12
	private static final int ARCH_SPAN = COL_PERIOD - COL_BODY;  // 52
	private static final int ARCH_SPRING = 96;
	private static final int ARCH_RISE = 14;
	private static final int TRANSVERSE_RISE = 12;
	private static final int ARCH_HALF_BAND = 5;
	private static final int FILLET = 8;
	private static final int COVE_STEPS = 6;
	private static final int[] COLUMN_Z = {-57, 0, 57};

	private static final int SPIRE_Z = 57;
	private static final int SPIRE_BASE_Y = SURFACE + 1;         // 123
	private static final int SPIRE_HEIGHT = 54;
	private static final int SPIRE_TOP_Y = SPIRE_BASE_Y + SPIRE_HEIGHT; // 159
	private static final int SPIRE_RADIUS = 3;
	private static final int CHAIN_SAG = 5;

	private static final int LIGHT_HEIGHT = 192;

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

	private static final BlockState CAPITAL = Blocks.SMOOTH_QUARTZ.defaultBlockState();
	private static final BlockState PILLAR = Blocks.QUARTZ_PILLAR.defaultBlockState();
	private static final BlockState KEYSTONE = Blocks.QUARTZ_PILLAR.defaultBlockState();
	private static final BlockState CHAIN = Blocks.WHITE_CONCRETE.defaultBlockState();
	private static final BlockState LIGHT = Blocks.LIGHT.defaultBlockState();

	public GigaBridgeFeature(Codec<NoneFeatureConfiguration> codec) {
		super(codec);
	}

	@Override
	public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
		ChunkGenerator generator = context.chunkGenerator();
		if (!(generator instanceof NoiseBasedChunkGenerator noiseBased)) {
			return false;
		}
		if (noiseBased.generatorSettings().unwrapKey().filter(GIGA_OCEAN::equals).isEmpty()) {
			return false;
		}

		BlockPos origin = context.origin();
		int chunkX = origin.getX() >> 4;
		int chunkZ = origin.getZ() >> 4;
		if (chunkZ < -(HALF_WIDTH / 16) - 1 || chunkZ > HALF_WIDTH / 16) {
			return false;
		}

		WorldGenLevel level = context.level();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		boolean[][][] built = new boolean[16][16][LIGHT_HEIGHT];

		// Seabed first: deck blocks would otherwise corrupt the heightmap readings.
		int[][] floor = new int[16][16];
		for (int lx = 0; lx < 16; lx++) {
			for (int lz = 0; lz < 16; lz++) {
				floor[lx][lz] = safeFloorHeight(level, (chunkX << 4) + lx, (chunkZ << 4) + lz);
			}
		}

		for (int lx = 0; lx < 16; lx++) {
			int gx = (chunkX << 4) + lx;
			int r = Math.floorMod(gx, COL_PERIOD);
			boolean inColumn = r < COL_BODY;

			for (int lz = 0; lz < 16; lz++) {
				int z = (chunkZ << 4) + lz;
				if (Math.abs(z) > HALF_WIDTH) {
					continue;
				}
				int ground = floor[lx][lz];

				for (int y = DECK_BOTTOM; y <= DECK_TOP; y++) {
					put(built, level, pos, lx, lz, gx, y, z, palette(gx, y, z));
				}
				put(built, level, pos, lx, lz, gx, SURFACE, z, palette(gx, SURFACE, z));

				if (inColumn) {
					buildColumn(built, level, pos, lx, lz, gx, z, ground);
				} else {
					buildArch(built, level, pos, lx, lz, gx, z, r, ground);
				}

				buildSpire(built, level, pos, lx, lz, gx, z);
			}
		}

		// Smooth cove under the deck: grow a rounded transition from the walls into
		// the ceiling so the inner corner no longer reads as a hard cube edge.
		boolean[][] solid = new boolean[16][16];
		for (int lx = 0; lx < 16; lx++) {
			for (int lz = 0; lz < 16; lz++) {
				solid[lx][lz] = built[lx][lz][DECK_BOTTOM - 1];
			}
		}
		for (int step = 1; step <= COVE_STEPS; step++) {
			int y = DECK_BOTTOM - step;
			boolean[][] add = new boolean[16][16];
			for (int lx = 0; lx < 16; lx++) {
				for (int lz = 0; lz < 16; lz++) {
					if (!solid[lx][lz] && !built[lx][lz][y] && hasSolidNeighbourXZ(solid, lx, lz)) {
						add[lx][lz] = true;
					}
				}
			}
			for (int lx = 0; lx < 16; lx++) {
				for (int lz = 0; lz < 16; lz++) {
					if (!add[lx][lz]) {
						continue;
					}
					int gx = (chunkX << 4) + lx;
					int z = (chunkZ << 4) + lz;
					put(built, level, pos, lx, lz, gx, y, z, palette(gx, y, z));
					solid[lx][lz] = true;
				}
			}
		}

		// Wrap every exposed face of the bridge in invisible light.
		for (int y = 0; y < LIGHT_HEIGHT; y++) {
			for (int lx = 0; lx < 16; lx++) {
				for (int lz = 0; lz < 16; lz++) {
					if (built[lx][lz][y] || !hasBuiltNeighbour(built, lx, lz, y)) {
						continue;
					}
					int gx = (chunkX << 4) + lx;
					int z = (chunkZ << 4) + lz;
					pos.set(gx, y, z);
					if (level.getBlockState(pos).isAir()) {
						level.setBlock(pos, LIGHT, 2);
					}
				}
			}
		}

		return true;
	}

	private static void buildColumn(boolean[][][] built, WorldGenLevel level, BlockPos.MutableBlockPos pos,
			int lx, int lz, int gx, int z, int ground) {
		int top = DECK_BOTTOM - 1;
		int baseTop = Math.min(ground + 3, top);
		int capitalBottom = Math.max(ground + 1, DECK_BOTTOM - 4);
		int dx = gx - nearestColumnCenter(gx);

		for (int y = ground + 1; y <= top; y++) {
			boolean flared = y <= baseTop || y >= capitalBottom;
			int radius = flared ? COL_RADIUS + 2 : COL_RADIUS;
			for (int zc : COLUMN_Z) {
				int dz = z - zc;
				boolean inArchBand = Math.abs(dz) <= ARCH_HALF_BAND;
				boolean solid = dx * dx + dz * dz <= radius * radius;
				// Above the springing, square off the column inside the arch band so
				// the arch face meets the column without an air wedge.
				if (!solid && !(inArchBand && y >= ARCH_SPRING)) {
					continue;
				}
				BlockState state;
				boolean forced = !solid && inArchBand && y >= ARCH_SPRING;
				if (forced) {
					state = palette(gx, y, z);
				} else if (flared) {
					state = CAPITAL;
				} else if (Math.floorMod(z, 4) == 0) {
					state = PILLAR;
				} else {
					state = palette(gx, y, z);
				}
				put(built, level, pos, lx, lz, gx, y, z, state);
			}
		}

		// Transverse arches between the column rows, across the full pier thickness.
		int span = COLUMN_Z[COLUMN_Z.length - 1];
		if (Math.abs(z) <= span) {
			double tt = (double) Math.abs(z) / span;
			int ring = ARCH_SPRING + (int) Math.round(TRANSVERSE_RISE * Math.sin(Math.PI * tt));
			for (int y = Math.max(ring, ground + 1); y <= DECK_BOTTOM - 1; y++) {
				BlockState state = (y == ring) ? CAPITAL : palette(gx, y, z);
				put(built, level, pos, lx, lz, gx, y, z, state);
			}
		}
	}

	private static void buildArch(boolean[][][] built, WorldGenLevel level, BlockPos.MutableBlockPos pos,
			int lx, int lz, int gx, int z, int r, int ground) {
		int u = r - COL_BODY;
		double t = (double) u / (ARCH_SPAN - 1);
		int ring = ARCH_SPRING + (int) Math.round(ARCH_RISE * Math.sin(Math.PI * t));
		boolean crown = u == ARCH_SPAN / 2;

		// Smooth fillet where the longitudinal arch meets the transverse arch.
		int bottom = ring;
		int edge = Math.min(u, ARCH_SPAN - 1 - u);
		if (edge < FILLET) {
			int span = COLUMN_Z[COLUMN_Z.length - 1];
			double tt = (double) Math.min(Math.abs(z), span) / span;
			int transverse = ARCH_SPRING + (int) Math.round(TRANSVERSE_RISE * Math.sin(Math.PI * tt));
			double s = (edge + 1.0) / (FILLET + 1.0);
			bottom = (int) Math.round(transverse + (ring - transverse) * s);
		}

		for (int zc : COLUMN_Z) {
			if (Math.abs(z - zc) > ARCH_HALF_BAND) {
				continue;
			}
			for (int y = Math.max(bottom, ground + 1); y <= DECK_BOTTOM - 1; y++) {
				BlockState state;
				if (crown && y == bottom) {
					state = KEYSTONE;
				} else if (edge == 0 && y <= bottom + 1) {
					state = CAPITAL;
				} else {
					state = palette(gx, y, z);
				}
				put(built, level, pos, lx, lz, gx, y, z, state);
			}
		}
	}

	private static void buildSpire(boolean[][][] built, WorldGenLevel level, BlockPos.MutableBlockPos pos,
			int lx, int lz, int gx, int z) {
		int center = nearestColumnCenter(gx);
		int dx = gx - center;

		if (Math.abs(dx) <= SPIRE_RADIUS) {
			for (int sign = -1; sign <= 1; sign += 2) {
				int zc = sign * SPIRE_Z;
				int dz = z - zc;
				if (Math.abs(dz) > SPIRE_RADIUS) {
					continue;
				}
				for (int y = SPIRE_BASE_Y; y <= SPIRE_TOP_Y; y++) {
					double t = (double) (y - SPIRE_BASE_Y) / SPIRE_HEIGHT;
					double radius = SPIRE_RADIUS * Math.pow(1.0 - t, 0.85);
					if (dx * dx + dz * dz > radius * radius) {
						continue;
					}
					BlockState state = (y == SPIRE_TOP_Y) ? KEYSTONE : palette(gx, y, z);
					put(built, level, pos, lx, lz, gx, y, z, state);
				}
			}
		}

		// Thin chain linking neighbouring spire tips.
		if (Math.abs(z) == SPIRE_Z) {
			int nearestTip = Math.floorDiv(gx - 6 + 16, COL_PERIOD) * COL_PERIOD + 6;
			int distance = Math.abs(gx - nearestTip);
			if (distance > 0) {
				int y = (int) Math.round(SPIRE_TOP_Y - CHAIN_SAG * Math.sin(Math.PI * distance / (double) COL_PERIOD));
				put(built, level, pos, lx, lz, gx, y, z, CHAIN);
			}
		}
	}

	private static boolean hasBuiltNeighbour(boolean[][][] built, int lx, int lz, int y) {
		if (lx > 0 && built[lx - 1][lz][y]) return true;
		if (lx < 15 && built[lx + 1][lz][y]) return true;
		if (lz > 0 && built[lx][lz - 1][y]) return true;
		if (lz < 15 && built[lx][lz + 1][y]) return true;
		if (y > 0 && built[lx][lz][y - 1]) return true;
		if (y < LIGHT_HEIGHT - 1 && built[lx][lz][y + 1]) return true;
		return false;
	}

	private static boolean hasSolidNeighbourXZ(boolean[][] solid, int lx, int lz) {
		if (lx > 0 && solid[lx - 1][lz]) return true;
		if (lx < 15 && solid[lx + 1][lz]) return true;
		if (lz > 0 && solid[lx][lz - 1]) return true;
		if (lz < 15 && solid[lx][lz + 1]) return true;
		return false;
	}

	private static int nearestColumnCenter(int gx) {
		int r = Math.floorMod(gx, COL_PERIOD);
		return gx - r + COL_RADIUS;
	}

	private static void put(boolean[][][] built, WorldGenLevel level, BlockPos.MutableBlockPos pos,
			int lx, int lz, int gx, int y, int z, BlockState state) {
		pos.set(gx, y, z);
		level.setBlock(pos, state, 2);
		if (y >= 0 && y < LIGHT_HEIGHT) {
			built[lx][lz][y] = true;
		}
	}

	private static int safeFloorHeight(WorldGenLevel level, int x, int z) {
		try {
			return Math.max(level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z), -60);
		} catch (Throwable ignored) {
			return 40;
		}
	}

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
