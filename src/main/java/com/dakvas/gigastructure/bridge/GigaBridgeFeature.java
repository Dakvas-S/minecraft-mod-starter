package com.dakvas.gigastructure.bridge;

import com.dakvas.gigastructure.GigaStructureMod;
import com.mojang.serialization.Codec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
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
 * A gigantic, perfectly straight arch bridge along the X axis, generated only
 * in the Giga Bridge world type.
 *
 * <p>A 125-block-wide deck rides high above the ocean, carried by massive
 * 24-wide columns and huge 96-span semicircular arches with open spans between
 * piers. Decorated with solid white parapets, arch rings, keystones and column
 * bases/capitals; built from randomly mixed white blocks, with invisible light
 * blocks on the roadway preventing hostile spawns.</p>
 */
public class GigaBridgeFeature extends Feature<NoneFeatureConfiguration> {
	private static final ResourceKey<NoiseGeneratorSettings> GIGA_OCEAN = ResourceKey.create(
			Registries.NOISE_SETTINGS,
			Identifier.fromNamespaceAndPath(GigaStructureMod.MOD_ID, "giga_ocean")
	);

	// Bridge dimensions (along the X axis, straight, infinite).
	private static final int HALF_WIDTH = 62;          // z in [-62, 62] -> 125 blocks wide
	private static final int COLUMN_WIDTH = 24;        // massive columns between arches
	private static final int RADIUS = 48;              // arch radius
	private static final int SPRING = 70;              // arch springing line (just above the sea)
	private static final int PERIOD = COLUMN_WIDTH + 2 * RADIUS; // 120

	private static final int DECK_BOTTOM = SPRING + RADIUS;      // 118
	private static final int DECK_TOP = DECK_BOTTOM + 4;         // 122
	private static final int SURFACE = DECK_TOP + 1;             // 123

	// First and last chunk row the bridge occupies horizontally (z in [-62,62]).
	private static final int MIN_CHUNK_Z = -4;
	private static final int MAX_CHUNK_Z = 3;

	// White mixed palette (solid blocks only, no snow/wool).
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

	private static final BlockState COLUMN_BASE = Blocks.POLISHED_DIORITE.defaultBlockState();
	private static final BlockState CAPITAL = Blocks.SMOOTH_QUARTZ.defaultBlockState();
	private static final BlockState ARCH_RING = Blocks.SMOOTH_QUARTZ.defaultBlockState();
	private static final BlockState KEYSTONE = Blocks.QUARTZ_PILLAR.defaultBlockState();
	private static final BlockState PARAPET = Blocks.QUARTZ_BLOCK.defaultBlockState();
	private static final BlockState PARAPET_TOP = Blocks.SMOOTH_QUARTZ.defaultBlockState();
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

		for (int localX = 0; localX < 16; localX++) {
			int gx = (chunkX << 4) + localX;
			int r = Math.floorMod(gx, PERIOD);
			boolean column = r < COLUMN_WIDTH;

			for (int localZ = 0; localZ < 16; localZ++) {
				int z = (chunkZ << 4) + localZ;
				int az = Math.abs(z);
				if (az > HALF_WIDTH) {
					continue;
				}

				// Deck mass (over columns and arches alike).
				for (int y = DECK_BOTTOM; y <= DECK_TOP; y++) {
					set(pos, level, gx, y, z, palette(gx, y, z));
				}

				// Roadway, parapet and light.
				if (az == HALF_WIDTH) {
					set(pos, level, gx, SURFACE, z, PARAPET);
					set(pos, level, gx, SURFACE + 1, z, PARAPET);
					set(pos, level, gx, SURFACE + 2, z, PARAPET_TOP);
				} else {
					set(pos, level, gx, SURFACE, z, palette(gx, SURFACE, z));
					set(pos, level, gx, SURFACE + 1, z, LIGHT);
				}

				int seabed = safeFloorHeight(level, gx, z, minY);

				if (column) {
					buildColumn(pos, level, gx, z, seabed);
				} else {
					buildArch(pos, level, gx, z, r, seabed);
				}
			}
		}
		return true;
	}

	private static void buildColumn(BlockPos.MutableBlockPos pos, WorldGenLevel level, int gx, int z, int seabed) {
		int top = DECK_BOTTOM - 1;
		int baseTop = Math.min(seabed + 2, top);
		int capitalBottom = Math.max(seabed + 1, DECK_BOTTOM - 3);
		for (int y = seabed + 1; y <= top; y++) {
			BlockState state;
			if (y <= baseTop) {
				state = COLUMN_BASE;
			} else if (y >= capitalBottom) {
				state = CAPITAL;
			} else {
				state = palette(gx, y, z);
			}
			set(pos, level, gx, y, z, state);
		}
	}

	private static void buildArch(BlockPos.MutableBlockPos pos, WorldGenLevel level, int gx, int z, int r, int seabed) {
		int span = 2 * RADIUS;
		int u = r - COLUMN_WIDTH;                       // 0..span-1
		double d = Math.abs(u - (span - 1) * 0.5);
		double h = Math.sqrt(Math.max(0.0, (double) RADIUS * RADIUS - d * d));
		int ringY = SPRING + (int) Math.floor(h);       // center of the arch ring

		// Arch ring (reads as the curve), with a keystone at the crown.
		for (int y = Math.max(ringY - 1, seabed + 1); y <= Math.min(ringY, DECK_BOTTOM - 2); y++) {
			BlockState state = (d <= 1.0) ? KEYSTONE : ARCH_RING;
			set(pos, level, gx, y, z, state);
		}

		// Spandrel above the ring up to the deck.
		int spandrelFrom = Math.max(ringY + 1, seabed + 1);
		for (int y = spandrelFrom; y <= DECK_BOTTOM - 1; y++) {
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
		int h = (x * 0x9E3779B1) ^ (y * 0x85EBCA77) ^ (z * 0xC2B2AE3D) ^ 0x27D4EB2F;
		h = (h ^ (h >>> 15));
		int total = 0;
		for (int weight : WEIGHTS) {
			total += weight;
		}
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
