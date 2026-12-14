package com.dakvas.gigastructure;

import com.dakvas.gigastructure.bridge.GigaBridgeFeature;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;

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

		LOGGER.info("Giga Structure loaded");
	}

	@SuppressWarnings("unchecked")
	private void registerFeature() {
		Feature<?> feature = new GigaBridgeFeature(NoneFeatureConfiguration.CODEC);
		Registry.register(BuiltInRegistries.FEATURE, id("giga_bridge"), feature);
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
