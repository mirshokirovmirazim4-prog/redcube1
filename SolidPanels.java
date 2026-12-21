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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Six panels (client-side display entities) that form the cube.
 * First choice: panels with the custom anime-style model/texture (item display).
 * Second choice: plain red concrete blocks. Third choice (null): particles.
 * Reflection is used so a renamed method does not break the build.
 */
final class SolidPanels {
	private static final Logger LOGGER = LoggerFactory.getLogger("redcube");

	/** true = try the custom anime-style texture first. */
	private static final boolean USE_CUSTOM_MODEL = true;

	private static boolean initDone = false;
	private static boolean blockOk = false;
	private static boolean itemOk = false;

	private static Method setBlockState;
	private static Method setItemStack;
	private static Method setTransformation;
	private static Method setBrightness;
	private static Method addEntity;
	private static Constructor<?> transformCtor;
	private static Object fullBright;
	private static ItemStack customStack;
	private static int nextId = -3_000_000;

	private final Display[] panels = new Display[6];
	private final boolean item;

	private boolean hasLast = false;
	private double lx, ly, lz, lh, ld;
	private float lyaw;

	private SolidPanels(boolean item) {
		this.item = item;
	}

	private static Class<?> firstClass(String... names) {
		for (String n : names) {
			try {
				return Class.forName(n);
			} catch (Throwable ignored) {
			}
		}
		return null;
	}

	private static synchronized void init() {
		if (initDone) return;
		initDone = true;
		try {
			for (Method m : Display.BlockDisplay.class.getDeclaredMethods()) {
				if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == BlockState.class
						&& m.getReturnType() == void.class && !Modifier.isStatic(m.getModifiers())) {
					setBlockState = m;
				}
			}
			for (Method m : Display.ItemDisplay.class.getDeclaredMethods()) {
				if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == ItemStack.class
						&& m.getReturnType() == void.class && !Modifier.isStatic(m.getModifiers())) {
					setItemStack = m;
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
			for (Method m : new Method[] {setBlockState, setItemStack, setTransformation, setBrightness}) {
				if (m != null) m.setAccessible(true);
			}
		} catch (Throwable t) {
			LOGGER.warn("[RedCube] init of display entities failed", t);
		}

		// custom model: item with the "item_model" component pointing to redcube:seal_cube
		try {
			Class<?> components = Class.forName("net.minecraft.core.component.DataComponents");
			Object itemModelType = components.getField("ITEM_MODEL").get(null);
			Class<?> idClass = firstClass("net.minecraft.resources.Identifier", "net.minecraft.resources.ResourceLocation");
			Object id = idClass.getMethod("fromNamespaceAndPath", String.class, String.class).invoke(null, "redcube", "seal_cube");
			ItemStack stack = new ItemStack(Items.STICK);
			Method set = null;
			for (Method m : ItemStack.class.getMethods()) {
				if (m.getName().equals("set") && m.getParameterCount() == 2
						&& m.getParameterTypes()[0].getSimpleName().equals("DataComponentType")) {
					set = m;
				}
			}
			if (set != null) {
				set.invoke(stack, itemModelType, id);
				customStack = stack;
			}
		} catch (Throwable t) {
			LOGGER.warn("[RedCube] custom model not available", t);
		}

		boolean common = setTransformation != null && transformCtor != null && addEntity != null;
		blockOk = common && setBlockState != null;
		itemOk = common && setItemStack != null && customStack != null;
		LOGGER.info("[RedCube] cube support: custom={}, blocks={}", itemOk, blockOk);
	}

	/** @return the panels, or null if nothing but particles is possible. */
	static SolidPanels create(ClientLevel level, double x, double y, double z, double half, double dist, float yaw) {
		init();
		if (USE_CUSTOM_MODEL && itemOk) {
			SolidPanels sp = build(true, level, x, y, z, half, dist, yaw);
			if (sp != null) return sp;
		}
		if (blockOk) {
			return build(false, level, x, y, z, half, dist, yaw);
		}
		return null;
	}

	private static SolidPanels build(boolean item, ClientLevel level, double x, double y, double z,
			double half, double dist, float yaw) {
		SolidPanels sp = new SolidPanels(item);
		try {
			BlockState state = Blocks.RED_CONCRETE.defaultBlockState();
			for (int i = 0; i < 6; i++) {
				Display d;
				if (item) {
					d = new Display.ItemDisplay(EntityType.ITEM_DISPLAY, level);
					setItemStack.invoke(d, customStack.copy());
				} else {
					d = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, level);
					setBlockState.invoke(d, state);
				}
				if (setBrightness != null && fullBright != null) {
					setBrightness.invoke(d, fullBright);
				}
				d.setId(nextId--);
				d.setPos(x, y, z);
				sp.panels[i] = d;
			}
			if (!sp.update(x, y, z, half, dist, yaw)) {
				sp.destroy();
				return null;
			}
			for (Display d : sp.panels) {
				addEntity.invoke(level, d);
			}
			return sp;
		} catch (Throwable t) {
			LOGGER.warn("[RedCube] could not create cube (custom={}), trying fallback", item, t);
			sp.destroy();
			return null;
		}
	}

	/**
	 * Places the six panels.
	 *
	 * @param half half-size of the cube
	 * @param dist distance from the cube center to the OUTER side of each panel
	 * @param yaw  rotation of the whole cube around the vertical axis (radians)
	 */
	boolean update(double x, double y, double z, double half, double dist, float yaw) {
		// nothing changed since the last tick -> nothing to do (saves CPU)
		if (hasLast && x == lx && y == ly && z == lz && half == lh && dist == ld && yaw == lyaw) {
			return true;
		}
		try {
			double thick = Math.min(0.25, half * 0.9);
			double len = half * 2;
			Quaternionf rot = new Quaternionf().rotationY(yaw);
			for (int i = 0; i < 6; i++) {
				int axis = i / 2;
				int sign = (i % 2 == 0) ? -1 : 1;

				double[] size = {len, len, len};
				size[axis] = thick;
				double[] c = {0, 0, 0};
				c[axis] = sign * (dist - thick / 2);

				// block displays are anchored at a corner, item displays at their center
				Vector3f t = item
						? new Vector3f((float) c[0], (float) c[1], (float) c[2])
						: new Vector3f((float) (c[0] - size[0] / 2), (float) (c[1] - size[1] / 2), (float) (c[2] - size[2] / 2));
				rot.transform(t);
				Vector3f scale = new Vector3f((float) size[0], (float) size[1], (float) size[2]);

				Display d = panels[i];
				d.setPos(x, y, z);
				Object transformation = transformCtor.newInstance(t, new Quaternionf(rot), scale, new Quaternionf());
				setTransformation.invoke(d, transformation);
			}
			hasLast = true;
			lx = x; ly = y; lz = z; lh = half; ld = dist; lyaw = yaw;
			return true;
		} catch (Throwable t) {
			LOGGER.warn("[RedCube] update of the cube failed, using particles", t);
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
