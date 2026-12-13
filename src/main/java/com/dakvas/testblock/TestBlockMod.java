package com.dakvas.testblock;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class TestBlockMod implements ModInitializer {
	public static final String MOD_ID = "testblock";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static final ResourceKey<CreativeModeTab> BUILDING_BLOCKS_TAB = ResourceKey.create(
			Registries.CREATIVE_MODE_TAB,
			Identifier.parse("minecraft:building_blocks")
	);

	public static final ResourceKey<Block> TEST_BLOCK_KEY = ResourceKey.create(
			Registries.BLOCK,
			Identifier.fromNamespaceAndPath(MOD_ID, "test_block")
	);

	public static final Block TEST_BLOCK = new Block(
			BlockBehaviour.Properties.of()
					.setId(TEST_BLOCK_KEY)
					.mapColor(MapColor.COLOR_MAGENTA)
					.strength(2.0F)
					.sound(SoundType.AMETHYST)
	);

	public static final ResourceKey<Item> TEST_BLOCK_ITEM_KEY = ResourceKey.create(
			Registries.ITEM,
			Identifier.fromNamespaceAndPath(MOD_ID, "test_block")
	);

	public static final Item TEST_BLOCK_ITEM = new BlockItem(
			TEST_BLOCK,
			new Item.Properties()
					.setId(TEST_BLOCK_ITEM_KEY)
					.useBlockDescriptionPrefix()
	);

	@Override
	public void onInitialize() {
		Registry.register(BuiltInRegistries.BLOCK, TEST_BLOCK_KEY, TEST_BLOCK);
		Registry.register(BuiltInRegistries.ITEM, TEST_BLOCK_ITEM_KEY, TEST_BLOCK_ITEM);

		CreativeModeTabEvents.modifyOutputEvent(BUILDING_BLOCKS_TAB)
				.register(output -> output.accept(TEST_BLOCK_ITEM));

		LOGGER.info("Test Block mod initialized");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
