package com.example.redcube;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

public class RedCubeClient implements ClientModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger("redcube");

	/** Performance limits (good for weak PCs). */
	private static final int MAX_EFFECTS = 2;          // at most this many effects at once
	private static final double MAX_DISTANCE = 48.0;   // ignore deaths farther than this (blocks)

	/** Одна смерть: где она случилась и кто умер. */
	private record Death(double x, double y, double z, Entity victim) {
	}

	/** Deaths received from the server, waiting to be turned into effects. */
	private static final List<Death> PENDING = new ArrayList<>();

	private final List<DeathAnimation> effects = new ArrayList<>();
	private ClientLevel lastLevel;

	/** Called by the mixin when the server says a player died. */
	public static void onPlayerDeath(Player victim) {
		PENDING.add(new Death(victim.getX(), victim.getY(), victim.getZ(), victim));
	}

	@Override
	public void onInitializeClient() {
		RedCubeConfig.load();
		LOGGER.info("[RedCube] mod loaded");
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void clearAll() {
		for (DeathAnimation e : effects) {
			e.cancel();
		}
		effects.clear();
		PENDING.clear();
		FrozenBodies.clear();
	}

	private void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level == null || mc.player == null) {
			clearAll();
			lastLevel = null;
			return;
		}
		if (level != lastLevel) { // changed dimension / world
			clearAll();
			lastLevel = level;
		}

		for (Death d : PENDING) {
			boolean near = mc.player.distanceToSqr(d.x(), d.y(), d.z()) <= MAX_DISTANCE * MAX_DISTANCE;
			if (near && effects.size() < MAX_EFFECTS) {
				LOGGER.info("[RedCube] effect started: {}", RedCubeConfig.animation());
				effects.add(RedCubeConfig.animation().create(level, d.x(), d.y(), d.z(), d.victim()));
			}
		}
		PENDING.clear();

		if (!effects.isEmpty()) {
			effects.removeIf(DeathAnimation::tick);
		}
	}
}
