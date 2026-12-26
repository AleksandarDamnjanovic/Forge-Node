package com.aleksandar_damnjanovic.forge_node;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.lang.management.OperatingSystemMXBean;
import java.lang.management.ThreadMXBean;
import java.nio.file.FileStore;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Samples utilization of CPU, RAM, disk, and network specifically consumed by the
 * local Forge Node (Spark) server process and runtime workspace.
 */
final class SystemResourcesSampler {

	private static final long DISK_CACHE_TTL_MS = 5000L;

	private final Path diskRoot;
	private final NetworkTrafficTracker networkTrafficTracker;
	private final Object diskLock = new Object();
	private volatile long lastDiskSampleMs = 0L;
	private volatile Map<String, Object> cachedDiskSample;

	SystemResourcesSampler(Path diskRoot) {
		this(diskRoot, null);
	}

	SystemResourcesSampler(Path diskRoot, NetworkTrafficTracker networkTrafficTracker) {
		this.diskRoot = diskRoot;
		this.networkTrafficTracker = networkTrafficTracker;
		// Prime HotSpot CPU load counters so subsequent reads return valid deltas immediately.
		try {
			OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
			if (osBean instanceof com.sun.management.OperatingSystemMXBean sunOs) {
				sunOs.getCpuLoad();
				sunOs.getProcessCpuLoad();
			}
		} catch (Throwable ignored) {
		}
	}

	Map<String, Object> sample() {
		return sample(this.networkTrafficTracker);
	}

	Map<String, Object> sample(NetworkTrafficTracker trackerOverride) {
		NetworkTrafficTracker tracker = trackerOverride != null ? trackerOverride : this.networkTrafficTracker;
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("ok", true);
		out.put("sampledAt", System.currentTimeMillis());
		out.put("uptimeMillis", ManagementFactory.getRuntimeMXBean().getUptime());
		out.put("cpu", sampleCpu());
		out.put("memory", sampleMemory());
		out.put("disk", sampleDisk());
		if (tracker != null) {
			out.put("network", tracker.snapshot());
		}
		return out;
	}

	private Map<String, Object> sampleCpu() {
		Runtime rt = Runtime.getRuntime();
		OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
		double procPct = 0.0;
		long procCpuTimeMs = 0L;
		if (osBean instanceof com.sun.management.OperatingSystemMXBean sunOs) {
			double procRaw = sunOs.getProcessCpuLoad();
			if (procRaw >= 0.0) {
				procPct = roundOneDecimal(Math.min(100.0, procRaw * 100.0));
			}
			long cpuNs = sunOs.getProcessCpuTime();
			if (cpuNs >= 0L) {
				procCpuTimeMs = cpuNs / 1_000_000L;
			}
		}
		int threadCount = 0;
		try {
			ThreadMXBean tBean = ManagementFactory.getThreadMXBean();
			if (tBean != null) {
				threadCount = tBean.getThreadCount();
			}
		} catch (Throwable ignored) {
		}
		double loadAvg = osBean.getSystemLoadAverage();
		Map<String, Object> cpu = new LinkedHashMap<>();
		cpu.put("sparkPercent", procPct);
		cpu.put("systemPercent", procPct);
		cpu.put("sparkCpuTimeMs", procCpuTimeMs);
		cpu.put("sparkThreads", threadCount);
		cpu.put("cores", rt.availableProcessors());
		cpu.put("loadAverage", loadAvg >= 0.0 ? roundTwoDecimals(loadAvg) : null);
		return cpu;
	}

	private Map<String, Object> sampleMemory() {
		Runtime rt = Runtime.getRuntime();
		long jvmUsed = Math.max(0L, rt.totalMemory() - rt.freeMemory());
		long jvmCommitted = Math.max(jvmUsed, rt.totalMemory());
		long jvmMax = Math.max(jvmUsed, rt.maxMemory());
		double jvmPct = jvmMax > 0 ? roundOneDecimal(Math.min(100.0, (jvmUsed * 100.0) / jvmMax)) : 0.0;

		long nonHeapUsed = 0L;
		long nonHeapCommitted = 0L;
		try {
			MemoryMXBean memBean = ManagementFactory.getMemoryMXBean();
			if (memBean != null) {
				MemoryUsage nonHeap = memBean.getNonHeapMemoryUsage();
				if (nonHeap != null) {
					nonHeapUsed = Math.max(0L, nonHeap.getUsed());
					nonHeapCommitted = Math.max(nonHeapUsed, nonHeap.getCommitted());
				}
			}
		} catch (Throwable ignored) {
		}

		long rssBytes = readSparkProcessRssBytes();
		long sparkProcessUsed = rssBytes > 0L ? rssBytes : (jvmUsed + nonHeapUsed);
		long sparkBudget = Math.max(sparkProcessUsed, jvmMax + nonHeapCommitted);

		Map<String, Object> mem = new LinkedHashMap<>();
		mem.put("usedBytes", sparkProcessUsed);
		mem.put("totalBytes", sparkBudget);
		mem.put("freeBytes", Math.max(0L, jvmMax - jvmUsed));
		mem.put("usedPercent", jvmPct);
		mem.put("sparkProcessBytes", sparkProcessUsed);
		mem.put("sparkRssBytes", rssBytes);
		mem.put("sparkNonHeapUsedBytes", nonHeapUsed);
		mem.put("sparkHeapCommittedBytes", jvmCommitted);
		mem.put("sparkHeapUsedBytes", jvmUsed);
		mem.put("sparkHeapMaxBytes", jvmMax);
		mem.put("sparkHeapPercent", jvmPct);
		return mem;
	}

