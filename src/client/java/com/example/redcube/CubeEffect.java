package com.example.redcube;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/**
 * Death effect: dark-red blades burst out of the victim -> collapse ->
 * six panels fly in and close into a cube -> shrink -> fall -> thud ->
 * cracked "web" appears on the ground under the cube.
 */
final class CubeEffect {
	// phase lengths in ticks
	private static final int BURST = 16;      // blades
	private static final int APPROACH = 16;
	private static final int HOLD = 10;
	private static final int SHRINK = 14;
	private static final int FALL_MAX = 30;
	private static final int REST = 44;       // cube lies on the ground with cracks

	private static final double BIG = 1.2;    // half-size of the big cube
	private static final double SMALL = 0.3;  // half-size of the shrunk cube
	private static final double START_OFFSET = 3.0;

	// blades
	private static final int BLADES = 6;
	private static final double BLADE_LEN = 3.0;

	// ground cracks
	private static final double CRACK_R = 2.4;

	private static final DustParticleOptions RED = new DustParticleOptions(0xE00000, 1.1f);
	private static final DustParticleOptions DARK = new DustParticleOptions(0x600000, 0.9f);
	private static final DustParticleOptions BLACK = new DustParticleOptions(0x150000, 1.0f);

	private final ClientLevel level;
	private final double cx, cz;
	private final double startY;   // center height of the big cube
	private final double groundY;  // top of the ground below the victim

	private SolidPanels panels;    // null = particle fallback
	private boolean cubeStarted = false;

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

		// ---- phase 0: blades burst out and collapse
		if (age <= BURST) {
			blades(age / (double) BURST);
			return false;
		}

		int c = age - BURST; // ticks since the cube phase started

		if (!cubeStarted) {
			cubeStarted = true;
			panels = SolidPanels.create(level, cx, startY, cz, BIG, BIG + START_OFFSET, (float) Math.PI);
		}

		if (c <= APPROACH) {
			// panels fly in while spinning, and settle
			double t = c / (double) APPROACH;
			double e = 1 - Math.pow(1 - t, 3); // ease-out
			double dist = BIG + (1 - e) * START_OFFSET;
			float yaw = (float) ((1 - e) * Math.PI);
			show(cx, startY, cz, BIG, dist, yaw, 0.55, RED);
			if (c == APPROACH) {
				level.playLocalSound(cx, startY, cz, SoundEvents.IRON_DOOR_CLOSE, SoundSource.PLAYERS, 1.5f, 0.5f, false);
				level.playLocalSound(cx, startY, cz, SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.PLAYERS, 1.0f, 0.6f, false);
			}
			return false;
		}

		int a = c - APPROACH;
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

		// ---- fall
		if (!landed) {
			fallVel += 0.08;
			curY -= fallVel;
			double restY = groundY + SMALL;
			if (curY <= restY || c > APPROACH + HOLD + SHRINK + FALL_MAX) {
				curY = restY;
				landed = true;
				landedAge = age;
				level.playLocalSound(cx, groundY, cz, SoundEvents.ANVIL_LAND, SoundSource.PLAYERS, 1.4f, 0.6f, false);
				for (int i = 0; i < 10; i++) {
					double ang = level.getRandom().nextDouble() * Math.PI * 2;
					double sp = 0.05 + level.getRandom().nextDouble() * 0.12;
					level.addParticle(ParticleTypes.POOF, cx, groundY + 0.1, cz, Math.cos(ang) * sp, 0.03, Math.sin(ang) * sp);
				}
				cracks(0.25);
			}
			show(cx, curY, cz, SMALL, SMALL, 0f, 0.35, RED);
			return false;
		}

		// ---- resting on the ground, cracks spread out
		int since = age - landedAge;
		if (since % 4 == 0) {
			cracks(Math.min(1.0, 0.25 + since / 8.0));
		}
		show(cx, curY, cz, SMALL, SMALL, 0f, 0.35, DARK);
		return since > REST;
	}

	/** Dark-red blades radiating from the victim, growing and then collapsing back. */
	private void blades(double t) {
		double grow = (t < 0.6)
				? 1 - Math.pow(1 - t / 0.6, 3)
				: 1 - (t - 0.6) / 0.4 * 0.9;
		double len = BLADE_LEN * grow;
		double spin = age * 0.15;

		for (int i = 0; i < BLADES; i++) {
			double ang = spin + i * (Math.PI * 2 / BLADES);
			double dirX = Math.cos(ang), dirZ = Math.sin(ang);
			double perpX = -dirZ, perpZ = dirX;
			double tilt = (i % 2 == 0) ? 0.30 : -0.12;
			DustParticleOptions opt = (i % 2 == 0) ? RED : DARK;

			for (double s = 0.2; s <= len; s += 0.25) {
				double w = 0.16 * (1 - s / BLADE_LEN); // thinner toward the tip
				double px = cx + dirX * s;
				double pz = cz + dirZ * s;
				double py = startY + tilt * s;
				level.addParticle(opt, px, py, pz, 0, 0, 0);
				if (w > 0.05) {
					level.addParticle(opt, px + perpX * w, py, pz + perpZ * w, 0, 0, 0);
					level.addParticle(opt, px - perpX * w, py, pz - perpZ * w, 0, 0, 0);
				}
			}
		}

		// blood specks around
		for (int i = 0; i < 4; i++) {
			double rx = (level.getRandom().nextDouble() - 0.5) * len * 1.2;
			double ry = (level.getRandom().nextDouble() - 0.5) * 1.4;
			double rz = (level.getRandom().nextDouble() - 0.5) * len * 1.2;
			level.addParticle(RED, cx + rx, startY + ry, cz + rz, 0, 0, 0);
		}
	}

	/** Cracked "web" on the ground under the cube (spokes + two rings). */
	private void cracks(double grow) {
		double y = groundY + 0.04;
		double r = CRACK_R * grow;
		int spokes = 12;

		for (int k = 0; k < spokes; k++) {
			double a = k * (Math.PI * 2 / spokes) + 0.2;
			double dx = Math.cos(a), dz = Math.sin(a);
			double reach = r * (0.75 + 0.25 * ((k * 7) % 5) / 4.0); // uneven lengths
			for (double s = 0.35; s <= reach; s += 0.3) {
				level.addParticle(BLACK, cx + dx * s, y, cz + dz * s, 0, 0, 0);
			}
		}

		double[] rings = { r * 0.45, r * 0.75 };
		for (double rr : rings) {
			if (rr < 0.5) continue;
			int n = Math.max(8, (int) (Math.PI * 2 * rr / 0.32));
			for (int k = 0; k < n; k++) {
				double a = k * (Math.PI * 2 / n);
				level.addParticle(BLACK, cx + Math.cos(a) * rr, y, cz + Math.sin(a) * rr, 0, 0, 0);
			}
		}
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
