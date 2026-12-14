package com.dakvas.gigacorridor;

import com.dakvas.gigacorridor.corridor.CorridorReplicator;

import net.fabricmc.api.ModInitializer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Giga Corridor — entry point.
 *
 * <p>Вайбкодинг — наше всё!</p>
 *
 * <p>Отдельный мод: бесконечный коридор, который работает во всех типах миров
 * и не зависит от Giga Structure.</p>
 */
public class GigaCorridorMod implements ModInitializer {
	public static final String MOD_ID = "gigacorridor";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		CorridorReplicator.register();
		LOGGER.info("Giga Corridor loaded — vibe coding is everything!");
	}
}
