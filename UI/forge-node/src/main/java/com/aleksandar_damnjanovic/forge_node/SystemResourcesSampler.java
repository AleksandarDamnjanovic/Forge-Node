package com.aleksandar_damnjanovic.forge_node;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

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
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Samples utilization of CPU, RAM, disk, and network specifically consumed by the
 * local Forge Node (Spark) server process and runtime workspace.
 */
@Component
final class SystemResourcesSampler {

	private static final long DISK_CACHE_TTL_MS = 5000L;
	private static final long CPU_CACHE_TTL_MS = 900L;

	private final Path diskRoot;
	private final NetworkTrafficTracker networkTrafficTracker;
	private final Object diskLock = new Object();
	private final Object cpuLock = new Object();
	private volatile long lastDiskSampleMs = 0L;
	private volatile Map<String, Object> cachedDiskSample;
	private volatile long lastCpuSampleMs = 0L;
	private volatile Map<String, Object> cachedCpuSample;
	private volatile double lastValidProcPct = 0.0;

	@Autowired
	SystemResourcesSampler(NetworkTrafficTracker networkTrafficTracker) {
		this(resolveDefaultRoot(), networkTrafficTracker);
	}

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

	private static Path resolveDefaultRoot() {
		Path cwd = Paths.get("").toAbsolutePath().normalize();
		for (int i = 0; i < 6 && cwd != null; i++) {
			if (Files.isDirectory(cwd.resolve("SHARED")) || Files.isDirectory(cwd.resolve("AAU"))) {
				return cwd;
			}
			cwd = cwd.getParent();
		}
		return Paths.get("").toAbsolutePath().normalize();
	}

	Map<String, Object> sample() {
		return sample(this.networkTrafficTracker, true);
	}

	Map<String, Object> sample(NetworkTrafficTracker trackerOverride) {
		return sample(trackerOverride, true);
	}

	Map<String, Object> sample(NetworkTrafficTracker trackerOverride, boolean includeParts) {
		NetworkTrafficTracker tracker = trackerOverride != null ? trackerOverride : this.networkTrafficTracker;
		Map<String, Object> out = new LinkedHashMap<>();
		out.put("ok", true);
		out.put("sampledAt", System.currentTimeMillis());
		out.put("uptimeMillis", ManagementFactory.getRuntimeMXBean().getUptime());
		out.put("cpu", sampleCpu());
		out.put("memory", sampleMemory());
		out.put("disk", sampleDisk());
		if (tracker != null) {
			out.put("network", tracker.snapshot(includeParts));
		}
		return out;
	}

	static final class CompactDiffState {
		long diskBytes = -1L;
		String cpuSig = "";
		String memSig = "";
		String netScalarsSig = "";
		final Map<String, String> partSigs = new java.util.HashMap<>();

		void seedFromFull(Map<String, Object> full) {
			if (full == null) return;
			long curDisk = extractDiskUsedBytes(full);
			if (curDisk >= 0L) {
				this.diskBytes = curDisk;
			}
			if (full.get("cpu") instanceof Map<?, ?> cpu) {
				this.cpuSig = buildCpuSig(cpu);
			}
			if (full.get("memory") instanceof Map<?, ?> mem) {
				this.memSig = buildMemSig(mem);
			}
			if (full.get("network") instanceof Map<?, ?> net) {
				this.netScalarsSig = buildNetScalarsSig(net);
				this.partSigs.clear();
				if (net.get("parts") instanceof java.util.List<?> parts) {
					for (Object po : parts) {
						if (!(po instanceof Map<?, ?> p) || p.get("id") == null) continue;
						this.partSigs.put(String.valueOf(p.get("id")), buildPartSig(p));
					}
				}
			}
		}
	}

	private static String buildCpuSig(Map<?, ?> cpu) {
		return String.valueOf(cpu.get("sparkPercent")) + "|" + String.valueOf(cpu.get("sparkThreads"));
	}

	private static String buildMemSig(Map<?, ?> mem) {
		return String.valueOf(mem.get("sparkHeapPercent")) + "|"
				+ String.valueOf(mem.get("sparkHeapUsedBytes")) + "|"
				+ String.valueOf(mem.get("sparkRssBytes")) + "|"
				+ String.valueOf(mem.get("sparkNonHeapUsedBytes")) + "|"
				+ String.valueOf(mem.get("sparkProcessBytes"));
	}

