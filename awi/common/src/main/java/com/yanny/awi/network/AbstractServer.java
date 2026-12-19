package com.yanny.awi.network;

import com.yanny.aci.CommonLogUtils;
import com.yanny.aci.api.NumberText;
import com.yanny.aci.network.NetworkUtils;
import com.yanny.aci.spawn.SpawnInfo;
import com.yanny.aci.tooltip.TooltipContext;
import com.yanny.awi.Utils;
import com.yanny.awi.api.IDataNode;
import com.yanny.awi.configuration.DimensionFilter;
import com.yanny.awi.api.ListNode;
import com.yanny.awi.manager.AwiServerRegistry;
import com.yanny.awi.manager.PluginManager;
import com.yanny.awi.platform.Services;
import com.yanny.awi.plugin.common.nodes.BaseLayoutScanner;
import com.yanny.awi.plugin.common.nodes.LevelStemNode;
import com.yanny.awi.plugin.common.nodes.WorldgenNodeCache;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.dimension.LevelStem;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

public abstract class AbstractServer {
    private static final Logger LOGGER = CommonLogUtils.getLogger(Utils.MOD_ID);

    private final List<WorldgenDataChunkMessage> chunks = new ArrayList<>();

    public List<WorldgenDataChunkMessage> getChunks() {
        return Collections.unmodifiableList(chunks);
    }

    public void readWorldgenInfo(ServerLevel level) {
        AwiServerRegistry serverRegistry = PluginManager.getInstance().serverRegistry;

        chunks.clear();
        TooltipContext.setPalette(serverRegistry.getTooltipCache());

        try {
            readWorldgenInfo(level, serverRegistry);
        } catch (Throwable e) {
            LOGGER.error("Failed to read worldgen info, players will see none", e);
        } finally {
            serverRegistry.clearCaches();
            serverRegistry.clearData();
            TooltipContext.clearPalette();
        }
    }

    private void readWorldgenInfo(ServerLevel level, AwiServerRegistry serverRegistry) {
        LOGGER.info("Started reading worldgen info");

        long startTime = System.currentTimeMillis();
        RegistryAccess registryAccess = level.registryAccess();
        Registry<LevelStem> levelStemRegistry = registryAccess.registryOrThrow(Registries.LEVEL_STEM);
        Map<ResourceLocation, IDataNode> worldgenNodes = new HashMap<>();
        DimensionFilter dimensionFilter = new DimensionFilter(serverRegistry.getConfiguration().dimensions);
        Predicate<ResourceLocation> isDimensionVisible = (dimension) -> dimensionFilter.isVisible(levelStemRegistry, dimension);
        long baseLayoutStart = System.currentTimeMillis();
        BaseLayoutScanner baseLayoutScanner = BaseLayoutScanner.scan(level, levelStemRegistry, isDimensionVisible, serverRegistry.getSurfaceRuleHandlers(), serverRegistry.getConfiguration().logMoreStatistics);

        LOGGER.info("Scanning base layout took {}ms", System.currentTimeMillis() - baseLayoutStart);

        WorldgenNodeCache nodeCache = new WorldgenNodeCache();
        SpawnInfo spawnInfo = null;

        if (!serverRegistry.getConfiguration().spawnInfo.isDisabled()) {
            long spawnInfoStart = System.currentTimeMillis();

            spawnInfo = new SpawnInfo(Utils.MOD_ID, registryAccess, Services.getPlatform()::getStructureSettings, serverRegistry.getConfiguration().spawnInfo,
                    serverRegistry.getConfiguration().showInGameNames);

            if (serverRegistry.getConfiguration().logMoreStatistics) {
                LOGGER.info("Collecting mob spawns took {}ms", System.currentTimeMillis() - spawnInfoStart);
            }
        }

        long buildStart = System.currentTimeMillis();

        for (LevelStem levelStem : levelStemRegistry) {
            ResourceLocation location = levelStemRegistry.getKey(levelStem);

            if (!isDimensionVisible.test(location)) {
                continue;
            }

            try {
                TooltipContext.set(location);
                worldgenNodes.put(location, new LevelStemNode(serverRegistry, levelStem, baseLayoutScanner.getBaseLayouts(location), nodeCache, spawnInfo));
            } catch (Throwable e) {
                LOGGER.error("Failed to build level stem {}", location, e);
            } finally {
                TooltipContext.clear();
            }
        }

        LOGGER.info("Building {} level nodes took {}ms", worldgenNodes.size(), System.currentTimeMillis() - buildStart);

        worldgenNodes = removeEmptyNodes(worldgenNodes);

        BaseLayoutScanner.Stats baseLayoutStats = baseLayoutScanner.getStats();

        LOGGER.info("Processing {} levels took {}ms", worldgenNodes.size(), System.currentTimeMillis() - startTime);

        if (serverRegistry.getConfiguration().logMoreStatistics) {
            LOGGER.info("Base Layout generation for {} biomes took {}ms, {} biomes were reused from cache",
                    baseLayoutStats.scannedBiomeCount(), baseLayoutStats.totalTimeMs(), baseLayoutStats.cachedBiomeCount());
            LOGGER.info("Base Layout scanned {} dimensions using {} distinct surface rules ({} distinct rule instances)",
                    baseLayoutStats.scannedDimensionCount(), baseLayoutStats.distinctSurfaceRules(), baseLayoutStats.distinctSurfaceRuleInstances());
            LOGGER.info("Base Layout time per biome: min {}ms, max {}ms, mean {}ms",
                    baseLayoutStats.minBiomeTimeMs(), baseLayoutStats.maxBiomeTimeMs(), NumberText.formatNumber(baseLayoutStats.meanBiomeTimeMs(), Locale.ROOT));

            LOGGER.info("Placed feature nodes: {} built, {} reused from cache", nodeCache.getPlacedFeatureMisses(), nodeCache.getPlacedFeatureHits());
            LOGGER.info("Generation step nodes: {} built, {} reused from cache", nodeCache.getGenerationStepMisses(), nodeCache.getGenerationStepHits());

            for (BaseLayoutScanner.DimensionCost cost : baseLayoutStats.costliestDimensions()) {
                LOGGER.info("Base Layout costliest dimension {}: {}ms over {} biomes, {} of them stopped only at the round cap",
                        cost.dimension(), cost.timeMs(), cost.biomeCount(), cost.roundCappedCount());
            }
        }

        ByteBuf rawBuf = Unpooled.buffer();
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(rawBuf, registryAccess);

        serverRegistry.getTooltipCache().encode(serverRegistry, buf);
        NetworkUtils.writeMapData(Utils.MOD_ID, serverRegistry, buf, worldgenNodes);
        NetworkUtils.compressAndStoreData(Utils.MOD_ID, rawBuf, (i, data) -> chunks.add(new WorldgenDataChunkMessage(i, data)));

        serverRegistry.printRuntimeInfo(serverRegistry.getConfiguration().logMoreStatistics);
    }

