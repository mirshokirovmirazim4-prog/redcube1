package com.example.redcube;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

/** Список всех анимаций мода. Новая анимация = новая строка здесь + строка в create(). */
public enum AnimationType {
	SEALING_CUBE("Печатающий куб"),
	HAND_CRUSH("Гигантская рука");

	private final String title;

	AnimationType(String title) {
		this.title = title;
	}

	/** Название, которое будет показано в меню. */
	public String title() {
		return title;
	}

	/** Следующая анимация по кругу. */
	public AnimationType next() {
		AnimationType[] all = values();
		return all[(ordinal() + 1) % all.length];
	}

	/**
	 * Создаёт анимацию в точке смерти игрока.
	 * victim - убитый игрок (нужен тем анимациям, которые показывают его модель).
	 */
	DeathAnimation create(ClientLevel level, double x, double y, double z, Entity victim) {
		return switch (this) {
			case SEALING_CUBE -> new CubeEffect(level, x, y, z);
			case HAND_CRUSH -> new HandCrushEffect(level, x, y, z, victim);
		};
	}
}
