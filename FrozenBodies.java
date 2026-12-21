package com.example.redcube;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.world.entity.Entity;

/**
 * Список убитых игроков, чьи модели мы пока НЕ даём игре удалить.
 * Обычно через секунду после смерти модель игрока исчезает: сервер присылает «удали сущность».
 * Миксин ClientLevelMixin пропускает такое удаление для тех, кто записан здесь.
 */
public final class FrozenBodies {
	private static final Set<Integer> IDS = new HashSet<>();

	private FrozenBodies() {
	}

	public static void freeze(Entity e) {
		IDS.add(e.getId());
	}

	public static boolean isFrozen(int entityId) {
		return IDS.contains(entityId);
	}

	/** Больше не держим модель и удаляем её сами. */
	public static void release(Entity e) {
		if (IDS.remove(e.getId())) {
			try {
				e.discard();
			} catch (Throwable ignored) {
			}
		}
	}

	public static void clear() {
		IDS.clear();
	}
}
