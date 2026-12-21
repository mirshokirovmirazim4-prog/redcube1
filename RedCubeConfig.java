package com.example.redcube;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.loader.api.FabricLoader;

/** Хранит выбранную анимацию и сохраняет её в файл config/redcube.properties. */
public final class RedCubeConfig {
	private static final Logger LOGGER = LoggerFactory.getLogger("redcube");

	private static AnimationType animation = AnimationType.SEALING_CUBE;

	private RedCubeConfig() {
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("redcube.properties");
	}

	public static AnimationType animation() {
		return animation;
	}

	/** Меняет анимацию и сразу сохраняет выбор в файл. */
	public static void setAnimation(AnimationType type) {
		animation = type;
		save();
	}

	/** Читает файл при запуске игры. Если файла нет - создаёт его. */
	public static void load() {
		Path file = file();
		if (!Files.exists(file)) {
			save();
			return;
		}
		try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			Properties p = new Properties();
			p.load(in);
			String name = p.getProperty("animation", animation.name());
			animation = AnimationType.valueOf(name.trim());
		} catch (IOException | IllegalArgumentException e) {
			LOGGER.warn("[RedCube] could not read config, using default", e);
		}
	}

	private static void save() {
		Properties p = new Properties();
		p.setProperty("animation", animation.name());
		try (Writer out = Files.newBufferedWriter(file(), StandardCharsets.UTF_8)) {
			p.store(out, "Red Cube: animation = SEALING_CUBE or HAND_CRUSH");
		} catch (IOException e) {
			LOGGER.warn("[RedCube] could not save config", e);
		}
	}
}
