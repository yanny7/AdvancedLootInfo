package com.yanny.awi.plugin.common.nodes;

import com.yanny.aci.CommonLogUtils;
import com.yanny.awi.Utils;
import com.yanny.awi.api.ISurfaceRuleHandler;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.SurfaceRules;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Runs {@link NodeUtils#getBaseBlocksForBiome} for every (dimension, biome) pair of a world up front, on one shared
 * thread pool.
 * <p>
 * Results are cached per (noise settings, biome): the scan's outcome depends only on the dimension's
 * {@link NoiseGeneratorSettings} (surface rule, height range, sea level, default block/fluid), the biome and the world
 * seed, so dimensions sharing settings scan each biome once.
 */
public class BaseLayoutScanner {
    private static final Logger LOGGER = CommonLogUtils.getLogger(Utils.MOD_ID);
    private static final long HEAP_PER_WORKER = 512L * 1024 * 1024;

    private final Map<Identifier, Map<Holder<Biome>, NodeUtils.LayerHolder>> resultsByDimension;
    private final Stats stats;

    /**
     * {@code totalTimeMs} is the real elapsed time of the whole parallel scan phase. The two surface-rule counts say how
     * much wider the result cache could get: {@code distinctSurfaceRules} counts rules that are structurally equal,
     * {@code sharedSurfaceRuleInstances} only those that are the very same object.
     */
    public record Stats(long totalTimeMs, int scannedBiomeCount, int cachedBiomeCount,
                        long minBiomeTimeMs, long maxBiomeTimeMs, double meanBiomeTimeMs,
                        int scannedDimensionCount, int distinctSurfaceRules, int distinctSurfaceRuleInstances,
                        List<DimensionCost> costliestDimensions) {}

    /** Summed scan time of one dimension. */
    public record DimensionCost(Identifier dimension, long timeMs, int biomeCount, int roundCappedCount) {}

    private record CacheKey(Object settings, Object biome) {}

    private record Task(Identifier dimension, NoiseBasedChunkGenerator generator, Holder<Biome> biome) {}

    private record TaskResult(Task task, NodeUtils.LayerHolder layers, long durationNanos, boolean cached) {}

    private BaseLayoutScanner(Map<Identifier, Map<Holder<Biome>, NodeUtils.LayerHolder>> resultsByDimension, Stats stats) {
        this.resultsByDimension = resultsByDimension;
        this.stats = stats;
    }

    @NotNull
    public static BaseLayoutScanner scan(ServerLevel level, Registry<LevelStem> levelStemRegistry, Predicate<Identifier> isDimensionVisible,
                                         Map<Identifier, Function<ISurfaceRuleHandler.Context, ISurfaceRuleHandler>> handlerFactories,
                                         boolean logStatistics) {
        return scan(level.registryAccess(), level.palettedContainerFactory(), level.registryAccess(), level.getSeed(), levelStemRegistry, isDimensionVisible, handlerFactories,
                NodeUtils.ScanSettings.DEFAULT, logStatistics);
    }

    /** @param codecLookup see {@link SurfaceRuleSpecializer}; the same object as {@code registryAccess} in game. */
    @NotNull
    public static BaseLayoutScanner scan(RegistryAccess registryAccess, PalettedContainerFactory palettedContainerFactory, HolderLookup.Provider codecLookup, long seed,
                                         Registry<LevelStem> levelStemRegistry, Predicate<Identifier> isDimensionVisible,
                                         Map<Identifier, Function<ISurfaceRuleHandler.Context, ISurfaceRuleHandler>> handlerFactories,
                                         NodeUtils.ScanSettings scanSettings, boolean logStatistics) {
        List<Task> tasks = new ArrayList<>();

        // Grouped by dimension so each worker keeps reusing the DimensionContext it already built (see ContextCache).
        for (LevelStem levelStem : levelStemRegistry) {
            Identifier dimension = levelStemRegistry.getKey(levelStem);

            if (levelStem.generator() instanceof NoiseBasedChunkGenerator generator && isDimensionVisible.test(dimension)) {
                for (Holder<Biome> biome : generator.getBiomeSource().possibleBiomes()) {
                    tasks.add(new Task(dimension, generator, biome));
                }
            }
        }

        // Per dimension, not per task: a structural HashSet of rules hashes whole rule trees. The identity set filters
        // first, so equals/hashCode runs a handful of times instead of once per biome.
        Set<SurfaceRules.RuleSource> distinctRuleInstances = Collections.newSetFromMap(new IdentityHashMap<>());
        Set<Identifier> scannedDimensions = new HashSet<>();

        for (Task task : tasks) {
            if (scannedDimensions.add(task.dimension())) {
                distinctRuleInstances.add(task.generator().generatorSettings().value().surfaceRule());
            }
        }

        Set<SurfaceRules.RuleSource> distinctRules = new HashSet<>(distinctRuleInstances);

        Map<CacheKey, CompletableFuture<NodeUtils.LayerHolder>> cache = new ConcurrentHashMap<>();
        ThreadLocal<ContextCache> threadLocalCtx = ThreadLocal.withInitial(ContextCache::new);
        NodeUtils.ScanOptions scanOptions = new NodeUtils.ScanOptions(scanSettings, logStatistics);
        ExecutorService executor = Executors.newFixedThreadPool(workerCount());
        Map<Identifier, Map<Holder<Biome>, NodeUtils.LayerHolder>> results = new HashMap<>();
        List<Long> scanDurations = new ArrayList<>();
        Map<Identifier, DimensionCost> costs = new HashMap<>();
        int cachedCount = 0;
        long startTime = System.nanoTime();

        try {
            List<Future<TaskResult>> futures = tasks.stream()
                    .map((task) -> executor.submit(() -> runTask(task, registryAccess, palettedContainerFactory, codecLookup, seed, handlerFactories, cache, threadLocalCtx.get(), scanOptions)))
                    .toList();

            for (int i = 0; i < futures.size(); i++) {
                Task task = tasks.get(i);

                try {
                    TaskResult result = futures.get(i).get();

                    results.computeIfAbsent(task.dimension(), (k) -> new HashMap<>()).put(task.biome(), result.layers());

                    if (result.cached()) {
                        cachedCount++;
                    } else {
                        scanDurations.add(result.durationNanos());
                    }

                    int capped = result.layers().hitRoundCap() ? 1 : 0;
                    DimensionCost cost = new DimensionCost(task.dimension(), result.durationNanos() / 1_000_000L, 1, capped);

                    costs.merge(task.dimension(), cost, BaseLayoutScanner::addCosts);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    LOGGER.error("Base layout scan interrupted for biome {} in {}", biomeName(task.biome()), task.dimension(), e);
                    break;
                } catch (Exception e) {
                    LOGGER.error("Failed to scan base layout for biome {} in {}", biomeName(task.biome()), task.dimension(), e);
                }
            }
        } finally {
            executor.shutdownNow();
        }

        List<DimensionCost> costliest = costs.values().stream()
                .sorted(Comparator.comparingLong(DimensionCost::timeMs).reversed())
                .limit(5)
                .toList();

        return new BaseLayoutScanner(results, buildStats(System.nanoTime() - startTime, scanDurations, cachedCount,
                scannedDimensions.size(), distinctRules.size(), distinctRuleInstances.size(), costliest));
    }

    private static int workerCount() {
        Runtime runtime = Runtime.getRuntime();
        long headroom = runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory());
        long byMemory = headroom / HEAP_PER_WORKER;

        return (int) Math.max(1, Math.min(runtime.availableProcessors() - 1, byMemory));
    }

    @NotNull
    private static DimensionCost addCosts(DimensionCost a, DimensionCost b) {
        return new DimensionCost(a.dimension(), a.timeMs() + b.timeMs(), a.biomeCount() + b.biomeCount(), a.roundCappedCount() + b.roundCappedCount());
    }

    @NotNull
    private static TaskResult runTask(Task task, RegistryAccess registryAccess, PalettedContainerFactory palettedContainerFactory, HolderLookup.Provider codecLookup, long seed,
                                      Map<Identifier, Function<ISurfaceRuleHandler.Context, ISurfaceRuleHandler>> handlerFactories,
                                      Map<CacheKey, CompletableFuture<NodeUtils.LayerHolder>> cache, ContextCache contextCache,
                                      NodeUtils.ScanOptions scanOptions) {
        CacheKey key = new CacheKey(settingsKey(task.generator()), biomeKey(task.biome()));
        CompletableFuture<NodeUtils.LayerHolder> scan = new CompletableFuture<>();
        CompletableFuture<NodeUtils.LayerHolder> cached = cache.putIfAbsent(key, scan);

        if (cached != null) {
            return new TaskResult(task, cached.join(), 0, true);
        }

        try {
            NodeUtils.DimensionContext ctx = contextCache.get(task, registryAccess, palettedContainerFactory, codecLookup, seed, handlerFactories);
            long startTime = System.nanoTime();
            NodeUtils.LayerHolder layers = NodeUtils.getBaseBlocksForBiome(ctx, task.biome(), scanOptions);
            long duration = System.nanoTime() - startTime;

            scan.complete(layers);
            return new TaskResult(task, layers, duration, false);
        } catch (Throwable e) {
            scan.completeExceptionally(e);
            throw e;
        }
    }

    @NotNull
    private static Stats buildStats(long elapsedNanos, List<Long> scanDurations, int cachedCount, int dimensionCount,
                                    int distinctRules, int distinctRuleInstances, List<DimensionCost> costliest) {
        long min = 0;
        long max = 0;
        double mean = 0;

        if (!scanDurations.isEmpty()) {
            long sum = 0;

            min = Long.MAX_VALUE;

            for (long nanos : scanDurations) {
                min = Math.min(min, nanos);
                max = Math.max(max, nanos);
                sum += nanos;
            }

            min /= 1_000_000L;
            max /= 1_000_000L;
            mean = (double) sum / scanDurations.size() / 1_000_000.0;
        }

        return new Stats(elapsedNanos / 1_000_000L, scanDurations.size(), cachedCount, min, max, mean,
                dimensionCount, distinctRules, distinctRuleInstances, costliest);
    }

    /** Base blocks discovered for one dimension, keyed by biome; empty for dimensions without a noise generator. */
    @NotNull
    public Map<Holder<Biome>, NodeUtils.LayerHolder> getBaseLayouts(@Nullable Identifier dimension) {
        return resultsByDimension.getOrDefault(dimension, Map.of());
    }

    @NotNull
    public Stats getStats() {
        return stats;
    }

    /**
     * Per-thread {@link NodeUtils.DimensionContext} holder. Building one creates a {@link RandomState}, so it is kept
     * for as long as the worker keeps receiving tasks of the same dimension; only one context per thread is alive at a
     * time, which bounds the memory the mock chunks hold.
     */
    private static class ContextCache {
        private Identifier dimension;
        private NodeUtils.DimensionContext context;

        @NotNull
        NodeUtils.DimensionContext get(Task task, RegistryAccess registryAccess, PalettedContainerFactory palettedContainerFactory, HolderLookup.Provider codecLookup, long seed,
                                       Map<Identifier, Function<ISurfaceRuleHandler.Context, ISurfaceRuleHandler>> handlerFactories) {
            if (context == null || !task.dimension().equals(dimension)) {
                RandomState randomState = RandomState.create(
                        task.generator().generatorSettings().value(),
                        registryAccess.lookupOrThrow(Registries.NOISE),
                        seed
                );

                dimension = task.dimension();
                context = new NodeUtils.DimensionContext(registryAccess, palettedContainerFactory, codecLookup, task.generator(), randomState, handlerFactories);
            }

            return context;
        }
    }

    /** Dimensions sharing noise settings produce identical scans, so the settings' registry key is the cache key. */
    @NotNull
    private static Object settingsKey(NoiseBasedChunkGenerator generator) {
        Holder<NoiseGeneratorSettings> settings = generator.generatorSettings();
        return settings.unwrapKey().map((key) -> (Object) key.identifier()).orElseGet(settings::value);
    }

    @NotNull
    private static Object biomeKey(Holder<Biome> biome) {
        return biome.unwrapKey().map((key) -> (Object) key.identifier()).orElseGet(biome::value);
    }

    @NotNull
    private static String biomeName(Holder<Biome> biome) {
        return biome.unwrapKey().map((key) -> key.identifier().toString()).orElse("<unnamed biome>");
    }
}
