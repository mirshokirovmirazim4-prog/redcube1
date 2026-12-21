package com.example.redcube;

import org.joml.Quaternionf;
import org.joml.Vector3f;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/**
 * Death effect: 3D blades burst out of the victim -> collapse ->
 * six panels fly in and close into a cube -> shrink -> fall -> thud ->
 * 3D cracks and spikes grow out of the ground around the cube.
 * If 3D models are not possible, particles are used instead.
 */
final class CubeEffect implements DeathAnimation {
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
	private static final double BLADE_LEN = 3.0;    // length of a blade (blocks)
	private static final double BLADE_WIDTH = 1.3;  // height of a blade (1.0 = one block)
	private static final double BLADE_THICK = 0.8;  // thickness of a blade

	// ground cracks (ridges) and spikes
	private static final double CRACK_R = 2.4;      // radius of the cracks (blocks)
	private static final int ARMS = 10;             // number of crack ridges
	private static final double ARM_HEIGHT = 1.6;   // height of the ridges (1.0 = small)
	private static final int SHARDS = 8;            // number of spikes

	private static final DustParticleOptions RED = new DustParticleOptions(0xE00000, 1.1f);
	private static final DustParticleOptions DARK = new DustParticleOptions(0x600000, 0.9f);
	private static final DustParticleOptions BLACK = new DustParticleOptions(0x150000, 1.0f);

	private final ClientLevel level;
	private final double cx, cz;
	private final double startY;   // center height of the big cube
	private final double groundY;  // top of the ground below the victim
	private final double[] armAng = new double[ARMS];
	private final double[] armLen = new double[ARMS];
	private final double[] shardAng = new double[SHARDS];
	private final double[] shardRad = new double[SHARDS];
	private final double[] shardH = new double[SHARDS];
	private final double[] shardW = new double[SHARDS];
	private final double[] shardLean = new double[SHARDS];

	private SolidPanels panels;    // null = particle fallback
	private boolean cubeStarted = false;

