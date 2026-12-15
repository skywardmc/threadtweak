package com.github.getchoo.smoothboot.test;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Writes a config with values that differ from Java's thread defaults before the game starts,
 * so the test can tell whether ThreadTweak applied them.
 */
public class ThreadTweakPreLaunch implements PreLaunchEntrypoint {
	public static final int MAIN_COUNT = 2;
	public static final int GAME_PRIORITY = 7;
	public static final int MAIN_PRIORITY = 3;
	public static final int IO_PRIORITY = 2;
	public static final int SERVER_PRIORITY = 6;

	@Override
	public void onPreLaunch() {
		Path path = FabricLoader.getInstance().getConfigDir().resolve("threadtweak.json");
		String json = """
				{
				  "threadCount": {"bootstrap": 1, "main": %d},
				  "threadPriority": {"game": %d, "bootstrap": 1, "main": %d, "io": %d, "integratedServer": %d}
				}
				""".formatted(MAIN_COUNT, GAME_PRIORITY, MAIN_PRIORITY, IO_PRIORITY, SERVER_PRIORITY);
		try {
			Files.createDirectories(path.getParent());
			Files.writeString(path, json);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
