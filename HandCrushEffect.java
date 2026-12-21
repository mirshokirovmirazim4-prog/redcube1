package com.example.redcube;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

/**
 * Анимация «гигантская рука».
 * Модель убитого игрока НЕ исчезает: мы не даём игре её удалить (см. FrozenBodies).
 * Сверху опускается огромная 3D-рука, с силой бьёт вниз, вдавливает игрока в землю,
 * давит его, потом поднимается и уходит в небо. На земле остаются трещины.
 *
 * Рука и предплечье - это две 3D-модели (assets/redcube/models/item/hand.json и arm.json).
 * Если 3D-модели в этой версии игры невозможны, рука рисуется частицами.
 */
final class HandCrushEffect implements DeathAnimation {
	// длительность фаз в тиках (20 тиков = 1 секунда)
	private static final int APPROACH = 22;  // рука спускается с неба
	private static final int SLAM = 7;       // быстрый удар вниз
	private static final int PRESS = 24;     // рука давит
	private static final int LIFT = 18;      // рука уходит вверх
	private static final int REST = 12;      // остаются трещины

	private static final double SCALE = 4.0;      // размер руки: во сколько раз больше обычной модели
	private static final double ARM_LEN = 36.0;   // длина предплечья в блоках
	private static final double START_H = 16.0;   // высота руки в начале (над землёй)
	private static final double HOVER_H = 6.0;    // высота перед ударом
	private static final double REST_H = 0.15;    // высота ладони, когда она давит
	private static final double BODY_H = 1.8;     // рост игрока

	private static final DustParticleOptions RED = new DustParticleOptions(0xE00000, 1.1f);
	private static final DustParticleOptions DARK = new DustParticleOptions(0x600000, 0.9f);
	private static final DustParticleOptions BLACK = new DustParticleOptions(0x150000, 1.0f);

	private final ClientLevel level;
	private final Entity victim;
	private final boolean bodyHeld;     // true = мы держим модель игрока, чтобы она не пропала
	private final double yaw;           // в какую сторону повёрнута рука

	private double bx, by, bz;          // где стоит убитый игрок
	private double groundY;             // верх земли под ним

	private int age = 0;

	// 0 = ещё не создана, 1 = 3D-модели, 2 = частицы
	private int mode = 0;
	private Decal handDecal;
	private Decal armDecal;

	HandCrushEffect(ClientLevel level, double x, double y, double z, Entity victim) {
		this.level = level;
		this.victim = victim;
		this.bx = x;
		this.by = y;
		this.bz = z;
		this.groundY = CubeEffect.findGround(level, x, y + 0.5, z);
		this.yaw = level.getRandom().nextDouble() * Math.PI * 2;

		// Свою собственную модель (если убили нас) не трогаем - камера у нас внутри неё.
		this.bodyHeld = victim != null && victim != Minecraft.getInstance().player;
		if (bodyHeld) {
			FrozenBodies.freeze(victim);
		}
		level.playLocalSound(x, y, z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.2f, 0.4f, false);
	}

	// ======================================================================= main

	@Override
	public boolean tick() {
		boolean done = step();
		if (done) {
			cancel();
		}
		return done;
	}

	@Override
	public void cancel() {
		destroyHand();
		releaseBody();
	}

	private boolean step() {
		age++;

		// ---- фаза 1: рука спускается, на земле растёт тень
		if (age <= APPROACH) {
			if (victim != null && !victim.isRemoved()) {
				bx = victim.getX();
				by = victim.getY();
				bz = victim.getZ();
			}
			double t = age / (double) APPROACH;
			double e = 1 - Math.pow(1 - t, 3);
			shadow(Mth.lerp(e, 0.4, 2.4));
			showHand(Mth.lerp(e, START_H, HOVER_H), Mth.lerp(e, 48, 38), 0);
			if (age == APPROACH) {
				groundY = CubeEffect.findGround(level, bx, by + 0.5, bz);
			}
			return false;
		}

		int a = age - APPROACH;

		// ---- фаза 2: удар вниз, игрока вдавливает в землю
		if (a <= SLAM) {
			double t = a / (double) SLAM;
			double e = t * t * t;
			double h = Mth.lerp(e, HOVER_H, REST_H);
			if (a == 1) {
				level.playLocalSound(bx, groundY, bz, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 1.4f, 0.5f, false);
			}
			shadow(2.4);
			showHand(h, Mth.lerp(e, 38, 14), 0);
			holdBody(h);
			if (a == SLAM) {
				impact();
			}
			return false;
		}

		a -= SLAM;

		// ---- фаза 3: рука давит и чуть проворачивается
		if (a <= PRESS) {
			double h = REST_H + 0.05 * Math.sin(a * 1.4);
			double theta = 14 + 2.5 * Math.sin(a * 0.8);
			double yawShake = 0.07 * Math.sin(a * 0.9);
			showHand(h, theta, yawShake);
			holdBody(h);
			if (a % 3 == 0) {
				cracks(Math.min(1.0, a / 10.0));
			}
			spray();
			return false;
		}

		a -= PRESS;

		// ---- фаза 4: рука уходит вверх
		if (a <= LIFT) {
			double t = a / (double) LIFT;
			double e = t * t;
			if (a == 1) {
				level.playLocalSound(bx, groundY, bz, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.2f, 0.5f, false);
				releaseBody(); // игрок уже под землёй и под ладонью - убираем его модель
			}
			showHand(Mth.lerp(e, REST_H, START_H), Mth.lerp(e, 14, 50), 0);
			if (a % 3 == 0) {
				cracks(1.0);
			}
			return false;
		}

		a -= LIFT;

		// ---- фаза 5: рука ушла, трещины гаснут
		if (a == 1) {
			destroyHand();
		}
		if (a % 3 == 0) {
			cracks(1.0);
		}
		return a > REST;
	}

