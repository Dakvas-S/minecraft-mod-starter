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
 * A gigantic, perfectly straight arch bridge along the X axis, generated only in
 * the Giga Bridge world type.
 *
 * <p>Each chunk writes only its own slice of the bridge; because the feature is
 * attached to every ocean biome, the slices line up into a continuous bridge.
 * The deck is 125 blocks wide and rides high above the sea on massive 24-wide
 * piers separated by 96-wide semicircular arches. Solid white parapets, cornice,
 * capitals, pier fluting and random block mixing give it volume.</p>
 */
public class GigaBridgeFeature extends Feature<NoneFeatureConfiguration> {
	private static final ResourceKey<NoiseGeneratorSettings> GIGA_OCEAN = ResourceKey.create(
			Registries.NOISE_SETTINGS,
			Identifier.fromNamespaceAndPath(GigaStructureMod.MOD_ID, "giga_ocean")
	);

	// Geometry along X (straight, infinite).
	private static final int HALF_WIDTH = 62;                       // deck z in [-62, 62]
	private static final int PIER = 24;                             // pier thickness along X
	private static final int RADIUS = 48;
	private static final int SPAN = 2 * RADIUS;                     // 96
	private static final int PERIOD = PIER + SPAN;                  // 120
	private static final int SPRING = 70;                           // arch springing line

	private static final int DECK_BOTTOM = SPRING + RADIUS;         // 118
	private static final int DECK_TOP = DECK_BOTTOM + 3;            // 121
	private static final int SURFACE = DECK_TOP + 1;                // 122
	private static final int PARAPET_TOP = SURFACE + 2;             // 124
	private static final int POST_TOP = SURFACE + 3;                // 125

	private static final int MIN_CHUNK_Z = -(HALF_WIDTH / 16) - 1;  // -4
	private static final int MAX_CHUNK_Z = HALF_WIDTH / 16;         // 3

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
	private static final BlockState COPING = Blocks.SMOOTH_QUARTZ.defaultBlockState();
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
		if (chunkZ < MIN_CHUNK_Z || chunkZ > MAX_CHUNK_Z) {
			return false;
		}

		WorldGenLevel level = context.level();
		int minY = noiseBased.getMinY();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

		// Read the seabed BEFORE placing anything: writing deck blocks updates the
		// heightmap and would otherwise hide the piers and arches.
		int[][] seabed = new int[16][16];
		for (int lx = 0; lx < 16; lx++) {
			for (int lz = 0; lz < 16; lz++) {
				seabed[lx][lz] = safeFloorHeight(level, (chunkX << 4) + lx, (chunkZ << 4) + lz, minY);
			}
		}

		for (int lx = 0; lx < 16; lx++) {
			int gx = (chunkX << 4) + lx;
			int r = Math.floorMod(gx, PERIOD);
			boolean pier = r < PIER;

			for (int lz = 0; lz < 16; lz++) {
				int z = (chunkZ << 4) + lz;
				int az = Math.abs(z);
				if (az > HALF_WIDTH) {
					continue;
				}
				int floor = seabed[lx][lz];

				// Deck mass.
				for (int y = DECK_BOTTOM; y <= DECK_TOP; y++) {
					set(pos, level, gx, y, z, palette(gx, y, z));
				}

				// Roadway, parapet and invisible light.
				if (az == HALF_WIDTH) {
					set(pos, level, gx, SURFACE, z, PARAPET);
					set(pos, level, gx, SURFACE + 1, z, PARAPET);
					set(pos, level, gx, PARAPET_TOP, z, COPING);
					if (Math.floorMod(gx, 6) == 0) {
						set(pos, level, gx, POST_TOP, z, PILLAR);
					}
				} else {
					set(pos, level, gx, SURFACE, z, palette(gx, SURFACE, z));
					set(pos, level, gx, SURFACE + 1, z, LIGHT);
				}

				if (pier) {
					buildPier(pos, level, gx, z, floor);
				} else {
					buildArch(pos, level, gx, z, r, floor);
				}
			}

			// Protruding cornice and pier capital caps outside the deck edges.
			if (chunkZ == MAX_CHUNK_Z) {
				corniceEdge(pos, level, gx, HALF_WIDTH + 1, r < PIER);
			}
			if (chunkZ == MIN_CHUNK_Z) {
				corniceEdge(pos, level, gx, -(HALF_WIDTH + 1), r < PIER);
			}
		}
		return true;
	}

	private static void corniceEdge(BlockPos.MutableBlockPos pos, WorldGenLevel level, int gx, int z, boolean pier) {
		set(pos, level, gx, DECK_TOP + 1, z, CORNICE);
		if (pier) {
			set(pos, level, gx, DECK_BOTTOM - 2, z, CAPITAL);
			set(pos, level, gx, DECK_BOTTOM - 1, z, CAPITAL);
		}
	}

	private static void buildPier(BlockPos.MutableBlockPos pos, WorldGenLevel level, int gx, int z, int floor) {
		int top = DECK_BOTTOM - 1;
		int baseTop = Math.min(floor + 2, top);
		int capitalBottom = Math.max(floor + 1, DECK_BOTTOM - 4);
		boolean flute = Math.floorMod(z, 8) == 0;

		for (int y = floor + 1; y <= top; y++) {
			BlockState state;
			if (y <= baseTop) {
				state = CORNICE;
			} else if (y >= capitalBottom) {
				state = CAPITAL;
			} else if (flute) {
				state = PILLAR;
			} else {
				state = palette(gx, y, z);
			}
			set(pos, level, gx, y, z, state);
		}
	}

	private static void buildArch(BlockPos.MutableBlockPos pos, WorldGenLevel level, int gx, int z, int r, int floor) {
		int u = r - PIER;                                // 0..SPAN-1
		double d = Math.abs(u - (SPAN - 1) * 0.5);
		double h = Math.sqrt(Math.max(0.0, (double) RADIUS * RADIUS - d * d));
		int ring = SPRING + (int) Math.floor(h);         // 76..118

		// Arch ring: two blocks thick along the curve, keystone at the crown.
		for (int y = Math.max(ring - 1, floor + 1); y <= Math.min(ring, DECK_BOTTOM); y++) {
			BlockState state = (d <= 1.0 && y == ring) ? KEYSTONE : palette(gx, y, z);
			set(pos, level, gx, y, z, state);
		}

		// Spandrel above the ring up to the deck.
		for (int y = Math.max(ring + 1, floor + 1); y <= DECK_BOTTOM - 1; y++) {
			set(pos, level, gx, y, z, palette(gx, y, z));
		}
	}

	private static void set(BlockPos.MutableBlockPos pos, WorldGenLevel level, int x, int y, int z, BlockState state) {
		pos.set(x, y, z);
		level.setBlock(pos, state, 2);
	}

	private static int safeFloorHeight(WorldGenLevel level, int x, int z, int minY) {
		try {
			int h = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
			if (h >= minY) {
				return h;
			}
		} catch (Throwable ignored) {
			// fall through
		}
		return 40;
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
