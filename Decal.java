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

/**
 * One 3D model (client-side item display) that uses a model of this mod
 * (assets/redcube/items/NAME.json). Used for the blades, cracks and spikes.
 */
final class Decal {
	private static final Logger LOGGER = LoggerFactory.getLogger("redcube");

	private static boolean initDone = false;
	private static boolean ok = false;

	private static Method setTransformation;
	private static Method setBrightness;
	private static Method addEntity;
	private static Method setItemStack;
	private static Method stackSet;
	private static Constructor<?> transformCtor;
	private static Constructor<?> itemDisplayCtor;
	private static Object itemDisplayType;
	private static Object fullBright;
	private static Object itemModelType;
	private static Object stickItem;
	private static Class<?> stackClass;
	private static Class<?> idClass;
	private static int nextId = -4_000_000;

	private final Entity entity;

	private Decal(Entity entity) {
		this.entity = entity;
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

			Class<?> itemDisplayClass = Class.forName("net.minecraft.world.entity.Display$ItemDisplay");
			stackClass = Class.forName("net.minecraft.world.item.ItemStack");
			for (Method m : itemDisplayClass.getDeclaredMethods()) {
				if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == stackClass
						&& m.getReturnType() == void.class && !Modifier.isStatic(m.getModifiers())) {
					setItemStack = m;
					m.setAccessible(true);
				}
			}
			itemDisplayCtor = twoArgConstructor(itemDisplayClass);
			itemDisplayType = lookup("ENTITY_TYPE", "item_display");
			stickItem = lookup("ITEM", "stick");
			itemModelType = Class.forName("net.minecraft.core.component.DataComponents")
					.getField("ITEM_MODEL").get(null);
			idClass = firstClass("net.minecraft.resources.Identifier", "net.minecraft.resources.ResourceLocation");
			for (Method m : stackClass.getMethods()) {
				if (m.getName().equals("set") && m.getParameterCount() == 2
						&& m.getParameterTypes()[0].getSimpleName().equals("DataComponentType")) {
					stackSet = m;
				}
			}
			ok = setTransformation != null && transformCtor != null && addEntity != null
					&& setItemStack != null && itemDisplayCtor != null && itemDisplayType != null
					&& stickItem != null && itemModelType != null && idClass != null && stackSet != null;
		} catch (Throwable t) {
			LOGGER.warn("[RedCube] decal init failed", t);
			ok = false;
		}
		LOGGER.info("[RedCube] textured decals supported: {}", ok);
	}

	private static Object makeStack(String model) throws Exception {
		Object stack = null;
		for (Constructor<?> c : stackClass.getConstructors()) {
			if (c.getParameterCount() == 1 && c.getParameterTypes()[0].isInstance(stickItem)) {
				stack = c.newInstance(stickItem);
				break;
			}
		}
		if (stack == null) return null;
		Object id;
		try {
			id = idClass.getMethod("fromNamespaceAndPath", String.class, String.class).invoke(null, "redcube", model);
		} catch (Throwable t) {
			id = idClass.getMethod("parse", String.class).invoke(null, "redcube:" + model);
		}
		stackSet.invoke(stack, itemModelType, id);
		return stack;
	}

	// ---------------------------------------------------------------- API

	/** @return the decal, or null if models are not possible (use particles then). */
	static Decal create(ClientLevel level, String model, double x, double y, double z,
			Quaternionf rot, Vector3f translation, Vector3f scale) {
		init();
		if (!ok) return null;
		try {
			Object stack = makeStack(model);
			if (stack == null) return null;
			Entity d = (Entity) itemDisplayCtor.newInstance(itemDisplayType, level);
			setItemStack.invoke(d, stack);
			if (setBrightness != null && fullBright != null) {
				setBrightness.invoke(d, fullBright);
			}
			d.setId(nextId--);
			Decal decal = new Decal(d);
			if (!decal.update(x, y, z, rot, translation, scale)) {
				return null;
			}
			addEntity.invoke(level, d);
			return decal;
		} catch (Throwable t) {
			LOGGER.warn("[RedCube] could not create decal '{}'", model, t);
			return null;
		}
	}

	/** Moves / reshapes the model. @return false if it failed. */
	boolean update(double x, double y, double z, Quaternionf rot, Vector3f translation, Vector3f scale) {
		try {
			entity.setPos(x, y, z);
			Object tr = transformCtor.newInstance(new Vector3f(translation), new Quaternionf(rot),
					new Vector3f(scale), new Quaternionf());
			setTransformation.invoke(entity, tr);
			return true;
		} catch (Throwable t) {
			LOGGER.warn("[RedCube] decal update failed", t);
			return false;
		}
	}

	void destroy() {
		try {
			entity.discard();
		} catch (Throwable ignored) {
		}
	}
}
