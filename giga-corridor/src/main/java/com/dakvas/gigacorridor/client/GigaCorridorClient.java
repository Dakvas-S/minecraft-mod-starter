package com.dakvas.gigacorridor.client;

import com.dakvas.gigacorridor.GigaCorridorMod;
import com.dakvas.gigacorridor.corridor.CorridorReplicator;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * Client-side screen fade: whenever the player changes dimension (entering the
 * corridor void or leaving it by death/respawn), a black overlay fades out.
 */
public class GigaCorridorClient implements ClientModInitializer {
	private static final int FADE_TICKS = 30;
	private static final Identifier FADE_ID = Identifier.fromNamespaceAndPath(GigaCorridorMod.MOD_ID, "fade");

	private static int fade = 0;
	private static ResourceKey<Level> lastDimension = null;

	@Override
	public void onInitializeClient() {
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			ClientLevel level = client.level;
			ResourceKey<Level> dim = level == null ? null : level.dimension();
			if (dim != null && !dim.equals(lastDimension)) {
				if (lastDimension != null) {
					// Dimension changed: start fully black and fade in.
					fade = FADE_TICKS;
				}
				lastDimension = dim;
			}
			if (fade > 0) {
				fade--;
			}
		});

		HudElementRegistry.addLast(FADE_ID, (graphics, deltaTracker) -> {
			if (fade <= 0) {
				return;
			}
			int alpha = Math.min(255, Math.max(0, (int) (255.0F * fade / FADE_TICKS)));
			graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), alpha << 24);
		});
	}
}