    public final void syncLootTables(Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            LOGGER.info("Started syncing worldgen info to {}", player.getScoreboardName());
            sendStartMessage(serverPlayer, new StartMessage(chunks.size()));

            for (WorldgenDataChunkMessage message : chunks) {
                try {
                    sendWorldgenDataChunkMessage(serverPlayer, message);
                } catch (Throwable e) {
                    LOGGER.warn("Failed to send message with error: {}", e.getMessage(), e);
                }
            }

            sendDoneMessage(serverPlayer, new DoneMessage());
            LOGGER.info("Finished syncing worldgen info to {}", player.getScoreboardName());
        }
    }

    protected abstract void sendStartMessage(ServerPlayer serverPlayer, StartMessage message);

    protected abstract void sendWorldgenDataChunkMessage(ServerPlayer serverPlayer, WorldgenDataChunkMessage message);

    protected abstract void sendDoneMessage(ServerPlayer serverPlayer, DoneMessage message);

    @NotNull
    private static Map<ResourceLocation, IDataNode> removeEmptyNodes(Map<ResourceLocation, IDataNode> nodes) {
        Map<ResourceLocation, IDataNode> result = new HashMap<>();
        int emptyNodes = 0;

        for (Map.Entry<ResourceLocation, IDataNode> entry : nodes.entrySet()) {
            IDataNode node = entry.getValue();

            if (node instanceof ListNode listNode) {
                listNode.optimizeList();

                if (!listNode.nodes().isEmpty()) {
                    result.put(entry.getKey(), listNode);
                } else {
                    emptyNodes++;
                    LOGGER.warn("Level {} was dropped - it contains no non-empty biome nodes", entry.getKey());
                }
            } else {
                emptyNodes++;
                LOGGER.warn("Level {} was dropped - node {} is not a ListNode", entry.getKey(), node.getClass().getName());
            }
        }

        LOGGER.info("Skipped {} empty or hidden nodes", emptyNodes);
        return result;
    }
}
