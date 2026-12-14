package com.dakvas.gigastructure;

import com.dakvas.gigastructure.bridge.GigaBridgeFeature;
import com.dakvas.gigastructure.columns.GigaColumnsFeature;
import com.dakvas.gigastructure.corridor.CorridorReplicator;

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
 * Giga Structure — entry point.
 *
 * <p>Вайбкодинг — наше всё!</p>
 *
 * <p>Регистрирует фичи генерации (Giga Bridge и Giga Columns), подключает их к
 * океанским биомам и выставляет точку спавна под потолком в мире Giga Columns.
 * Сама геометрия и блоки живут в классах {@code bridge} и {@code columns}.</p>
 */
public class GigaStructureMod implements ModInitializer {
	public static final String MOD_ID = "gigastructure";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		// Фичи регистрируются в ванильном реестре FEATURE под нашим namespace.
		// Данные (configured/placed feature) лежат в data/gigastructure/worldgen.
		registerFeature();

		// Прикрепляем размещённые фичи к океанским биомам на шаге TOP_LAYER_MODIFICATION.
		// Сами фичи проверяют noise_settings и работают только в своих типах миров:
		//   giga_bridge  -> gigastructure:giga_ocean
		//   giga_columns -> gigastructure:giga_columns
		// Поэтому в обычных мирах они не генерируются.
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

		// Giga Columns: спавн под потолком, на платформе, которую строит GigaColumnsFeature
		// (чанк 7,7, центр 124,124, поверхность платформы y=63 -> игрок встаёт на y=64).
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

		// Giga Corridor: работает во всех типах миров — если игрок заперт в замкнутом
		// коридоре 1x2 с дверями с двух сторон, коридор тиражируется во все стороны.
		CorridorReplicator.register();

		LOGGER.info("Giga Structure loaded — vibe coding is everything!");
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
