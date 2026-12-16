package com.dakvas.gigaroom;

import com.dakvas.gigaroom.block.PurpleLightBlock;
import com.dakvas.gigaroom.room.RoomReplicator;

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
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Giga Room — entry point.
 *
 * <p>Вайбкодинг — наше всё!</p>
 *
 * <p>Отдельный мод: бесконечная комната-ловушка. Коснувшись блока
 * {@code gigaroom:purple_light}, игрок попадает в пустое измерение
 * {@code gigaroom:void} внутри комнаты 7×7×7; при прокапывании в соседнюю
 * комнату вокруг неё достраиваются новые комнаты.</p>
 */
public class GigaRoomMod implements ModInitializer {
	public static final String MOD_ID = "gigaroom";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static final ResourceKey<CreativeModeTab> BUILDING_BLOCKS_TAB = ResourceKey.create(
			Registries.CREATIVE_MODE_TAB,
			Identifier.parse("minecraft:building_blocks")
	);

	/** gigaroom:purple_light — невидимый неосязаемый источник света и триггер ловушки. */
	public static final ResourceKey<Block> PURPLE_LIGHT_KEY = ResourceKey.create(
			Registries.BLOCK,
			Identifier.fromNamespaceAndPath(MOD_ID, "purple_light")
	);

	public static final Block PURPLE_LIGHT = new PurpleLightBlock(
			BlockBehaviour.Properties.of()
					.setId(PURPLE_LIGHT_KEY)
					.replaceable()
					.strength(-1.0F, 3600000.8F)
					.lightLevel(state -> 15)
					.noLootTable()
					.noCollision()
					.noOcclusion()
					.pushReaction(PushReaction.DESTROY)
					.isViewBlocking((state, level, pos) -> false)
					.isSuffocating((state, level, pos) -> false)
					.isValidSpawn((state, level, pos, entityType) -> false)
					.noTerrainParticles()
	);

	public static final ResourceKey<Item> PURPLE_LIGHT_ITEM_KEY = ResourceKey.create(
			Registries.ITEM,
			Identifier.fromNamespaceAndPath(MOD_ID, "purple_light")
	);

	public static final Item PURPLE_LIGHT_ITEM = new BlockItem(
			PURPLE_LIGHT,
			new Item.Properties()
					.setId(PURPLE_LIGHT_ITEM_KEY)
					.useBlockDescriptionPrefix()
	);

	@Override
	public void onInitialize() {
		Registry.register(BuiltInRegistries.BLOCK, PURPLE_LIGHT_KEY, PURPLE_LIGHT);
		Registry.register(BuiltInRegistries.ITEM, PURPLE_LIGHT_ITEM_KEY, PURPLE_LIGHT_ITEM);

		CreativeModeTabEvents.modifyOutputEvent(BUILDING_BLOCKS_TAB)
				.register(output -> output.accept(PURPLE_LIGHT_ITEM));

		RoomReplicator.register();

		LOGGER.info("Giga Room loaded — vibe coding is everything!");
	}
}