	private static String buildNetScalarsSig(Map<?, ?> net) {
		return String.valueOf(net.get("totalRxBytes")) + "|"
				+ String.valueOf(net.get("totalTxBytes")) + "|"
				+ String.valueOf(net.get("rxRateBps")) + "|"
				+ String.valueOf(net.get("txRateBps")) + "|"
				+ String.valueOf(net.get("internalRxBytes")) + "|"
				+ String.valueOf(net.get("internalTxBytes")) + "|"
				+ String.valueOf(net.get("externalRxBytes")) + "|"
				+ String.valueOf(net.get("externalTxBytes")) + "|"
				+ String.valueOf(net.get("externalMqttPeers")) + "|"
				+ String.valueOf(net.get("deactivatedServices"));
	}

	private static String buildPartSig(Map<?, ?> p) {
		return String.valueOf(p.get("rxRateBps")) + "|"
				+ String.valueOf(p.get("txRateBps")) + "|"
				+ String.valueOf(p.get("rxBytes")) + "|"
				+ String.valueOf(p.get("txBytes")) + "|"
				+ String.valueOf(p.get("totalBytes")) + "|"
				+ String.valueOf(p.get("requests")) + "|"
				+ String.valueOf(p.get("sharePercent")) + "|"
				+ String.valueOf(p.get("scope")) + "|"
				+ String.valueOf(p.get("scopeLabel")) + "|"
				+ Boolean.TRUE.equals(p.get("serviceActive")) + "|"
				+ Boolean.TRUE.equals(p.get("deactivated"));
	}

	static Map<String, Object> toCompactDelta(Map<String, Object> full, boolean includeParts, long prevDiskUsedBytes) {
		CompactDiffState oneShot = new CompactDiffState();
		oneShot.diskBytes = prevDiskUsedBytes;
		return toCompactDelta(full, includeParts, oneShot);
	}

