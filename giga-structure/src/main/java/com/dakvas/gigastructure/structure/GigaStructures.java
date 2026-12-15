package com.dakvas.gigastructure.structure;

import com.dakvas.gigastructure.GigaStructureMod;

import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.levelgen.structure.Structure;

import java.util.List;

/**
 * Names of the giant structures the mod will generate.
 *
 * <p>These are the canonical IDs. Every structure gets its own class in this
 * package and a matching entry in the worldgen bootstrap once implemented.</p>
 */
public final class GigaStructures {
	private GigaStructures() {
	}

	public static final ResourceKey<Structure> GIGA_TOWER = key("giga_tower");
	public static final ResourceKey<Structure> GIGA_VAULT = key("giga_vault");
	public static final ResourceKey<Structure> GIGA_BRIDGE = key("giga_bridge");
	public static final ResourceKey<Structure> GIGA_FORGE = key("giga_forge");

	/** All planned structures, in registration order. */
	public static final List<ResourceKey<Structure>> ALL = List.of(
			GIGA_TOWER,
			GIGA_VAULT,
			GIGA_BRIDGE,
			GIGA_FORGE
	);

	private static ResourceKey<Structure> key(String path) {
		return ResourceKey.create(
				net.minecraft.core.registries.Registries.STRUCTURE,
				Identifier.fromNamespaceAndPath(GigaStructureMod.MOD_ID, path)
		);
	}
}
