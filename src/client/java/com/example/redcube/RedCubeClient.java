package com.example.redcube;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.player.Player;

public class RedCubeClient implements ClientModInitializer {
	/** Players who are already dead and had the effect played. */
	private final Set<UUID> handled = new HashSet<>();
	private final List<CubeEffect> effects = new ArrayList<>();
	private ClientLevel lastLevel;

	@Override
	public void onInitializeClient() {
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
			if (p == mc.player) continue;
			if (p.isDeadOrDying()) {
				if (handled.add(p.getUUID())) {
					effects.add(new CubeEffect(level, p.getX(), p.getY(), p.getZ()));
				}
			} else {
				handled.remove(p.getUUID());
			}
		}

		effects.removeIf(CubeEffect::tick);
	}
}
