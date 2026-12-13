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
 * <p>The 125-wide deck is carried by three rows of round columns; neighbouring
 * columns are joined by large arches. Above the deck, small towers rise over the
 * columns and are joined by small arches, forming an ornamental gallery. Every
 * exposed surface of the bridge is wrapped in invisible light blocks.</p>
 */
public class GigaBridgeFeature extends Feature<NoneFeatureConfiguration> {
	private static final ResourceKey<NoiseGeneratorSettings> GIGA_OCEAN = ResourceKey.create(
			Registries.NOISE_SETTINGS,
			Identifier.fromNamespaceAndPath(GigaStructureMod.MOD_ID, "giga_ocean")
	);

	private static final int HALF_WIDTH = 62;                 // deck z in [-62, 62]
	private static final int DECK_BOTTOM = 118;
	private static final int DECK_TOP = 121;
	private static final int SURFACE = 122;

	private static final int COL_PERIOD = 32;
	private static final int COL_RADIUS = 6;
	private static final int COL_BODY = 2 * COL_RADIUS;       // 12
	private static final int ARCH_SPAN = COL_PERIOD - COL_BODY; // 20
	private static final int ARCH_SPRING = 96;
	private static final int ARCH_RADIUS = ARCH_SPAN / 2;     // 10
	private static final int ARCH_HALF_BAND = 5;              // arch band in Z
	private static final int[] COLUMN_Z = {-57, 0, 57};

	private static final int PARAPET_TOP = 125;
	private static final int TOWER_Z = 61;
	private static final int TOWER_TOP = 132;
	private static final int CORNICE_Y = TOWER_TOP + 1;
	private static final int SPIRE_TOP = CORNICE_Y + 3;
	private static final int SMALL_ARCH_BASE = TOWER_TOP - 1;
	private static final int SMALL_ARCH_RISE = 6;

	private static final int LIGHT_HEIGHT = 160;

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

	private static final BlockState CORNICE = Blocks.SMOOTH_QUARTZ.defaultBlockState();
	private static final BlockState CAPITAL = Blocks.SMOOTH_QUARTZ.defaultBlockState();
	private static final BlockState PILLAR = Blocks.QUARTZ_PILLAR.defaultBlockState();
	private static final BlockState KEYSTONE = Blocks.QUARTZ_PILLAR.defaultBlockState();
	private static final BlockState PARAPET = Blocks.QUARTZ_BLOCK.defaultBlockState();
	private static final BlockState RAIL_SLAB = Blocks.SMOOTH_QUARTZ_SLAB.defaultBlockState();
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

		// Seabed first: placing the deck would otherwise corrupt the heightmap readings.
		int[][] floor = new int[16][16];
		for (int lx = 0; lx < 16; lx++) {
			for (int lz = 0; lz < 16; lz++) {
				floor[lx][lz] = safeFloorHeight(level, (chunkX << 4) + lx, (chunkZ << 4) + lz);
			}
		}

		for (int lx = 0; lx < 16; lx++) {
			int gx = (chunkX << 4) + lx;
			int r = Math.floorMod(gx, COL_PERIOD);
			int columnStartX = gx - r;
			boolean inColumn = r < COL_BODY;

			for (int lz = 0; lz < 16; lz++) {
				int z = (chunkZ << 4) + lz;
				if (Math.abs(z) > HALF_WIDTH) {
					continue;
				}
				int ground = floor[lx][lz];

				// Deck body.
				for (int y = DECK_BOTTOM; y <= DECK_TOP; y++) {
					put(built, level, pos, lx, lz, gx, y, z, palette(gx, y, z));
				}

				// Roadway, parapet and balustrade.
				if (Math.abs(z) == HALF_WIDTH) {
					put(built, level, pos, lx, lz, gx, SURFACE, z, PARAPET);
					put(built, level, pos, lx, lz, gx, SURFACE + 1, z, PARAPET);
					if (Math.floorMod(gx, 4) == 0) {
						put(built, level, pos, lx, lz, gx, SURFACE + 2, z, PILLAR);
						put(built, level, pos, lx, lz, gx, SURFACE + 3, z, PILLAR);
					} else {
						put(built, level, pos, lx, lz, gx, SURFACE + 2, z, RAIL_SLAB);
					}
				} else {
					put(built, level, pos, lx, lz, gx, SURFACE, z, palette(gx, SURFACE, z));
				}

				if (inColumn) {
					buildColumn(built, level, pos, lx, lz, gx, z, ground);
				} else {
					buildArch(built, level, pos, lx, lz, gx, z, r, ground);
				}

				// Ornamental towers and small arches above the parapet.
				buildOrnament(built, level, pos, lx, lz, gx, z);
			}
		}

