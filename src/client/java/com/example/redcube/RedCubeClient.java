package com.example.redcube;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;

public class RedCubeClient implements ClientModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger("redcube");

	/** Players who are already dead and had the effect played. */
	private final Set<UUID> handled = new HashSet<>();
	private final List<CubeEffect> effects = new ArrayList<>();
	private ClientLevel lastLevel;

	@Override
	public void onInitializeClient() {
		LOGGER.info("[RedCube] mod loaded");
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) {
			handled.clear();
			effects.clear();
			lastLevel = null;
			return;
		}
		if (level != lastLevel) { // changed dimension / world
			handled.clear();
			effects.clear();
			lastLevel = level;
		}

		for (Player p : level.players()) {
			if (p.isDeadOrDying()) {
				if (handled.add(p.getUUID())) {
					LOGGER.info("[RedCube] effect started");
					effects.add(new CubeEffect(level, p.getX(), p.getY(), p.getZ()));
				}
			} else {
				handled.remove(p.getUUID());
			}
		}

		effects.removeIf(CubeEffect::tick);
	}
}
