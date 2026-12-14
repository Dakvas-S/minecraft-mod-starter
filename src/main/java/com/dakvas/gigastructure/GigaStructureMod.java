package com.dakvas.gigastructure;

import com.dakvas.gigastructure.bridge.GigaBridgeFeature;
import com.dakvas.gigastructure.columns.GigaColumnsFeature;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point of the Giga Structure mod.
 */
public class GigaStructureMod implements ModInitializer {
	public static final String MOD_ID = "gigastructure";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		registerFeature();

		BiomeModifications.addFeature(
				BiomeSelectors.tag(BiomeTags.IS_OCEAN),
				GenerationStep.Decoration.TOP_LAYER_MODIFICATION,
				ResourceKey.create(Registries.PLACED_FEATURE, id("giga_bridge"))
		);
		BiomeModifications.addFeature(
				BiomeSelectors.tag(BiomeTags.IS_OCEAN),
				GenerationStep.Decoration.TOP_LAYER_MODIFICATION,
				ResourceKey.create(Registries.PLACED_FEATURE, id("giga_columns"))
		);

		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			ServerLevel overworld = server.overworld();
			ChunkGenerator generator = overworld.getChunkSource().getGenerator();
			if (generator instanceof NoiseBasedChunkGenerator noiseBased
					&& noiseBased.generatorSettings().unwrapKey().filter(GigaColumnsFeature.GIGA_COLUMNS::equals).isPresent()) {
				server.setRespawnData(LevelData.RespawnData.of(
						Level.OVERWORLD,
						new BlockPos(GigaColumnsFeature.SPAWN_X, GigaColumnsFeature.SPAWN_Y, GigaColumnsFeature.SPAWN_Z),
						0.0F, 0.0F));
			}
		});

		LOGGER.info("Giga Structure loaded");
	}

	@SuppressWarnings("unchecked")
	private void registerFeature() {
		Registry.register(BuiltInRegistries.FEATURE, id("giga_bridge"),
				new GigaBridgeFeature(NoneFeatureConfiguration.CODEC));
		Registry.register(BuiltInRegistries.FEATURE, id("giga_columns"),
				new GigaColumnsFeature(NoneFeatureConfiguration.CODEC));
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
