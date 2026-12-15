package com.github.getchoo.smoothboot.test;

import com.github.getchoo.smoothboot.SmoothBoot;
import com.github.getchoo.smoothboot.config.ConfigHandler;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.MixinEnvironment;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.TimeUnit;

import static com.github.getchoo.smoothboot.test.ThreadTweakPreLaunch.*;

/**
 * Starts the game with the config written by {@link ThreadTweakPreLaunch} and checks that the
 * game thread, the background and IO executors and the integrated server thread use its values.
 */
public class ThreadTweakTest implements FabricClientGameTest {
	private static void check(boolean value, String message) {
		System.out.println("[ThreadTweakTest] " + (value ? "ok: " : "FAIL: ") + message);
		if (!value) throw new AssertionError(message);
	}

	@Override
	public void runTest(ClientGameTestContext context) {
		try {
			MixinEnvironment.getCurrentEnvironment().audit();
			check(true, "every mixin applies");

			Path path = FabricLoader.getInstance().getConfigDir().resolve("threadtweak.json");
			check(Files.exists(path), "config file exists");
			check(SmoothBoot.config.threadCount.main == MAIN_COUNT
					&& SmoothBoot.config.threadPriority.io == IO_PRIORITY, "config values read at startup");

			// Minecraft.run() raises the game thread to 10 on machines with more than 4 cores, after
			// ThreadTweak set it in Main.main. Older versions did the same, so only fewer cores keep the config value.
			int gamePriority = context.computeOnClient(mc -> Thread.currentThread().getPriority());
			int expectedGame = Runtime.getRuntime().availableProcessors() > 4 ? Thread.MAX_PRIORITY : GAME_PRIORITY;
			check(gamePriority == expectedGame, "game thread priority is " + gamePriority + ", expected " + expectedGame);

			var pool = (ForkJoinPool) Util.backgroundExecutor().service();
			check(pool.getParallelism() == MAIN_COUNT, "main pool parallelism is " + pool.getParallelism() + ", config says " + MAIN_COUNT);
			int mainPriority = pool.submit(() -> Thread.currentThread().getPriority()).get(10, TimeUnit.SECONDS);
			check(mainPriority == MAIN_PRIORITY, "main worker priority is " + mainPriority + ", config says " + MAIN_PRIORITY);

			boolean[] io = Util.ioPool().service().submit(() -> new boolean[] {
					Thread.currentThread().getPriority() == IO_PRIORITY,
					Thread.currentThread().isDaemon()
			}).get(10, TimeUnit.SECONDS);
			check(io[0], "IO worker priority matches config");
			check(io[1], "IO workers are daemon threads");

			String original = Files.readString(path);
			try {
				Files.writeString(path, original.replaceFirst("\"io\"\\s*:\\s*\\d+", "\"io\": 9"));
				check(ConfigHandler.readConfig().threadPriority.io == 9, "changed config value read from disk");
			} finally {
				Files.writeString(path, original);
			}

			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				world.getConnection().waitForChunksRender();
				int serverPriority = world.getServer().computeOnServer(server -> Thread.currentThread().getPriority());
				check(serverPriority == SERVER_PRIORITY, "integrated server thread priority is " + serverPriority + ", config says " + SERVER_PRIORITY);
				context.takeScreenshot("threadtweak-world");
				check(true, "world loaded and rendered");
			}
		} catch (Exception e) {
			System.out.println("[ThreadTweakTest] FAIL: " + e);
			throw new RuntimeException(e);
		}
	}
}