	/**
	 * Strips static labels, unchanged CPU/RAM/disk sub-objects, and unchanged breakdown rows
	 * for lightweight periodic SSE "resources" updates. Clients merge these fields into their
	 * initial full snapshot.
	 */
	@SuppressWarnings("unchecked")
	static Map<String, Object> toCompactDelta(Map<String, Object> full, boolean includeParts, CompactDiffState diff) {
		if (full == null) {
			return Map.of("ok", false);
		}
		Map<String, Object> compact = new LinkedHashMap<>();
		compact.put("ok", true);
		compact.put("compact", true);
		compact.put("uptimeMillis", full.get("uptimeMillis"));

		if (full.get("cpu") instanceof Map<?, ?> cpu) {
			String cpuSig = buildCpuSig(cpu);
			if (diff == null || !cpuSig.equals(diff.cpuSig)) {
				Map<String, Object> cCpu = new LinkedHashMap<>();
				cCpu.put("sparkPercent", cpu.get("sparkPercent"));
				cCpu.put("sparkThreads", cpu.get("sparkThreads"));
				compact.put("cpu", cCpu);
				if (diff != null) diff.cpuSig = cpuSig;
			}
		}
		if (full.get("memory") instanceof Map<?, ?> mem) {
			String memSig = buildMemSig(mem);
			if (diff == null || !memSig.equals(diff.memSig)) {
				Map<String, Object> cMem = new LinkedHashMap<>();
				cMem.put("sparkHeapPercent", mem.get("sparkHeapPercent"));
				cMem.put("sparkHeapUsedBytes", mem.get("sparkHeapUsedBytes"));
				cMem.put("sparkRssBytes", mem.get("sparkRssBytes"));
				cMem.put("sparkNonHeapUsedBytes", mem.get("sparkNonHeapUsedBytes"));
				cMem.put("sparkProcessBytes", mem.get("sparkProcessBytes"));
				compact.put("memory", cMem);
				if (diff != null) diff.memSig = memSig;
			}
		}
		if (full.get("disk") instanceof Map<?, ?> disk) {
			long curDisk = disk.get("sparkUsedBytes") instanceof Number n ? n.longValue() : -1L;
			if (diff == null || curDisk != diff.diskBytes) {
				compact.put("disk", disk);
				if (diff != null && curDisk >= 0L) diff.diskBytes = curDisk;
			}
		}
		if (full.get("network") instanceof Map<?, ?> net) {
			String netSig = buildNetScalarsSig(net);
			boolean scalarsChanged = diff == null || !netSig.equals(diff.netScalarsSig);
			java.util.List<Map<String, Object>> cParts = null;
			if (includeParts && net.get("parts") instanceof java.util.List<?> parts) {
				cParts = new java.util.ArrayList<>();
				for (Object po : parts) {
					if (!(po instanceof Map<?, ?> p) || p.get("id") == null) continue;
					String id = String.valueOf(p.get("id"));
					String partSig = buildPartSig(p);
					String prevPartSig = diff != null ? diff.partSigs.get(id) : null;
					long tot = p.get("totalBytes") instanceof Number n ? n.longValue() : 0L;
					boolean deactivated = Boolean.TRUE.equals(p.get("deactivated"));
					boolean active = Boolean.TRUE.equals(p.get("serviceActive"));
					if (prevPartSig != null && prevPartSig.equals(partSig)) {
						continue;
					}
					if (prevPartSig == null && tot == 0L && !deactivated && !active) {
						if (diff != null) diff.partSigs.put(id, partSig);
						continue;
					}
					if (diff != null) diff.partSigs.put(id, partSig);

					Map<String, Object> cp = new LinkedHashMap<>();
					cp.put("id", id);
					cp.put("rxRateBps", p.get("rxRateBps"));
					cp.put("txRateBps", p.get("txRateBps"));
					cp.put("scope", p.get("scope"));
					cp.put("scopeLabel", p.get("scopeLabel"));
					cp.put("serviceActive", active);
					cp.put("deactivated", deactivated);
					boolean intOnly = Boolean.TRUE.equals(p.get("internalOnly"));
					boolean extOnly = Boolean.TRUE.equals(p.get("externalOnly"));
					if (!extOnly) {
						cp.put("internalRxBytes", p.get("internalRxBytes"));
						cp.put("internalTxBytes", p.get("internalTxBytes"));
						cp.put("internalBytes", p.get("internalBytes"));
					}
					if (!intOnly) {
						cp.put("externalRxBytes", p.get("externalRxBytes"));
						cp.put("externalTxBytes", p.get("externalTxBytes"));
						cp.put("externalBytes", p.get("externalBytes"));
					}
					cp.put("rxBytes", p.get("rxBytes"));
					cp.put("txBytes", p.get("txBytes"));
					cp.put("totalBytes", tot);
					cp.put("sharePercent", p.get("sharePercent"));
					cp.put("requests", p.get("requests"));
					cParts.add(cp);
				}
			}
			boolean hasChangedParts = cParts != null && !cParts.isEmpty();
			if (scalarsChanged || hasChangedParts) {
				Map<String, Object> cNet = new LinkedHashMap<>();
				if (scalarsChanged) {
					cNet.put("totalRxBytes", net.get("totalRxBytes"));
					cNet.put("totalTxBytes", net.get("totalTxBytes"));
					cNet.put("totalBytes", net.get("totalBytes"));
					cNet.put("rxRateBps", net.get("rxRateBps"));
					cNet.put("txRateBps", net.get("txRateBps"));
					cNet.put("internalRxBytes", net.get("internalRxBytes"));
					cNet.put("internalTxBytes", net.get("internalTxBytes"));
					cNet.put("internalBytes", net.get("internalBytes"));
					cNet.put("externalRxBytes", net.get("externalRxBytes"));
					cNet.put("externalTxBytes", net.get("externalTxBytes"));
					cNet.put("externalBytes", net.get("externalBytes"));
					cNet.put("externalMqttPeers", net.get("externalMqttPeers"));
					cNet.put("deactivatedServices", net.get("deactivatedServices"));
					if (diff != null) diff.netScalarsSig = netSig;
				}
				if (hasChangedParts) {
					cNet.put("parts", cParts);
				}
				compact.put("network", cNet);
			}
		}
		return compact;
	}

	static long extractDiskUsedBytes(Map<String, Object> res) {
		if (res != null && res.get("disk") instanceof Map<?, ?> d && d.get("sparkUsedBytes") instanceof Number n) {
			return n.longValue();
		}
		return -1L;
	}

	private Map<String, Object> sampleCpu() {
		long now = System.currentTimeMillis();
		Map<String, Object> prev = this.cachedCpuSample;
		if (prev != null && (now - this.lastCpuSampleMs) < CPU_CACHE_TTL_MS) {
			return prev;
		}
		synchronized (cpuLock) {
			now = System.currentTimeMillis();
			if (this.cachedCpuSample != null && (now - this.lastCpuSampleMs) < CPU_CACHE_TTL_MS) {
				return this.cachedCpuSample;
			}
			Runtime rt = Runtime.getRuntime();
			OperatingSystemMXBean osBean = ManagementFactory.getOperatingSystemMXBean();
			double procPct = lastValidProcPct;
			long procCpuTimeMs = 0L;
			if (osBean instanceof com.sun.management.OperatingSystemMXBean sunOs) {
				double procRaw = sunOs.getProcessCpuLoad();
				if (procRaw >= 0.0) {
					procPct = roundOneDecimal(Math.min(100.0, procRaw * 100.0));
					lastValidProcPct = procPct;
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
			this.cachedCpuSample = cpu;
			this.lastCpuSampleMs = System.currentTimeMillis();
			return cpu;
		}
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