	// 0 = not created yet, 1 = textured panels, 2 = particles
	private int bladeMode = 0;
	private final Decal[] bladeDecals = new Decal[BLADES];
	private int crackMode = 0;
	private final Decal[] armDecals = new Decal[ARMS];
	private final Decal[] shardDecals = new Decal[SHARDS];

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
		double base = level.getRandom().nextDouble() * Math.PI * 2;
		for (int i = 0; i < ARMS; i++) {
			armAng[i] = base + i * (Math.PI * 2 / ARMS) + (level.getRandom().nextDouble() - 0.5) * 0.3;
			armLen[i] = CRACK_R * (0.55 + 0.45 * level.getRandom().nextDouble());
		}
		for (int j = 0; j < SHARDS; j++) {
			shardAng[j] = base + j * (Math.PI * 2 / SHARDS) + (level.getRandom().nextDouble() - 0.5) * 0.5;
			shardRad[j] = 0.7 + level.getRandom().nextDouble() * 1.0;
			shardH[j] = 0.8 + level.getRandom().nextDouble() * 1.3;
			shardW[j] = 0.9 + level.getRandom().nextDouble() * 0.5;
			shardLean[j] = 0.10 + level.getRandom().nextDouble() * 0.25;
		}
		this.curY = startY;
		level.playLocalSound(x, y, z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 1.2f, 0.5f, false);
	}

	static double findGround(ClientLevel level, double x, double y, double z) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(y), Mth.floor(z));
		for (int i = 0; i < 64; i++) {
			if (!level.getBlockState(pos).isAir()) {
				return pos.getY() + 1.0;
			}
			pos.move(0, -1, 0);
		}
		return y;
	}

	/** Removes everything this effect created (also used when the world changes). */
	@Override
	public void cancel() {
		if (panels != null) {
			panels.destroy();
			panels = null;
		}
		destroyBlades();
		destroyCracks();
	}

	/** @return true when the effect is finished. */
	@Override
	public boolean tick() {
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
			if (age < BURST) {
				blades(age / (double) BURST);
			} else {
				destroyBlades();
			}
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
		double grow = Math.min(1.0, 0.25 + since / 8.0);
		if (crackMode == 1 || since % 4 == 0) {
			cracks(grow);
		}
		show(cx, curY, cz, SMALL, SMALL, 0f, 0.35, DARK);
		return since > REST;
	}

	// ======================================================================= blades

	private void blades(double t) {
		double grow = (t < 0.6)
				? 1 - Math.pow(1 - t / 0.6, 3)
				: 1 - (t - 0.6) / 0.4 * 0.9;
		double len = Math.max(0.1, BLADE_LEN * grow);
		double spin = age * 0.15;

		if (bladeMode == 0) {
			bladeMode = bladesTextured(len, spin, true) ? 1 : 2;
		} else if (bladeMode == 1 && !bladesTextured(len, spin, false)) {
			bladeMode = 2;
		}
		if (bladeMode == 2) {
			bladesParticles(len, spin);
		}

		// blood specks around
		for (int i = 0; i < 4; i++) {
			double rx = (level.getRandom().nextDouble() - 0.5) * len * 1.2;
			double ry = (level.getRandom().nextDouble() - 0.5) * 1.4;
			double rz = (level.getRandom().nextDouble() - 0.5) * len * 1.2;
			level.addParticle(RED, cx + rx, startY + ry, cz + rz, 0, 0, 0);
		}
	}

	/** Blades as 3D models. @return false if that is not possible. */
	private boolean bladesTextured(double len, double spin, boolean create) {
		for (int i = 0; i < BLADES; i++) {
			double ang = spin + i * (Math.PI * 2 / BLADES);
			double tilt = (i % 2 == 0) ? 0.30 : -0.12;
			double roll = (i % 2 == 0) ? 0.0 : 0.9;

			Quaternionf rot = new Quaternionf().rotationY((float) -ang).rotateZ((float) tilt).rotateX((float) roll);
			Vector3f tr = new Vector3f((float) (len / 2), 0f, 0f);
			rot.transform(tr); // the blade starts at the victim and grows outward
			Vector3f scale = new Vector3f((float) len, (float) BLADE_WIDTH, (float) BLADE_THICK);

			bladeDecals[i] = place(create, bladeDecals[i], "blade", cx, startY, cz, rot, tr, scale);
			if (bladeDecals[i] == null) {
				destroyBlades();
				return false;
			}
		}
		return true;
	}

	/** Creates the decal (first time) or updates it. @return null if it failed. */
	private Decal place(boolean create, Decal old, String model, double x, double y, double z,
			Quaternionf rot, Vector3f tr, Vector3f scale) {
		if (create) {
			return Decal.create(level, model, x, y, z, rot, tr, scale);
		}
		if (old != null && old.update(x, y, z, rot, tr, scale)) {
			return old;
		}
		return null;
	}

	private void destroyBlades() {
		for (int i = 0; i < bladeDecals.length; i++) {
			if (bladeDecals[i] != null) {
				bladeDecals[i].destroy();
				bladeDecals[i] = null;
			}
		}
	}

	/** Fallback: blades made of particles. */
	private void bladesParticles(double len, double spin) {
		for (int i = 0; i < BLADES; i++) {
			double ang = spin + i * (Math.PI * 2 / BLADES);
			double dirX = Math.cos(ang), dirZ = Math.sin(ang);
			double perpX = -dirZ, perpZ = dirX;
			double tilt = (i % 2 == 0) ? 0.30 : -0.12;
			DustParticleOptions opt = (i % 2 == 0) ? RED : DARK;

			for (double s = 0.2; s <= len; s += 0.25) {
				double w = 0.16 * (1 - s / BLADE_LEN);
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
	}

	// ======================================================================= cracks

	private void cracks(double grow) {
		if (crackMode == 2) {
			cracksParticles(grow);
			return;
		}
		boolean create = (crackMode == 0);
		boolean ok = cracks3d(grow, create);
		if (create) {
			crackMode = ok ? 1 : 2;
		} else if (!ok) {
			crackMode = 2;
		}
		if (crackMode == 2) {
			cracksParticles(grow);
		}
	}

	/** Crack ridges and spikes as 3D models. @return false if that is not possible. */
	private boolean cracks3d(double grow, boolean create) {
		double g = Math.min(1.0, grow);
		double ease = 1 - Math.pow(1 - g, 2);
		double y = groundY + 0.02;

		// jagged ridges along the ground
		for (int i = 0; i < ARMS; i++) {
			double len = Math.max(0.05, armLen[i] * g);
			Quaternionf rot = new Quaternionf().rotationY((float) -armAng[i]);
			Vector3f tr = new Vector3f((float) (len / 2), (float) (0.5 * ARM_HEIGHT), 0f);
			rot.transform(tr);
			Vector3f scale = new Vector3f((float) len, (float) ARM_HEIGHT, 1.3f);

			armDecals[i] = place(create, armDecals[i], "crack", cx, y, cz, rot, tr, scale);
			if (armDecals[i] == null) {
				destroyCracks();
				return false;
			}
		}

		// spikes breaking out of the ground
		for (int j = 0; j < SHARDS; j++) {
			double h = Math.max(0.05, shardH[j] * ease);
			double px = cx + Math.cos(shardAng[j]) * shardRad[j];
			double pz = cz + Math.sin(shardAng[j]) * shardRad[j];
			Quaternionf rot = new Quaternionf().rotationY((float) -shardAng[j]).rotateZ((float) -shardLean[j]);
			Vector3f tr = new Vector3f(0f, (float) (0.5 * h), 0f);
			rot.transform(tr); // keeps the foot of the spike on the ground
			Vector3f scale = new Vector3f((float) shardW[j], (float) h, (float) shardW[j]);

			shardDecals[j] = place(create, shardDecals[j], "shard", px, y, pz, rot, tr, scale);
			if (shardDecals[j] == null) {
				destroyCracks();
				return false;
			}
		}
		return true;
	}

	private void destroyCracks() {
		for (int i = 0; i < armDecals.length; i++) {
			if (armDecals[i] != null) {
				armDecals[i].destroy();
				armDecals[i] = null;
			}
		}
		for (int j = 0; j < shardDecals.length; j++) {
			if (shardDecals[j] != null) {
				shardDecals[j].destroy();
				shardDecals[j] = null;
			}
		}
	}

	/** Fallback: cracked web made of particles (spokes + two rings). */
	private void cracksParticles(double grow) {
		double y = groundY + 0.04;
		double r = CRACK_R * grow;
		int spokes = 12;

		for (int k = 0; k < spokes; k++) {
			double a = k * (Math.PI * 2 / spokes) + 0.2;
			double dx = Math.cos(a), dz = Math.sin(a);
			double reach = r * (0.75 + 0.25 * ((k * 7) % 5) / 4.0);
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

	// ======================================================================= cube

	/** Shows the cube as panels, or as (sparse) particles if panels are not available. */
	private void show(double x, double y, double z, double half, double dist, float yaw, double step, DustParticleOptions opt) {
		if (panels != null) {
			if (panels.update(x, y, z, half, dist, yaw)) {
				return;
			}
			cancelPanels();
		}
		drawCube(x, y, z, half, dist, step, opt);
	}

	private void cancelPanels() {
		if (panels != null) {
			panels.destroy();
			panels = null;
		}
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
