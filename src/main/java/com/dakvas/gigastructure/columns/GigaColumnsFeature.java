package com.dakvas.gigastructure.columns;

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
 * Giga Columns world type: an endless ceiling covering the whole sky with round
 * columns descending from it to the ocean floor, tied together by arches in
 * both horizontal directions. Every exposed face is wrapped in light blocks.
 */
public class GigaColumnsFeature extends Feature<NoneFeatureConfiguration> {
	public static final ResourceKey<NoiseGeneratorSettings> GIGA_COLUMNS = ResourceKey.create(
			Registries.NOISE_SETTINGS,
			Identifier.fromNamespaceAndPath(GigaStructureMod.MOD_ID, "giga_columns")
	);

	private static final int DECK_BOTTOM = 300;
	private static final int DECK_TOP = 311;

	private static final int COL_PERIOD = 208;
	private static final int COL_RADIUS = 20;
	private static final int HALF_PERIOD = COL_PERIOD / 2;
	private static final int HALF_SPAN = HALF_PERIOD - COL_RADIUS;
	private static final int ARCH_SPRING = 227;
	private static final int ARCH_RISE = 46;
	private static final int ARCH_HALF_BAND = 16;

	public static final int SPAWN_X = 124;
	public static final int SPAWN_Y = 64;
	public static final int SPAWN_Z = 124;
	private static final int PLATFORM_Y = 63;
	private static final int PLATFORM_RADIUS = 9;

	private static final int LIGHT_HEIGHT = 320;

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
	private static final BlockState LIGHT = Blocks.LIGHT.defaultBlockState();

	public GigaColumnsFeature(Codec<NoneFeatureConfiguration> codec) {
		super(codec);
	}

	@Override
	public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
		ChunkGenerator generator = context.chunkGenerator();
		if (!(generator instanceof NoiseBasedChunkGenerator noiseBased)) {
			return false;
		}
		if (noiseBased.generatorSettings().unwrapKey().filter(GIGA_COLUMNS::equals).isEmpty()) {
			return false;
		}

		BlockPos origin = context.origin();
		int chunkX = origin.getX() >> 4;
		int chunkZ = origin.getZ() >> 4;

		WorldGenLevel level = context.level();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		boolean[][][] built = new boolean[16][16][LIGHT_HEIGHT];

		// Read the seabed before placing anything (deck blocks would corrupt heightmaps).
		int[][] floor = new int[16][16];
		for (int lx = 0; lx < 16; lx++) {
			for (int lz = 0; lz < 16; lz++) {
				floor[lx][lz] = safeFloorHeight(level, (chunkX << 4) + lx, (chunkZ << 4) + lz);
			}
		}

		int top = DECK_BOTTOM - 1;

		for (int lx = 0; lx < 16; lx++) {
			int gx = (chunkX << 4) + lx;
			int cx = nearestCenter(gx);
			int dx = gx - cx;
			int adx = Math.abs(dx);
			boolean inZBand = adx <= ARCH_HALF_BAND;

			for (int lz = 0; lz < 16; lz++) {
				int z = (chunkZ << 4) + lz;
				int cz = nearestCenter(z);
				int dz = z - cz;
				int adz = Math.abs(dz);
				boolean inXBand = adz <= ARCH_HALF_BAND;
				int ground = floor[lx][lz];

				// Endless ceiling.
				for (int y = DECK_BOTTOM; y <= DECK_TOP; y++) {
					put(built, level, pos, lx, lz, gx, y, z, palette(gx, y, z));
				}

				buildColumn(built, level, pos, lx, lz, gx, z, ground, dx, dz, adx, adz, top);

				// Arch along X (between columns in the same Z row).
				if (inXBand && adx > COL_RADIUS) {
					int ring = archRing(adx);
					boolean crown = adx >= HALF_PERIOD - 1;
					for (int y = Math.max(ring, ground + 1); y <= top; y++) {
						BlockState state = (crown && y == ring) ? KEYSTONE : palette(gx, y, z);
						put(built, level, pos, lx, lz, gx, y, z, state);
					}
				}

				// Arch along Z (between columns in the same X column).
				if (inZBand && adz > COL_RADIUS) {
					int ring = archRing(adz);
					boolean crown = adz >= HALF_PERIOD - 1;
					for (int y = Math.max(ring, ground + 1); y <= top; y++) {
						BlockState state = (crown && y == ring) ? KEYSTONE : palette(gx, y, z);
						put(built, level, pos, lx, lz, gx, y, z, state);
					}
				}

				// Spawn platform under the ceiling (chunk 7,7 around 124,124).
				if (chunkX == 7 && chunkZ == 7) {
					int pdx = gx - SPAWN_X;
					int pdz = z - SPAWN_Z;
					if (pdx * pdx + pdz * pdz <= PLATFORM_RADIUS * PLATFORM_RADIUS) {
						put(built, level, pos, lx, lz, gx, PLATFORM_Y, z, palette(gx, PLATFORM_Y, z));
					}
				}
			}
		}