		// Wrap every exposed face of the bridge in invisible light.
		for (int y = 0; y < LIGHT_HEIGHT; y++) {
			for (int lx = 0; lx < 16; lx++) {
				for (int lz = 0; lz < 16; lz++) {
					if (built[lx][lz][y]) {
						continue;
					}
					int gx = (chunkX << 4) + lx;
					int z = (chunkZ << 4) + lz;
					if (!hasBuiltNeighbour(built, lx, lz, y)) {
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

	private static boolean hasBuiltNeighbour(boolean[][][] built, int lx, int lz, int y) {
		if (lx > 0 && built[lx - 1][lz][y]) return true;
		if (lx < 15 && built[lx + 1][lz][y]) return true;
		if (lz > 0 && built[lx][lz - 1][y]) return true;
		if (lz < 15 && built[lx][lz + 1][y]) return true;
		if (y > 0 && built[lx][lz][y - 1]) return true;
		if (y < LIGHT_HEIGHT - 1 && built[lx][lz][y + 1]) return true;
		return false;
	}

	private static void buildColumn(boolean[][][] built, WorldGenLevel level, BlockPos.MutableBlockPos pos,
			int lx, int lz, int gx, int z, int ground) {
		int top = DECK_BOTTOM - 1;
		int baseTop = Math.min(ground + 3, top);
		int capitalBottom = Math.max(ground + 1, DECK_BOTTOM - 4);

		for (int y = ground + 1; y <= top; y++) {
			boolean flared = y <= baseTop || y >= capitalBottom;
			int radius = flared ? COL_RADIUS + 2 : COL_RADIUS;
			for (int zc : COLUMN_Z) {
				int dz = z - zc;
				int dx = gx - nearestColumnCenter(gx);
				if (dx * dx + dz * dz > radius * radius) {
					continue;
				}
				BlockState state;
				if (flared) {
					state = CAPITAL;
				} else if (Math.floorMod(z, 4) == 0) {
					state = PILLAR;   // fluting
				} else {
					state = palette(gx, y, z);
				}
				put(built, level, pos, lx, lz, gx, y, z, state);
			}
		}
	}

	private static void buildArch(boolean[][][] built, WorldGenLevel level, BlockPos.MutableBlockPos pos,
			int lx, int lz, int gx, int z, int r, int ground) {
		int u = r - COL_BODY;                                // 0..ARCH_SPAN-1
		double d = Math.abs(u - (ARCH_SPAN - 1) * 0.5);
		double h = Math.sqrt(Math.max(0.0, (double) ARCH_RADIUS * ARCH_RADIUS - d * d));
		int ring = ARCH_SPRING + (int) Math.floor(h);

		for (int zc : COLUMN_Z) {
			if (Math.abs(z - zc) > ARCH_HALF_BAND) {
				continue;
			}
			for (int y = Math.max(ring - 1, ground + 1); y <= Math.min(ring, DECK_BOTTOM); y++) {
				BlockState state = (d <= 0.5 && y == ring) ? KEYSTONE : palette(gx, y, z);
				put(built, level, pos, lx, lz, gx, y, z, state);
			}
			for (int y = Math.max(ring + 1, ground + 1); y <= DECK_BOTTOM - 1; y++) {
				put(built, level, pos, lx, lz, gx, y, z, palette(gx, y, z));
			}
		}
	}

	private static void buildOrnament(boolean[][][] built, WorldGenLevel level, BlockPos.MutableBlockPos pos,
			int lx, int lz, int gx, int z) {
		if (Math.abs(Math.abs(z) - TOWER_Z) > 1) {
			return;
		}
		int center = nearestColumnCenter(gx);
		int phase = Math.floorMod(gx - center, COL_PERIOD);

		// Tower body above the deck edge (3x3 footprint).
		if (Math.abs(gx - center) <= 1) {
			for (int y = SURFACE + 1; y <= TOWER_TOP; y++) {
				put(built, level, pos, lx, lz, gx, y, z, y == TOWER_TOP - 1 ? PILLAR : PARAPET);
			}
			put(built, level, pos, lx, lz, gx, CORNICE_Y, z, CORNICE);
			if (gx == center && Math.abs(z) == TOWER_Z) {
				for (int y = CORNICE_Y + 1; y <= SPIRE_TOP; y++) {
					put(built, level, pos, lx, lz, gx, y, z, y == SPIRE_TOP ? KEYSTONE : PILLAR);
				}
			}
			return;
		}

		if (Math.abs(z) != TOWER_Z) {
			return;
		}

		// Small arch joining neighbouring towers.
		int distance = Math.min(phase, COL_PERIOD - phase);   // 0..16 from tower
		int height = (int) Math.round(SMALL_ARCH_RISE * Math.sin(Math.PI * distance / (double) COL_PERIOD));
		for (int y = SMALL_ARCH_BASE; y <= SMALL_ARCH_BASE + height; y++) {
			put(built, level, pos, lx, lz, gx, y, z, y == SMALL_ARCH_BASE + height ? CORNICE : PARAPET);
		}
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
