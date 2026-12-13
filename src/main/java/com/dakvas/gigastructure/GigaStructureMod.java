package com.dakvas.gigastructure;

import net.fabricmc.api.ModInitializer;

import net.minecraft.resources.Identifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry point of the Giga Structure mod.
 *
 * <p>The mod is meant to generate very large, multi-chunk structures in the
 * world. The scaffold in this branch only reserves the naming and the package
 * layout; the generation code lives on the {@code mod/giga-structure-dev}
 * branch.</p>
 */
public class GigaStructureMod implements ModInitializer {
	public static final String MOD_ID = "gigastructure";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		LOGGER.info("Giga Structure scaffold loaded");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