	// ======================================================================= body

	/** Держит модель игрока на месте и вдавливает её в землю вслед за ладонью. */
	private void holdBody(double palmH) {
		if (!bodyHeld || victim.isRemoved()) {
			return;
		}
		if (victim instanceof LivingEntity living) {
			living.deathTime = 0; // чтобы мёртвый игрок не падал на бок
		}
		double sink = Math.min(0.0, palmH - BODY_H);
		victim.setPos(bx, by + sink, bz);
	}

	private void releaseBody() {
		if (bodyHeld) {
			FrozenBodies.release(victim);
		}
	}

	// ======================================================================= hand

	/** Показывает руку (3D-моделью или частицами). h = высота ладони над землёй, theta = наклон в градусах. */
	private void showHand(double h, double theta, double yawShake) {
		if (mode == 0) {
			mode = placeHand(true, h, theta, yawShake) ? 1 : 2;
		} else if (mode == 1 && !placeHand(false, h, theta, yawShake)) {
			mode = 2;
		}
		if (mode == 2) {
			handParticles(h, yawShake);
		}
	}

	/**
	 * Ставит две 3D-модели: кисть и предплечье.
	 * Точка опоры (pivot) - центр ладони снизу. Кисть смотрит пальцами вперёд, предплечье идёт назад и вверх.
	 */
	private boolean placeHand(boolean create, double h, double theta, double yawShake) {
		double s = SCALE;
		double px = bx, py = groundY + h, pz = bz;

		Quaternionf rot = new Quaternionf()
				.rotationY((float) -(yaw + yawShake))
				.rotateX((float) -Math.toRadians(theta));

		// кисть: центр модели (8,8,8) относительно опоры (8,6,12)
		Vector3f handTr = new Vector3f(0f, (float) (s * 2 / 16), (float) (s * -4 / 16));
		rot.transform(handTr);
		Vector3f handScale = new Vector3f((float) s, (float) s, (float) s);

		// предплечье: длинная коробка, которая начинается у запястья и уходит назад
		double armW = s * 8 / 16;
		double armT = s * 4 / 16;
		Vector3f armTr = new Vector3f(0f, (float) (s * 2 / 16), (float) (s * 4 / 16 + ARM_LEN / 2));
		rot.transform(armTr);
		Vector3f armScale = new Vector3f((float) armW, (float) armT, (float) ARM_LEN);

		handDecal = put(create, handDecal, "hand", px, py, pz, rot, handTr, handScale);
		armDecal = put(create, armDecal, "arm", px, py, pz, rot, armTr, armScale);
		if (handDecal == null || armDecal == null) {
			destroyHand();
			return false;
		}
		return true;
	}

	private Decal put(boolean create, Decal old, String model, double x, double y, double z,
			Quaternionf rot, Vector3f tr, Vector3f scale) {
		if (create) {
			return Decal.create(level, model, x, y, z, rot, tr, scale);
		}
		if (old != null && old.update(x, y, z, rot, tr, scale)) {
			return old;
		}
		return null;
	}

	private void destroyHand() {
		if (handDecal != null) {
			handDecal.destroy();
			handDecal = null;
		}
		if (armDecal != null) {
			armDecal.destroy();
			armDecal = null;
		}
	}