	private Map<String, Object> sampleDisk() {
		long now = System.currentTimeMillis();
		Map<String, Object> prev = this.cachedDiskSample;
		if (prev != null && (now - this.lastDiskSampleMs) < DISK_CACHE_TTL_MS) {
			return prev;
		}
		synchronized (diskLock) {
			now = System.currentTimeMillis();
			if (this.cachedDiskSample != null && (now - this.lastDiskSampleMs) < DISK_CACHE_TTL_MS) {
				return this.cachedDiskSample;
			}
			Path root = (diskRoot != null && Files.exists(diskRoot))
					? diskRoot.toAbsolutePath().normalize()
					: Path.of(".").toAbsolutePath().normalize();

			long aauBytes = computeDirectoryBytes(root.resolve("AAU"), false);
			long sharedBytes = computeDirectoryBytes(root.resolve("SHARED"), false);
			long auBytes = computeDirectoryBytes(root.resolve("AU"), false);
			long helpersBytes = computeDirectoryBytes(root.resolve("helpers"), false)
					+ computeDirectoryBytes(root.resolve("heplers"), false);
			long uiBytes = computeDirectoryBytes(root.resolve("UI"), true);
			long sparkUsed = aauBytes + sharedBytes + auBytes + helpersBytes + uiBytes;

			long storeTotal = 0L;
			try {
				FileStore store = Files.getFileStore(root);
				storeTotal = Math.max(0L, store.getTotalSpace());
			} catch (Exception ignored) {
			}

			long refTotal = Math.max(sparkUsed, storeTotal);
			double usedPct = storeTotal > 0L
					? roundTwoDecimals(Math.min(100.0, (sparkUsed * 100.0) / storeTotal))
					: (sparkUsed > 0L ? 100.0 : 0.0);

			Map<String, Object> breakdown = new LinkedHashMap<>();
			breakdown.put("aauBytes", aauBytes);
			breakdown.put("sharedBytes", sharedBytes);
			breakdown.put("auBytes", auBytes);
			breakdown.put("helpersBytes", helpersBytes);
			breakdown.put("uiBytes", uiBytes);

			Map<String, Object> disk = new LinkedHashMap<>();
			disk.put("path", root.toString());
			disk.put("sparkUsedBytes", sparkUsed);
			disk.put("usedBytes", sparkUsed);
			disk.put("totalBytes", refTotal);
			disk.put("freeBytes", Math.max(0L, refTotal - sparkUsed));
			disk.put("usedPercent", usedPct);
			disk.put("sparkBreakdown", breakdown);

			this.cachedDiskSample = disk;
			this.lastDiskSampleMs = System.currentTimeMillis();
			return disk;
		}
	}

	private static long computeDirectoryBytes(Path dir, boolean filterDevBuildDirs) {
		if (dir == null || !Files.exists(dir)) {
			return 0L;
		}
		final long[] sum = {0L};
		try {
			Files.walkFileTree(dir, new SimpleFileVisitor<>() {
				@Override
				public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes attrs) {
					String name = d.getFileName() != null ? d.getFileName().toString() : "";
					if (".git".equals(name) || "node_modules".equals(name) || ".mvn".equals(name)) {
						return FileVisitResult.SKIP_SUBTREE;
					}
					if (filterDevBuildDirs && ("classes".equals(name) || "test-classes".equals(name)
							|| "surefire-reports".equals(name) || "maven-status".equals(name)
							|| "generated-sources".equals(name) || "generated-test-sources".equals(name)
							|| "maven-archiver".equals(name))) {
						return FileVisitResult.SKIP_SUBTREE;
					}
					return FileVisitResult.CONTINUE;
				}

				@Override
				public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
					if (attrs != null && attrs.isRegularFile()) {
						sum[0] += Math.max(0L, attrs.size());
					}
					return FileVisitResult.CONTINUE;
				}

				@Override
				public FileVisitResult visitFileFailed(Path file, IOException exc) {
					return FileVisitResult.CONTINUE;
				}
			});
		} catch (Exception ignored) {
		}
		return sum[0];
	}

	private static long readSparkProcessRssBytes() {
		Path status = Path.of("/proc/self/status");
		if (!Files.isReadable(status)) {
			return 0L;
		}
		try {
			for (String line : Files.readAllLines(status)) {
				if (line.startsWith("VmRSS:")) {
					String rest = line.substring("VmRSS:".length()).trim().split("\\s+")[0];
					long kb = Long.parseLong(rest);
					return Math.max(0L, kb * 1024L);
				}
			}
		} catch (Exception ignored) {
		}
		return 0L;
	}

	private static double roundOneDecimal(double val) {
		return Math.round(val * 10.0) / 10.0;
	}

	private static double roundTwoDecimals(double val) {
		return Math.round(val * 100.0) / 100.0;
	}
}