		// Wrap every exposed face of the structure in invisible light.
		for (int y = 0; y < LIGHT_HEIGHT; y++) {
			for (int lx = 0; lx < 16; lx++) {
				for (int lz = 0; lz < 16; lz++) {
					if (built[lx][lz][y]) {
						continue;
					}
					int gx = (chunkX << 4) + lx;
					int z = (chunkZ << 4) + lz;
					boolean neighbour = hasBuiltNeighbour(built, lx, lz, y)
							|| hasBridgeNeighbourAcrossChunk(level, pos, gx, y, z, lx, lz);
					if (!neighbour) {
						continue;
					}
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
			int lx, int lz, int gx, int z, int ground, int dx, int dz, int adx, int adz, int top) {
		int baseTop = Math.min(ground + 10, top);
		int capitalBottom = Math.max(ground + 1, top - 12);
		boolean flute = Math.floorMod(z, 13) == 0;

		for (int y = ground + 1; y <= top; y++) {
			boolean flared = y <= baseTop || y >= capitalBottom;
			int radius = flared ? COL_RADIUS + 2 : COL_RADIUS;
			if (dx * dx + dz * dz <= radius * radius) {
				BlockState state;
				if (flared) {
					state = CAPITAL;
				} else if (flute) {
					state = PILLAR;
				} else {
					state = palette(gx, y, z);
				}
				put(built, level, pos, lx, lz, gx, y, z, state);
			}
		}

		// Square off the column top inside the arch bands so arches meet the column cleanly.
		boolean squareInX = adz <= ARCH_HALF_BAND && adx <= COL_RADIUS;
		boolean squareInZ = adx <= ARCH_HALF_BAND && adz <= COL_RADIUS;
		if (squareInX || squareInZ) {
			for (int y = Math.max(ARCH_SPRING, ground + 1); y <= top; y++) {
				put(built, level, pos, lx, lz, gx, y, z, palette(gx, y, z));
			}
		}
	}

	private static int archRing(int distanceFromCenter) {
		double t = (double) (distanceFromCenter - COL_RADIUS) / HALF_SPAN;
		if (t < 0.0) {
			return ARCH_SPRING;
		}
		if (t > 1.0) {
			t = 1.0;
		}
		return ARCH_SPRING + (int) Math.round(ARCH_RISE * Math.sin(Math.PI * 0.5 * t));
	}

	private static int nearestCenter(int coord) {
		return Math.floorDiv(coord - COL_RADIUS + HALF_PERIOD, COL_PERIOD) * COL_PERIOD + COL_RADIUS;
	}

	private static boolean hasBridgeNeighbourAcrossChunk(WorldGenLevel level, BlockPos.MutableBlockPos pos,
			int gx, int y, int z, int lx, int lz) {
		try {
			if (lx == 0 && isBridgeBlock(level.getBlockState(pos.set(gx - 1, y, z)))) {
				return true;
			}
			if (lx == 15 && isBridgeBlock(level.getBlockState(pos.set(gx + 1, y, z)))) {
				return true;
			}
			if (lz == 0 && isBridgeBlock(level.getBlockState(pos.set(gx, y, z - 1)))) {
				return true;
			}
			if (lz == 15 && isBridgeBlock(level.getBlockState(pos.set(gx, y, z + 1)))) {
				return true;
			}
		} catch (Throwable ignored) {
			// neighbour chunk not readable at this stage
		}
		return false;
	}

	private static boolean isBridgeBlock(BlockState state) {
		return state.is(Blocks.POLISHED_DIORITE)
				|| state.is(Blocks.CALCITE)
				|| state.is(Blocks.SMOOTH_QUARTZ)
				|| state.is(Blocks.QUARTZ_BLOCK)
				|| state.is(Blocks.WHITE_CONCRETE)
				|| state.is(Blocks.STRIPPED_PALE_OAK_WOOD)
				|| state.is(Blocks.STRIPPED_PALE_OAK_LOG)
				|| state.is(Blocks.QUARTZ_PILLAR);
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
