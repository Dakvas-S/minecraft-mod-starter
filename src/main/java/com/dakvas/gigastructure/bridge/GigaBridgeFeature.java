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
 * A gigantic, perfectly straight arch bridge generated along the X axis in the
 * Giga Bridge world type.
 *
 * <p>Deck is 31 blocks wide and sits high above the ocean, carried by massive
 * full-width columns and huge semicircular arches between them. Decorated with
 * cornice, parapet railings, fluting, contrasting capitals and keystones, and
 * overhead arch ribs. Built from mixed white blocks; invisible light blocks on
 * the roadway stop hostile spawns.</p>
 */
public class GigaBridgeFeature extends Feature<NoneFeatureConfiguration> {
	private static final ResourceKey<NoiseGeneratorSettings> GIGA_OCEAN = ResourceKey.create(
			Registries.NOISE_SETTINGS,
			Identifier.fromNamespaceAndPath(GigaStructureMod.MOD_ID, "giga_ocean")
	);

	// Bridge dimensions (along the X axis, straight, infinite).
	private static final int HALF_WIDTH = 15;         // z in [-15, 15] -> 31 blocks wide
	private static final int DECK_BOTTOM = 82;        // underside of the deck mass
	private static final int DECK_TOP = 87;           // top of the deck mass
	private static final int SURFACE = 88;            // walking surface

	// Arch rhythm.
	private static final int PERIOD = 48;             // column + arch, repeating along X
	private static final int COLUMN_WIDTH = 8;        // massive columns between arches
	private static final int SPAN = PERIOD - COLUMN_WIDTH; // 40
	private static final int RADIUS = SPAN / 2;       // 20
	private static final int SPRING = 64;             // arch springing line (just above the sea)

	// Overhead ribs across the deck.
	private static final int RIB_PERIOD = 16;
	private static final int RIB_RISE = 8;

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
	private static final BlockState PILLAR = Blocks.QUARTZ_PILLAR.defaultBlockState();
	private static final BlockState SOFFIT = Blocks.SMOOTH_QUARTZ.defaultBlockState();
	private static final BlockState KEYSTONE = Blocks.QUARTZ_PILLAR.defaultBlockState();
	private static final BlockState RAIL = Blocks.PALE_OAK_FENCE.defaultBlockState();
	private static final BlockState COPING = Blocks.SMOOTH_QUARTZ.defaultBlockState();
	private static final BlockState RIB = Blocks.SMOOTH_QUARTZ.defaultBlockState();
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
		// The bridge occupies chunk rows z=-1 and z=0 (31 blocks, z in [-15,15]).
		if (chunkZ != -1 && chunkZ != 0) {
			return false;
		}

		WorldGenLevel level = context.level();
		int minY = noiseBased.getMinY();

		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

		for (int localX = 0; localX < 16; localX++) {
			int gx = (chunkX << 4) + localX;
			int r = Math.floorMod(gx, PERIOD);

			for (int localZ = 0; localZ < 16; localZ++) {
				int z = (chunkZ << 4) + localZ;
				if (Math.abs(z) > HALF_WIDTH) {
					continue;
				}

				// --- Deck mass (every column and arch). ---
				for (int y = DECK_BOTTOM; y <= DECK_TOP; y++) {
					set(pos, level, gx, y, z, palette(gx, y, z));
				}
				// Walking surface + edge coping + railing.
				if (Math.abs(z) == HALF_WIDTH) {
					set(pos, level, gx, SURFACE, z, COPING);
					set(pos, level, gx, SURFACE + 1, z, RAIL);
				} else {
					set(pos, level, gx, SURFACE, z, palette(gx, SURFACE, z));
					// Invisible light just above the roadway to stop spawns.
					set(pos, level, gx, SURFACE + 1, z, LIGHT);
				}

				int seabed = safeFloorHeight(level, gx, z, minY);

				if (r < COLUMN_WIDTH) {
					buildColumn(pos, level, gx, z, seabed);
				} else {
					buildArch(pos, level, gx, z, r, seabed);
				}
			}

			// --- Overhead arch ribs (vertical arches on top). ---
			if (Math.floorMod(gx, RIB_PERIOD) == 0) {
				buildRib(pos, level, gx);
			}
		}
		return true;
	}

	private static void buildColumn(BlockPos.MutableBlockPos pos, WorldGenLevel level, int gx, int z, int seabed) {
		int top = DECK_BOTTOM - 1;
		int baseTop = seabed + 2;
		for (int y = seabed + 1; y <= top; y++) {
			BlockState state;
			if (y <= baseTop) {
				state = COLUMN_BASE;
			} else if (y >= CAPITAL_Y()) {
				state = CAPITAL;
			} else if (isFlute(z)) {
				state = PILLAR;
			} else {
				state = palette(gx, y, z);
			}
			set(pos, level, gx, y, z, state);
		}
	}

	private static void buildArch(BlockPos.MutableBlockPos pos, WorldGenLevel level, int gx, int z, int r, int seabed) {
		int u = r - COLUMN_WIDTH;                 // 0..SPAN-1
		double d = Math.abs(u - (SPAN - 1) * 0.5);
		double h = Math.sqrt(Math.max(0.0, (double) RADIUS * RADIUS - d * d));
		int soffit = SPRING + (int) Math.floor(h);
		int solidFrom = Math.min(soffit, DECK_BOTTOM - 1);
		if (solidFrom < seabed + 1) {
			solidFrom = seabed + 1;
		}

		for (int y = solidFrom; y <= DECK_BOTTOM - 1; y++) {
			BlockState state;
			if (y == soffit) {
				state = (d <= 1.0) ? KEYSTONE : SOFFIT;
			} else {
				state = palette(gx, y, z);
			}
			set(pos, level, gx, y, z, state);
		}
	}

	private static void buildRib(BlockPos.MutableBlockPos pos, WorldGenLevel level, int gx) {
		for (int zu = 0; zu <= HALF_WIDTH; zu++) {
			double t = (double) zu / HALF_WIDTH;
			int height = 1 + (int) Math.round(RIB_RISE * (1.0 - t * t));
			int apex = SURFACE + 1 + height;
			for (int y = SURFACE + 1; y <= apex; y++) {
				BlockState state = (zu == 0) ? KEYSTONE : RIB;
				if (zu == 0) {
					set(pos, level, gx, y, 0, state);
				} else {
					set(pos, level, gx, y, zu, state);
					set(pos, level, gx, y, -zu, state);
				}
			}
		}
	}

	private static int CAPITAL_Y() {
		return DECK_BOTTOM - 3;
	}

	private static boolean isFlute(int z) {
		int az = Math.abs(z);
		return az % 4 == 0;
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
