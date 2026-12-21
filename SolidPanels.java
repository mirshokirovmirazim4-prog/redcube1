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
import net.minecraft.world.level.block.state.BlockState;

/**
 * Six panels (client-side display entities) that form the cube.
 * First choice: panels with the custom anime-style model/texture (item display).
 * Second choice: plain red concrete blocks. Third choice (null): particles.
 * Everything that may be renamed between Minecraft versions is looked up at
 * runtime, so a renamed constant can no longer break the build.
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
	private static Method stackCopy;
	private static Constructor<?> transformCtor;
	private static Constructor<?> blockDisplayCtor;
	private static Constructor<?> itemDisplayCtor;
	private static Object blockDisplayType;
	private static Object itemDisplayType;
	private static Object redConcreteState;
	private static Object customStack;
	private static Object fullBright;
	private static int nextId = -3_000_000;

	private final Entity[] panels = new Entity[6];
	private final boolean item;

	private boolean hasLast = false;
	private double lx, ly, lz, lh, ld;
	private float lyaw;

	private SolidPanels(boolean item) {
		this.item = item;
	}

	// ---------------------------------------------------------------- lookup helpers

	private static Class<?> firstClass(String... names) {
		for (String n : names) {
			try {
				return Class.forName(n);
			} catch (Throwable ignored) {
			}
		}
		return null;
	}

	/** Finds an entry of a vanilla registry by its id, e.g. ("BLOCK", "red_concrete"). */
	private static Object lookup(String registryField, String path) throws Exception {
		Class<?> registries = Class.forName("net.minecraft.core.registries.BuiltInRegistries");
		Object registry = registries.getField(registryField).get(null);
		Method getKey = Class.forName("net.minecraft.core.Registry").getMethod("getKey", Object.class);
		String want = "minecraft:" + path;
		for (Object o : (Iterable<?>) registry) {
			if (want.equals(String.valueOf(getKey.invoke(registry, o)))) {
				return o;
			}
		}
		return null;
	}

	private static Constructor<?> twoArgConstructor(Class<?> c) {
		for (Constructor<?> k : c.getDeclaredConstructors()) {
			if (k.getParameterCount() == 2) {
				k.setAccessible(true);
				return k;
			}
		}
		return null;
	}

	// ---------------------------------------------------------------- init

	private static synchronized void init() {
		if (initDone) return;
		initDone = true;

		// common: transformation, brightness, adding entities to the client world
		try {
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
				setTransformation.setAccessible(true);
				for (Constructor<?> c : setTransformation.getParameterTypes()[0].getConstructors()) {
					if (c.getParameterCount() == 4) transformCtor = c;
				}
			}
			if (setBrightness != null) {
				setBrightness.setAccessible(true);
				fullBright = setBrightness.getParameterTypes()[0].getField("FULL_BRIGHT").get(null);
			}
		} catch (Throwable t) {
			LOGGER.warn("[RedCube] common init failed", t);
		}
		boolean common = setTransformation != null && transformCtor != null && addEntity != null;

		// plain block panels (fallback)
		try {
			for (Method m : Display.BlockDisplay.class.getDeclaredMethods()) {
				if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == BlockState.class
						&& m.getReturnType() == void.class && !Modifier.isStatic(m.getModifiers())) {
					setBlockState = m;
					m.setAccessible(true);
				}
			}
			blockDisplayCtor = twoArgConstructor(Display.BlockDisplay.class);
			blockDisplayType = lookup("ENTITY_TYPE", "block_display");
			Object block = lookup("BLOCK", "red_concrete");
			if (block != null) {
				redConcreteState = Class.forName("net.minecraft.world.level.block.Block")
						.getMethod("defaultBlockState").invoke(block);
			}
		} catch (Throwable t) {
			LOGGER.warn("[RedCube] block panels not available", t);
		}
		blockOk = common && setBlockState != null && blockDisplayCtor != null
				&& blockDisplayType != null && redConcreteState != null;

		// custom anime-style panels
		try {
			Class<?> itemDisplayClass = Class.forName("net.minecraft.world.entity.Display$ItemDisplay");
			Class<?> stackClass = Class.forName("net.minecraft.world.item.ItemStack");
			for (Method m : itemDisplayClass.getDeclaredMethods()) {
				if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == stackClass
						&& m.getReturnType() == void.class && !Modifier.isStatic(m.getModifiers())) {
					setItemStack = m;
					m.setAccessible(true);
				}
			}
			itemDisplayCtor = twoArgConstructor(itemDisplayClass);
			itemDisplayType = lookup("ENTITY_TYPE", "item_display");
			stackCopy = stackClass.getMethod("copy");

			Object stick = lookup("ITEM", "stick");
			Object stack = null;
			for (Constructor<?> c : stackClass.getConstructors()) {
				if (c.getParameterCount() == 1 && c.getParameterTypes()[0].isInstance(stick)) {
					stack = c.newInstance(stick);
					break;
				}
			}

			Object itemModelType = Class.forName("net.minecraft.core.component.DataComponents")
					.getField("ITEM_MODEL").get(null);
			Class<?> idClass = firstClass("net.minecraft.resources.Identifier", "net.minecraft.resources.ResourceLocation");
			Object id;
			try {
				id = idClass.getMethod("fromNamespaceAndPath", String.class, String.class).invoke(null, "redcube", "seal_cube");
			} catch (Throwable t) {
				id = idClass.getMethod("parse", String.class).invoke(null, "redcube:seal_cube");
			}
			Method set = null;
			for (Method m : stackClass.getMethods()) {
				if (m.getName().equals("set") && m.getParameterCount() == 2
						&& m.getParameterTypes()[0].getSimpleName().equals("DataComponentType")) {
					set = m;
				}
			}
			if (stack != null && set != null) {
				set.invoke(stack, itemModelType, id);
				customStack = stack;
			}
		} catch (Throwable t) {
			LOGGER.warn("[RedCube] custom model not available", t);
		}
		itemOk = common && setItemStack != null && itemDisplayCtor != null && itemDisplayType != null
				&& customStack != null && stackCopy != null;

		LOGGER.info("[RedCube] cube support: custom={}, blocks={}", itemOk, blockOk);
	}

	// ---------------------------------------------------------------- creating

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
			for (int i = 0; i < 6; i++) {
				Entity d;
				if (item) {
					d = (Entity) itemDisplayCtor.newInstance(itemDisplayType, level);
					setItemStack.invoke(d, stackCopy.invoke(customStack));
				} else {
					d = (Entity) blockDisplayCtor.newInstance(blockDisplayType, level);
					setBlockState.invoke(d, redConcreteState);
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
			for (Entity d : sp.panels) {
				addEntity.invoke(level, d);
			}
			return sp;
		} catch (Throwable t) {
			LOGGER.warn("[RedCube] could not create cube (custom={}), trying fallback", item, t);
			sp.destroy();
			return null;
		}
	}

	// ---------------------------------------------------------------- updating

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

				Entity d = panels[i];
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
