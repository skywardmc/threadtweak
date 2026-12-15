package com.github.getchoo.smoothboot.mixin;

import com.github.getchoo.smoothboot.SmoothBoot;
import com.github.getchoo.smoothboot.util.LoggingForkJoinWorkerThread;
import net.minecraft.TracingExecutor;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.atomic.AtomicInteger;

@Mixin(Util.class)
public abstract class UtilMixin {
	@Shadow
	private static void onThreadException(Thread thread, Throwable throwable) {}

	/**
	 * Replaces the executors while Util creates them in its static initializer.
	 * Only the "Main" background executor goes through makeExecutor.
	 */
	@Inject(method = "makeExecutor", at = @At("HEAD"), cancellable = true)
	private static void onMakeExecutor(String name, CallbackInfoReturnable<TracingExecutor> cir) {
		cir.setReturnValue(replWorker(name));
		SmoothBoot.LOGGER.debug("{} worker replaced", name);
	}

	/**
	 * Only the IO pool is replaced. The download pool made by the same method keeps its vanilla threads.
	 */
	@Inject(method = "makeIoExecutor", at = @At("HEAD"), cancellable = true)
	private static void onMakeIoExecutor(String prefix, boolean daemon, CallbackInfoReturnable<TracingExecutor> cir) {
		if (prefix.equals("IO-Worker-")) {
			cir.setReturnValue(replIoWorker());
			SmoothBoot.LOGGER.debug("IO worker replaced");
		}
	}

	/**
	 * Replace
	 */
	@Unique
	private static TracingExecutor replWorker(String name) {
		if (!SmoothBoot.initConfig) {
			SmoothBoot.regConfig();
			SmoothBoot.initConfig = true;
		}

		AtomicInteger atomicInteger = new AtomicInteger(1);

		ExecutorService service = new ForkJoinPool(Math.clamp(SmoothBoot.config.threadCount.main, 1, 0x7fff), forkJoinPool -> {
				String workerName = "Worker-" + name + "-" + atomicInteger.getAndIncrement();
				SmoothBoot.LOGGER.debug("Initialized {}", workerName);

				ForkJoinWorkerThread forkJoinWorkerThread = new LoggingForkJoinWorkerThread(forkJoinPool, SmoothBoot.LOGGER);
				forkJoinWorkerThread.setPriority(SmoothBoot.config.threadPriority.main);
				forkJoinWorkerThread.setName(workerName);
				return forkJoinWorkerThread;
		}, UtilMixin::onThreadException, true);

		return new TracingExecutor(service);
	}

	/**
	 * Replace
	 */
	@Unique
	private static TracingExecutor replIoWorker() {
		AtomicInteger atomicInteger = new AtomicInteger(1);

		ExecutorService service = Executors.newCachedThreadPool(runnable -> {
			String workerName = "IO-Worker-" + atomicInteger.getAndIncrement();
			SmoothBoot.LOGGER.debug("Initialized {}", workerName);

			Thread thread = new Thread(runnable);
			thread.setName(workerName);
			thread.setDaemon(true);
			thread.setPriority(SmoothBoot.config.threadPriority.io);
			thread.setUncaughtExceptionHandler(UtilMixin::onThreadException);
			return thread;
		});

		return new TracingExecutor(service);
	}
}
