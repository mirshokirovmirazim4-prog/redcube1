package com.example.redcube;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/**
 * Sealing cube: six panels fly in (spinning) -> close into a cube ->
 * shrink -> fall to the ground -> thud.
 */
final class CubeEffect {
	// phase lengths in ticks
	private static final int APPROACH = 16;
	private static final int HOLD = 10;
	private static final int SHRINK = 14;
	private static final int FALL_MAX = 30;
	private static final int REST = 24;

	private static final double BIG = 1.2;    // half-size of the big cube
	private static final double SMALL = 0.3;  // half-size of the shrunk cube
	private static final double START_OFFSET = 3.0;

	private static final DustParticleOptions RED = new DustParticleOptions(0xE00000, 1.1f);
	private static final DustParticleOptions DARK = new DustParticleOptions(0x600000, 0.9f);

	private final ClientLevel level;
	private final double cx, cz;
	private final double startY;   // center height of the big cube
	private final double groundY;  // top of the ground below the victim

	private SolidPanels panels;    // null = particle fallback

	private int age = 0;
	private double fallVel = 0;
	private double curY;
	private boolean landed = false;
	private int landedAge = 0;

	CubeEffect(ClientLevel level, double x, double y, double z) {
		this.level = level;
		this.cx = x;
		this.cz = z;
		this.startY = y + 1.0;
		this.groundY = findGround(level, x, y, z);
		this.curY = startY;
		this.panels = SolidPanels.create(level, cx, startY, cz, BIG, BIG + START_OFFSET, (float) Math.PI);
		level.playLocalSound(x, y, z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.2f, 0.5f, false);
	}

	private static double findGround(ClientLevel level, double x, double y, double z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(y), Mth.floor(z));
		for (int i = 0; i < 64; i++) {
			if (!level.getBlockState(pos).isAir()) {
				return pos.getY() + 1.0;
			}
			pos.move(0, -1, 0);
		}
		return y;
	}

	/** Removes the panels (also used when the world changes). */
	void cancel() {
		if (panels != null) {
			panels.destroy();
			panels = null;
		}
	}

	/** @return true when the effect is finished. */
	boolean tick() {
		boolean done = step();
		if (done) {
			cancel();
		}
		return done;
	}

	private boolean step() {
		age++;

		if (age <= APPROACH) {
			// panels fly in while spinning, and settle
			double t = age / (double) APPROACH;
			double e = 1 - Math.pow(1 - t, 3); // ease-out
			double dist = BIG + (1 - e) * START_OFFSET;
			float yaw = (float) ((1 - e) * Math.PI);
			show(cx, startY, cz, BIG, dist, yaw, 0.55, RED);
			if (age == APPROACH) {
				level.playLocalSound(cx, startY, cz, SoundEvents.IRON_DOOR_CLOSE, SoundSource.PLAYERS, 1.5f, 0.5f, false);
				level.playLocalSound(cx, startY, cz, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 1.0f, 0.6f, false);
			}
			return false;
		}

		int a = age - APPROACH;
		if (a <= HOLD) {
			// sealed cube
			show(cx, startY, cz, BIG, BIG, 0f, 0.55, (a % 4 < 2) ? RED : DARK);
			return false;
		}

		a -= HOLD;
		if (a <= SHRINK) {
			double t = a / (double) SHRINK;
			double half = Mth.lerp(t * t, BIG, SMALL);
			show(cx, startY, cz, half, half, 0f, 0.4, RED);
			if (a == 1) {
				level.playLocalSound(cx, startY, cz, SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 1.2f, 0.7f, false);
			}
			return false;
		}

		// fall
		if (!landed) {
			fallVel += 0.08;
			curY -= fallVel;
			double restY = groundY + SMALL;
			if (curY <= restY || age > APPROACH + HOLD + SHRINK + FALL_MAX) {
				curY = restY;
				landed = true;
				landedAge = age;
				level.playLocalSound(cx, groundY, cz, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.4f, 0.6f, false);
				for (int i = 0; i < 10; i++) {
					double ang = level.getRandom().nextDouble() * Math.PI * 2;
					double sp = 0.05 + level.getRandom().nextDouble() * 0.12;
					level.addParticle(ParticleTypes.POOF, cx, groundY + 0.1, cz, Math.cos(ang) * sp, 0.03, Math.sin(ang) * sp);
				}
			}
			show(cx, curY, cz, SMALL, SMALL, 0f, 0.35, RED);
			return false;
		}

		// resting on the ground for a moment
		show(cx, curY, cz, SMALL, SMALL, 0f, 0.35, DARK);
		return age - landedAge > REST;
	}

	/** Shows the cube as panels, or as (sparse) particles if panels are not available. */
	private void show(double x, double y, double z, double half, double dist, float yaw, double step, DustParticleOptions opt) {
		if (panels != null) {
			if (panels.update(x, y, z, half, dist, yaw)) {
				return;
			}
			cancel();
		}
		drawCube(x, y, z, half, dist, step, opt);
	}

	private void drawCube(double x, double y, double z, double half, double dist, double step, DustParticleOptions opt) {
		for (int axis = 0; axis < 3; axis++) {
			for (int sign = -1; sign <= 1; sign += 2) {
				drawFace(x, y, z, axis, sign, half, dist, step, opt);
			}
		}
	}

	private void drawFace(double x, double y, double z, int axis, int sign, double half, double dist, double step, DustParticleOptions opt) {
		int n = Math.max(1, (int) Math.round(half * 2 / step));
		for (int i = 0; i <= n; i++) {
			double u = -half + (half * 2) * i / n;
			for (int j = 0; j <= n; j++) {
				double v = -half + (half * 2) * j / n;
				double dx, dy, dz;
				switch (axis) {
					case 0 -> { dx = dist * sign; dy = u; dz = v; }
					case 1 -> { dx = u; dy = dist * sign; dz = v; }
					default -> { dx = u; dy = v; dz = dist * sign; }
				}
				level.addParticle(opt, x + dx, y + dy, z + dz, 0, 0, 0);
			}
		}
	}
}