	/** Запасной вариант: ладонь и пальцы из частиц. */
	private void handParticles(double h, double yawShake) {
		if (age > APPROACH + SLAM + PRESS + LIFT) {
			return;
		}
		double a = yaw + yawShake;
		double fx = Math.sin(a), fz = -Math.cos(a);   // куда смотрят пальцы
		double sx = Math.cos(a), sz = Math.sin(a);    // вбок
		double y = groundY + h + 0.2;
		for (double u = -1.2; u <= 1.2; u += 0.5) {
			for (double v = -1.2; v <= 0.6; v += 0.5) {
				level.addParticle(DARK, bx + sx * u + fx * v, y, bz + sz * u + fz * v, 0, 0, 0);
			}
		}
		double[] off = { -0.9, -0.3, 0.3, 0.9 };
		double[] len = { 1.6, 1.9, 1.7, 1.3 };
		for (int i = 0; i < 4; i++) {
			for (double v = 0.6; v <= 0.6 + len[i]; v += 0.4) {
				level.addParticle(RED, bx + sx * off[i] + fx * v, y, bz + sz * off[i] + fz * v, 0, 0, 0);
			}
		}
	}

	// ======================================================================= ground effects

	/** Тёмная тень руки на земле. */
	private void shadow(double r) {
		int n = Math.max(10, (int) (Math.PI * 2 * r / 0.4));
		for (int k = 0; k < n; k++) {
			double ang = k * (Math.PI * 2 / n);
			level.addParticle(BLACK, bx + Math.cos(ang) * r, groundY + 0.04, bz + Math.sin(ang) * r, 0, 0, 0);
		}
		for (int i = 0; i < 4; i++) {
			double ang = level.getRandom().nextDouble() * Math.PI * 2;
			double rr = Math.sqrt(level.getRandom().nextDouble()) * r;
			level.addParticle(BLACK, bx + Math.cos(ang) * rr, groundY + 0.04, bz + Math.sin(ang) * rr, 0, 0, 0);
		}
	}

	/** Момент удара: звук, дым и красное кольцо. */
	private void impact() {
		level.playLocalSound(bx, groundY, bz, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.8f, 0.35f, false);
		level.playLocalSound(bx, groundY, bz, SoundEvents.IRON_DOOR_CLOSE, SoundSource.PLAYERS, 1.5f, 0.4f, false);
		for (int i = 0; i < 28; i++) {
			double ang = level.getRandom().nextDouble() * Math.PI * 2;
			double sp = 0.1 + level.getRandom().nextDouble() * 0.25;
			level.addParticle(ParticleTypes.POOF, bx, groundY + 0.15, bz, Math.cos(ang) * sp, 0.05, Math.sin(ang) * sp);
		}
		for (int k = 0; k < 24; k++) {
			double ang = k * (Math.PI * 2 / 24);
			level.addParticle(RED, bx + Math.cos(ang) * 1.5, groundY + 0.1, bz + Math.sin(ang) * 1.5, 0, 0, 0);
		}
	}

	/** Красные брызги из-под ладони, пока она давит. */
	private void spray() {
		for (int i = 0; i < 3; i++) {
			double ang = level.getRandom().nextDouble() * Math.PI * 2;
			double rr = 0.9 + level.getRandom().nextDouble() * 0.9;
			double yy = groundY + 0.1 + level.getRandom().nextDouble() * 0.4;
			level.addParticle(RED, bx + Math.cos(ang) * rr, yy, bz + Math.sin(ang) * rr, 0, 0, 0);
		}
		if (age % 4 == 0) {
			double ang = level.getRandom().nextDouble() * Math.PI * 2;
			level.addParticle(ParticleTypes.POOF, bx + Math.cos(ang) * 1.2, groundY + 0.2, bz + Math.sin(ang) * 1.2,
					Math.cos(ang) * 0.06, 0.02, Math.sin(ang) * 0.06);
		}
	}

	/** Трещины в земле из чёрных частиц (лучи от центра). */
	private void cracks(double grow) {
		double y = groundY + 0.04;
		double r = 2.6 * grow;
		int spokes = 12;
		for (int k = 0; k < spokes; k++) {
			double a = k * (Math.PI * 2 / spokes) + 0.3;
			double dx = Math.cos(a), dz = Math.sin(a);
			double reach = r * (0.7 + 0.3 * ((k * 7) % 5) / 4.0);
			for (double s = 0.8; s <= reach; s += 0.3) {
				level.addParticle(BLACK, bx + dx * s, y, bz + dz * s, 0, 0, 0);
			}
		}
	}
}
