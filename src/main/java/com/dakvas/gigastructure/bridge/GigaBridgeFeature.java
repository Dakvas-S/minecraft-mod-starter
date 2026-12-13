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
 * An infinite, perfectly straight arch bridge generated along the X axis in the
 * Giga Bridge world type. Solid, built from mixed white blocks, with invisible
 * light blocks on top so no hostile mobs spawn on it.
 */
public class GigaBridgeFeature extends Feature<NoneFeatureConfiguration> {
	private static final ResourceKey<NoiseGeneratorSettings> GIGA_OCEAN = ResourceKey.create(
			Registries.NOISE_SETTINGS,
			Identifier.fromNamespaceAndPath(GigaStructureMod.MOD_ID, "giga_ocean")
	);

	private static final BlockState[] PALETTE = {
			Blocks.POLISHED_DIORITE.defaultBlockState(),
			Blocks.CALCITE.defaultBlockState(),
			Blocks.SMOOTH_QUARTZ.defaultBlockState(),
			Blocks.QUARTZ_BLOCK.defaultBlockState(),
			Blocks.STRIPPED_PALE_OAK_WOOD.defaultBlockState(),
			Blocks.STRIPPED_PALE_OAK_LOG.defaultBlockState()
	};
	private static final int[] WEIGHTS = {4, 3, 2, 2, 2, 1};

	private static final int PERIOD = 24;
	private static final int PIER = 2;
	private static final int DECK_BOTTOM = 72;
	private static final int DECK_TOP = 77;
	private static final int ARCH_APEX = 66;
	private static final int SPAN = PERIOD - 2 * PIER;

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
		if (chunkZ != 0) {
			return false;
		}

		WorldGenLevel level = context.level();
		int minY = noiseBased.getMinY();

		BlockState light = Blocks.LIGHT.defaultBlockState();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

		for (int localX = 0; localX < 16; localX++) {
			int globalX = (chunkX << 4) + localX;
			int r = Math.floorMod(globalX, PERIOD);
			boolean pier = r < PIER || r >= PERIOD - PIER;

			for (int z = 0; z < 16; z++) {
				int seabed = safeFloorHeight(level, globalX, z, minY);

				int solidFrom;
				if (pier) {
					solidFrom = Math.min(seabed, DECK_BOTTOM - 1);
				} else {
					int rr = r - PIER;
					double u = (double) rr / (SPAN - 1);
					double curve = Math.pow(Math.sin(Math.PI * u), 0.66);
					int apex = Math.min(ARCH_APEX, DECK_BOTTOM - 2);
					double bottom = seabed + (apex - seabed) * curve;
					solidFrom = (int) Math.floor(bottom);
				}
				if (solidFrom > DECK_BOTTOM - 1) {
					solidFrom = DECK_BOTTOM - 1;
				}

				for (int y = solidFrom; y <= DECK_TOP; y++) {
					pos.set(globalX, y, z);
					level.setBlock(pos, palette(globalX, y, z), 2);
				}

				pos.set(globalX, DECK_TOP + 1, z);
				if (level.getBlockState(pos).canBeReplaced()) {
					level.setBlock(pos, light, 2);
				}
			}
		}
		return true;
	}

	private static int safeFloorHeight(WorldGenLevel level, int x, int z, int minY) {
		try {
			int h = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z);
			if (h >= minY) {
				return h;
			}
		} catch (Throwable ignored) {
			// fall through to the fixed fallback
		}
		return 40;
	}

	private BlockState palette(int x, int y, int z) {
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
