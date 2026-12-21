package com.example.redcube;

import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

public class RedCubeClient implements ClientModInitializer {
	private static final Logger LOGGER = LoggerFactory.getLogger("redcube");

	/** Performance limits (good for weak PCs). */
	private static final int MAX_EFFECTS = 2;          // at most this many cubes at once
	private static final double MAX_DISTANCE = 48.0;   // ignore deaths farther than this (blocks)

	/** Death positions received from the server, waiting to be turned into effects. */
	private static final List<double[]> PENDING = new ArrayList<>();

	private final List<CubeEffect> effects = new ArrayList<>();
	private ClientLevel lastLevel;

	/** Called by the mixin when the server says a player died. */
	public static void onPlayerDeath(double x, double y, double z) {
		PENDING.add(new double[] { x, y, z });
	}

	@Override
	public void onInitializeClient() {
		LOGGER.info("[RedCube] mod loaded");
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	private void clearAll() {
		for (CubeEffect e : effects) {
			e.cancel();
		}
		effects.clear();
		PENDING.clear();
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

		for (double[] d : PENDING) {
			boolean near = mc.player.distanceToSqr(d[0], d[1], d[2]) <= MAX_DISTANCE * MAX_DISTANCE;
			if (near && effects.size() < MAX_EFFECTS) {
				LOGGER.info("[RedCube] effect started");
				effects.add(new CubeEffect(level, d[0], d[1], d[2]));
			}
		}
		PENDING.clear();

		if (!effects.isEmpty()) {
			effects.removeIf(CubeEffect::tick);
		}
	}
}
