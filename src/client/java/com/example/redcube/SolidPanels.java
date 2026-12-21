package com.example.redcube;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Six solid block panels (client-side block display entities) that form the cube.
 * Uses reflection so that it keeps working even if some method names differ;
 * if anything is missing, create() returns null and the particle effect is used instead.
 */
final class SolidPanels {
	private static final Logger LOGGER = LoggerFactory.getLogger("redcube");

	private static boolean initDone = false;
	private static boolean available = false;
	private static Method setBlockState;
	private static Method setTransformation;
	private static Method setBrightness;
	private static Method addEntity;
	private static Constructor<?> transformCtor;
	private static Object fullBright;
	private static int nextId = -3_000_000;

	private final Display.BlockDisplay[] panels = new Display.BlockDisplay[6];

	private SolidPanels() {
	}

	private static synchronized boolean init() {
		if (initDone) return available;
		initDone = true;
		try {
			for (Method m : Display.BlockDisplay.class.getDeclaredMethods()) {
				if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == BlockState.class
						&& m.getReturnType() == void.class && !Modifier.isStatic(m.getModifiers())) {
					setBlockState = m;
				}
			}
			for (Method m : Display.class.getDeclaredMethods()) {
				if (m.getParameterCount() != 1 || m.getReturnType() != void.class
						|| Modifier.isStatic(m.getModifiers())) {
					continue;
				}
				String n = m.getParameterTypes()[0].getSimpleName();
				if (n.equals("Transformation")) setTransformation = m;
				if (n.equals("Brightness")) setBrightness = m;
			}
			for (Method m : ClientLevel.class.getMethods()) {
				if (m.getName().equals("addEntity") && m.getParameterCount() == 1
						&& m.getParameterTypes()[0] == Entity.class) {
					addEntity = m;
				}
			}
			if (addEntity == null) {
				for (Method m : ClientLevel.class.getMethods()) {
					if (m.getName().equals("addFreshEntity") && m.getParameterCount() == 1
							&& m.getParameterTypes()[0] == Entity.class) {
						addEntity = m;
					}
				}
			}
			if (setTransformation != null) {
				for (Constructor<?> c : setTransformation.getParameterTypes()[0].getConstructors()) {
					if (c.getParameterCount() == 4) transformCtor = c;
				}
			}
			if (setBrightness != null) {
				fullBright = setBrightness.getParameterTypes()[0].getField("FULL_BRIGHT").get(null);
			}
			if (setBlockState != null) setBlockState.setAccessible(true);
			if (setTransformation != null) setTransformation.setAccessible(true);
			if (setBrightness != null) setBrightness.setAccessible(true);
			available = setBlockState != null && setTransformation != null
					&& transformCtor != null && addEntity != null;
			LOGGER.info("[RedCube] solid cube support: {} (blockState={}, transform={}, ctor={}, add={}, bright={})",
					available, setBlockState != null, setTransformation != null,
					transformCtor != null, addEntity != null, setBrightness != null);
		} catch (Throwable t) {
			LOGGER.warn("[RedCube] solid cube init failed, using particles", t);
			available = false;
		}
		return available;
	}

	/** @return the panels, or null if solid rendering is not possible. */
	static SolidPanels create(ClientLevel level, double x, double y, double z, double half, double dist) {
		if (!init()) return null;
		SolidPanels sp = new SolidPanels();
		try {
			BlockState state = Blocks.RED_CONCRETE.defaultBlockState();
			for (int i = 0; i < 6; i++) {
				Display.BlockDisplay d = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, level);
				setBlockState.invoke(d, state);
				if (setBrightness != null && fullBright != null) {
					setBrightness.invoke(d, fullBright);
				}
				d.setId(nextId--);
				d.setPos(x, y, z);
				sp.panels[i] = d;
			}
			if (!sp.update(x, y, z, half, dist)) {
				return null;
			}
			for (Display.BlockDisplay d : sp.panels) {
				addEntity.invoke(level, d);
			}
			return sp;
		} catch (Throwable t) {
			LOGGER.warn("[RedCube] could not create solid cube, using particles", t);
			sp.destroy();
			return null;
		}
	}

	/**
	 * Places the six panels.
	 *
	 * @param half half-size of the cube
	 * @param dist distance from the cube center to the OUTER side of each panel
	 */
	boolean update(double x, double y, double z, double half, double dist) {
		try {
			double thick = Math.min(0.25, half * 0.9);
			double len = half * 2;
			for (int i = 0; i < 6; i++) {
				int axis = i / 2;
				int sign = (i % 2 == 0) ? -1 : 1;

				double[] size = {len, len, len};
				size[axis] = thick;
				double[] center = {0, 0, 0};
				center[axis] = sign * (dist - thick / 2);

				Vector3f translation = new Vector3f(
						(float) (center[0] - size[0] / 2),
						(float) (center[1] - size[1] / 2),
						(float) (center[2] - size[2] / 2));
				Vector3f scale = new Vector3f((float) size[0], (float) size[1], (float) size[2]);

				Display.BlockDisplay d = panels[i];
				d.setPos(x, y, z);
				Object transformation = transformCtor.newInstance(translation, new Quaternionf(), scale, new Quaternionf());
				setTransformation.invoke(d, transformation);
			}
			return true;
		} catch (Throwable t) {
			LOGGER.warn("[RedCube] update of solid cube failed, using particles", t);
			return false;
		}
	}

	void destroy() {
		for (int i = 0; i < panels.length; i++) {
			if (panels[i] != null) {
				try {
					panels[i].discard();
				} catch (Throwable ignored) {
				}
				panels[i] = null;
			}
		}
	}
}
