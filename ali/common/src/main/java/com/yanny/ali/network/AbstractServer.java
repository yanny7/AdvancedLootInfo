package com.yanny.ali.network;

import com.google.common.base.Suppliers;
import com.yanny.aci.CommonLogUtils;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.network.NetworkUtils;
import com.yanny.aci.spawn.SpawnInfo;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipContext;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.Utils;
import com.yanny.ali.api.*;
import com.yanny.ali.configuration.AliConfig;
import com.yanny.ali.language.Lang;
import com.yanny.ali.manager.AliServerRegistry;
import com.yanny.ali.manager.FakeLootDataManager;
import com.yanny.ali.manager.PluginManager;
import com.yanny.ali.platform.Services;
import com.yanny.ali.plugin.common.EntityLootTableResolver;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.TraderDetector;
import com.yanny.ali.plugin.common.nodes.EntityLootTableNode;
import com.yanny.ali.plugin.common.nodes.LootTableNode;
import com.yanny.ali.plugin.common.trades.TradeNode;
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.ali.plugin.glm.LootPage;
import com.yanny.ali.plugin.glm.Match;
import com.yanny.ali.plugin.glm.PageMatch;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.slf4j.Logger;

import java.util.*;
import java.util.function.BinaryOperator;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public abstract class AbstractServer {
    private static final Logger LOGGER = CommonLogUtils.getLogger(Utils.MOD_ID);

    private final List<LootDataChunkMessage> chunks = new ArrayList<>();
    private FakeLootDataManager fakeLootDataManager;

    public FakeLootDataManager getFakeLootDataManager(HolderLookup.Provider provider) {
        if (fakeLootDataManager == null) {
            fakeLootDataManager = new FakeLootDataManager(provider);
        }

        return fakeLootDataManager;
    }

    public List<LootDataChunkMessage> getChunks() {
        return Collections.unmodifiableList(chunks);
    }

    public final void clearLootData() {
        chunks.clear();
    }

    public final void readLootTables(ReloadableServerRegistries.Holder manager) {
        AliServerRegistry serverRegistry = PluginManager.getInstance().serverRegistry;

        TooltipContext.setPalette(serverRegistry.getTooltipCache());

        try {
            readLootTables(manager, serverRegistry);
        } catch (Throwable e) {
            LOGGER.error("Failed to read loot info, keeping the data of the last successful scan", e);
        } finally {
            fakeLootDataManager.clearLootTables();
            serverRegistry.clearCaches();
            TooltipContext.clearPalette();
        }
    }

    private void readLootTables(ReloadableServerRegistries.Holder manager, AliServerRegistry serverRegistry) {
        LOGGER.info("Started reading loot info");

        long startTime = System.currentTimeMillis();
        AliConfig config = PluginManager.getInstance().commonRegistry.getConfiguration();

        Map<Identifier, LootTable> lootTables = collectLootTables(manager);
        Map<Identifier, IDataNode> lootNodes;
        Map<Identifier, LootTable> unprocessedLootTables = new HashMap<>(lootTables);
        Map<Identifier, LootTable> fakeLootTables = new HashMap<>(fakeLootDataManager.getLootTables());
        List<ILootModifier<?>> lootModifiers = serverRegistry.buildLootModifiers();
        List<IPageLootModifier> pageLootModifiers = serverRegistry.buildPageLootModifiers();

        LOGGER.info("Collected {} loot modifiers", lootModifiers.size() + pageLootModifiers.size());
        Map<ILootModifier.IType<?>, List<ILootModifier<?>>> groupedTypes = lootModifiers.stream().collect(Collectors.groupingBy(ILootModifier::getType));
        List<ILootModifier<?>> blockLootModifiers = groupedTypes.getOrDefault(ILootModifier.IType.BLOCK, Collections.emptyList());
        List<ILootModifier<?>> entityLootModifiers = groupedTypes.getOrDefault(ILootModifier.IType.ENTITY, Collections.emptyList());
        List<ILootModifier<?>> lootTableLootModifiers = groupedTypes.getOrDefault(ILootModifier.IType.LOOT_TABLE, Collections.emptyList());
        List<ILootModifier<?>> unboundedLootModifiers = groupedTypes.getOrDefault(ILootModifier.IType.UNBOUNDED, Collections.emptyList());
        Set<Object> attachedLootModifiers = Collections.newSetFromMap(new IdentityHashMap<>());
        List<PendingPage> pages = new ArrayList<>();
        Map<Identifier, IDataNode> tradeNodes;

        SpawnInfo spawnInfo = null;

        if (!config.spawnInfo.isDisabled()) {
            long spawnInfoStart = System.currentTimeMillis();

            spawnInfo = new SpawnInfo(Utils.MOD_ID, serverRegistry.getServerLevel().registryAccess(), Services.getPlatform()::getStructureSettings, config.spawnInfo, config.showInGameNames);

            if (config.logMoreStatistics) {
                LOGGER.info("Collecting mob spawns took {}ms", System.currentTimeMillis() - spawnInfoStart);
            }
        }

        lootTables.forEach(serverRegistry::addLootTable); // used for table references

        Map<LootTable, LootModel.Table> models = new IdentityHashMap<>();
        Map<Identifier, List<Block>> blocksByLootTable = getBlocksByLootTable();
        Set<Identifier> referencedLootTables = collectReferencedLootTables(serverRegistry, lootTables, fakeLootTables, blocksByLootTable, models);

        long collectionStart = System.currentTimeMillis();

        collectBlockPages(config, blocksByLootTable, unprocessedLootTables, blockLootModifiers, lootTableLootModifiers, unboundedLootModifiers, pages);
        collectEntityPages(serverRegistry, config, serverRegistry.getServerLevel(), unprocessedLootTables, fakeLootTables, entityLootModifiers, lootTableLootModifiers,
                unboundedLootModifiers, !pageLootModifiers.isEmpty(), referencedLootTables, pages);
        collectGameplayPages(config, unprocessedLootTables, lootTableLootModifiers, unboundedLootModifiers, pages);

        LOGGER.info("Collecting {} pages took {}ms", pages.size(), System.currentTimeMillis() - collectionStart);

        long evaluationStart = System.currentTimeMillis();

        List<IPageLootModifier> lazyLootModifiers = config.showUnboundedGlobalLootModifiers ? List.of() : pageLootModifiers.stream().filter(IPageLootModifier::isAutoDetected).toList();
        List<IPageLootModifier> eagerLootModifiers = lazyLootModifiers.isEmpty() ? pageLootModifiers : pageLootModifiers.stream().filter((m) -> !m.isAutoDetected()).toList();
        Set<IPageLootModifier> boundLootModifiers = evaluatePages(config, pages, eagerLootModifiers);

        LOGGER.info("Evaluating {} global loot modifiers against {} pages took {}ms", eagerLootModifiers.size(), pages.size(), System.currentTimeMillis() - evaluationStart);

        long buildStart = System.currentTimeMillis();

        // apply modifiers
        lootNodes = buildPages(serverRegistry, config, spawnInfo, pages, fakeLootTables, blocksByLootTable, models, pageLootModifiers, lazyLootModifiers, boundLootModifiers,
                attachedLootModifiers);

        LOGGER.info("Building {} pages took {}ms", pages.size(), System.currentTimeMillis() - buildStart);

        int totalLootModifiers = lootModifiers.size() + pageLootModifiers.size();

        if (totalLootModifiers > attachedLootModifiers.size()) {
            LOGGER.info("{} of {} loot modifiers ended up on no page", totalLootModifiers - attachedLootModifiers.size(), totalLootModifiers);
        }

        lootNodes = removeEmptyLootTable(serverRegistry, lootNodes);

        if (config.showEntitiesWithoutLoot && spawnInfo != null) {
            addEntitiesWithoutLoot(config, spawnInfo, lootNodes);
        }

        logUnregisteredTraders(serverRegistry, config);
        tradeNodes = new HashMap<>(processTrades(serverRegistry, config));

        LOGGER.info("Processing {} loot tables, {} fake loot tables and {} trades took {}ms", lootNodes.size(), fakeLootTables.size(), tradeNodes.size(), System.currentTimeMillis() - startTime);

        ByteBuf rawBuf = Unpooled.buffer();
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(rawBuf, serverRegistry.getServerLevel().registryAccess());
        List<LootDataChunkMessage> newChunks = new ArrayList<>();

        // storing and compressing data
        serverRegistry.getTooltipCache().encode(serverRegistry, buf);
        writeLootData(serverRegistry, buf, lootNodes);
        NetworkUtils.writeMapData(Utils.MOD_ID, serverRegistry, buf, tradeNodes);

        NetworkUtils.compressAndStoreData(Utils.MOD_ID, rawBuf, (i, data) -> newChunks.add(new LootDataChunkMessage(i, data)));
        chunks.clear();
        chunks.addAll(newChunks);

        serverRegistry.printRuntimeInfo(config.logMoreStatistics);
    }

    public final void syncLootTables(Player player) {
        if (player instanceof ServerPlayer serverPlayer) {
            LOGGER.info("Started syncing loot info to {}", player.getScoreboardName());
            sendStartMessage(serverPlayer, new StartMessage(chunks.size()));

            for (LootDataChunkMessage message : chunks) {
                try {
                    sendLootDataChunkMessage(serverPlayer, message);
                } catch (Throwable e) {
                    LOGGER.warn("Failed to send message with error: {}", e.getMessage(), e);
                }
            }

            sendDoneMessage(serverPlayer, new DoneMessage());
            LOGGER.info("Finished syncing loot info to {}", player.getScoreboardName());
        }
    }

    protected abstract void sendStartMessage(ServerPlayer serverPlayer, StartMessage message);

    protected abstract void sendLootDataChunkMessage(ServerPlayer serverPlayer, LootDataChunkMessage message);

    protected abstract void sendDoneMessage(ServerPlayer serverPlayer, DoneMessage message);

    /**
     * The items a table produces are collected here only to tell an empty table from a real one - the client derives
     * its own from the very same node tree ({@code GenericUtils.collectItems}), so nothing item-shaped is sent.
     */
    @NotNull
    private static Map<Identifier, IDataNode> removeEmptyLootTable(AliServerRegistry serverRegistry, Map<Identifier, IDataNode> lootNodes) {
        Map<Identifier, IDataNode> result = new HashMap<>();
        int emptyLootTables = 0;
        int injectedLootTables = 0;

        for (Map.Entry<Identifier, IDataNode> entry : lootNodes.entrySet()) {
            IDataNode node = entry.getValue();

            NodeUtils.replaceEmptyItems(node);

            if (node instanceof ListNode listNode) {
                listNode.optimizeList();
            }

            if (!collectItems(node).isEmpty()) {
                if (!serverRegistry.isSubTable(entry.getKey())) {
                    result.put(entry.getKey(), node);
                } else {
                    injectedLootTables++;
                }
            } else {
                emptyLootTables++;
            }
        }

        LOGGER.info("Skipped {} empty or hidden loot tables and {} injected loot tables", emptyLootTables, injectedLootTables);
        return result;
    }

    @NotNull
    private static Map<Identifier, LootTable> collectLootTables(ReloadableServerRegistries.Holder manager) {
        Map<Identifier, LootTable> lootTables = new HashMap<>();
        Registry<LootTable> registry = (Registry<LootTable>)manager.lookup().lookup(Registries.LOOT_TABLE).orElseThrow();

        registry.entrySet().forEach((e) -> lootTables.put(e.getKey().identifier(), e.getValue()));
        return lootTables;
    }

    @NotNull
    private static Map<Identifier, List<Block>> getBlocksByLootTable() {
        Map<Identifier, List<Block>> blocksByLootTable = new LinkedHashMap<>();

        for (Block block : BuiltInRegistries.BLOCK) {
            blocksByLootTable.computeIfAbsent(Utils.getLootTableKey(block), (k) -> new ArrayList<>()).add(block);
        }

        return blocksByLootTable;
    }

    @Nullable
    private static Block getOnlyBlock(Map<Identifier, List<Block>> blocksByLootTable, Identifier location) {
        List<Block> blocks = blocksByLootTable.getOrDefault(location, List.of());

        return blocks.size() == 1 ? blocks.get(0) : null;
    }

    private static void collectBlockPages(AliConfig config, Map<Identifier, List<Block>> blocksByLootTable, Map<Identifier, LootTable> lootTables,
                                          List<ILootModifier<?>> blockLootModifiers,
                                          List<ILootModifier<?>> lootTableLootModifiers, List<ILootModifier<?>> unboundedLootModifiers, List<PendingPage> pages) {
        // blocks sharing a single loot table (vanilla's dropsLike, e.g. wall banner -> banner) all contribute their
        // loot modifiers to the one node stored under that table's id, instead of the first block claiming it
        for (Map.Entry<Identifier, List<Block>> entry : blocksByLootTable.entrySet()) {
            Identifier location = entry.getKey();
            List<Block> blocks = entry.getValue().stream()
                    .filter((b) -> config.blockCategories.stream().filter((f) -> f.validate(b)).findFirst().map((f) -> !f.isHidden()).orElse(false))
                    .toList();
            LootTable lootTable = lootTables.remove(location);

            if (!blocks.isEmpty()) {
                List<ILootModifier<?>> lootModifiers = Stream.concat(Stream.concat(
                        blockLootModifiers.stream().filter((m) -> blocks.stream().anyMatch((b) -> predicateModifier(m, b))),
                        lootTableLootModifiers.stream().filter((m) -> predicateModifier(m, location))
                ), unboundedLootModifiers.stream()).toList();
                LootPage page = new LootPage(location, LootContextParamSets.BLOCK, blocks, Collections.emptyList(), Collections::emptyList);

                pages.add(new PendingPage(PageKind.BLOCK, page, lootTable, lootModifiers));
            }
        }
    }

    private static boolean isDefaultBlockDrop(AliServerRegistry serverRegistry, AliConfig config, Block block, @Nullable LootTable lootTable) {
        if (lootTable == null || !isIgnoredFunctions(config, NodeUtils.unwrapFunctions(serverRegistry, lootTable.modifier))) {
            return false;
        }

        // mods inject entry-less pools into every block table, keeping them here would match no table at all
        List<LootPool> pools = lootTable.pools.stream().filter((p) -> !p.entries.isEmpty()).toList();

        if (pools.size() != 1) {
            return false;
        }

        LootPool pool = pools.getFirst();

        if (pool.entries.size() != 1 || !isIgnoredFunctions(config, NodeUtils.unwrapFunctions(serverRegistry, pool.modifier)) || !isIgnoredConditions(config, NodeUtils.unwrapConditions(serverRegistry, pool.condition))
                || !isConstant(serverRegistry.convertContextInt(serverRegistry, pool.rolls, new ArrayList<>()), 1) || !isConstant(serverRegistry.convertContextFloat(serverRegistry, pool.bonusRolls, new ArrayList<>()), 0)) {
            return false;
        }

        if (!(pool.entries.getFirst() instanceof LootItem lootItem) || lootItem.item.value() != block.asItem() || !isIgnoredFunctions(config, NodeUtils.unwrapFunctions(serverRegistry, lootItem.modifier))) {
            return false;
        }

        return isIgnoredConditions(config, NodeUtils.unwrapConditions(serverRegistry, lootItem.condition));
    }

    private static boolean isIgnoredFunctions(AliConfig config, List<LootItemFunction> functions) {
        return functions.stream().allMatch((f) -> config.defaultBlockLootFunctions.contains(BuiltInRegistries.LOOT_FUNCTION_TYPE.getKey(f.codec())));
    }

    private static boolean isIgnoredConditions(AliConfig config, List<LootItemCondition> conditions) {
        return conditions.stream().allMatch((c) -> config.defaultBlockLootConditions.contains(BuiltInRegistries.LOOT_CONDITION_TYPE.getKey(c.codec())));
    }

    private static boolean isConstant(NumberExpr expr, float value) {
        return expr instanceof NumberExpr.Const(double value1) && value1 == value;
    }

    private static void collectEntityPages(AliServerRegistry serverRegistry, AliConfig config, ServerLevel level, Map<Identifier, LootTable> lootTables,
                                           Map<Identifier, LootTable> fakeLootTables, List<ILootModifier<?>> entityLootModifiers,
                                           List<ILootModifier<?>> lootTableLootModifiers, List<ILootModifier<?>> unboundedLootModifiers,
                                           boolean hasPageLootModifiers, Set<Identifier> referencedLootTables, List<PendingPage> pages) {
        EntityLootTableResolver resolver = new EntityLootTableResolver(serverRegistry, level, serverRegistry.getEntityLootTables(), referencedLootTables);
        Set<Identifier> candidates = new HashSet<>(lootTables.keySet());
        Set<Identifier> disabledLootTables = new HashSet<>();

        candidates.addAll(fakeLootTables.keySet());

        if (!entityLootModifiers.isEmpty() || hasPageLootModifiers) {
            // a modifier can add drops to an entity whose own loot table does not exist, so those tables have to be
            // considered even though no data references them
            BuiltInRegistries.ENTITY_TYPE.stream()
                    .filter(DefaultAttributes::hasSupplier)
                    .forEach((entityType) -> entityType.getDefaultLootTable().ifPresent((resourceKey) -> candidates.add(resourceKey.identifier())));
        }

        // same grouping as for blocks: all entities sharing a loot table contribute to the single node under its id
        for (EntityLootTableResolver.EntityPage entityPage : resolver.resolveAll(candidates)) {
            Identifier location = entityPage.id();

            List<EntityType<?>> enabledTypes = entityPage.types().stream()
                    .filter((t) -> !config.disabledEntities.contains(BuiltInRegistries.ENTITY_TYPE.getKey(t)))
                    .toList();

            if (enabledTypes.isEmpty()) {
                disabledLootTables.add(location); // remove the table, otherwise it will end up in gameplay category
                continue;
            }

            List<EntityType<?>> entityTypes = enabledTypes.stream()
                    .filter((t) -> config.entityCategories.stream().filter((f) -> f.validate(t)).findFirst().map((f) -> !f.isHidden()).orElse(false))
                    .toList();
            LootTable lootTable = lootTables.remove(location);

            if (!entityTypes.isEmpty()) {
                // the only step that still needs an instance, and only when global loot modifiers exist at all
                Supplier<List<Entity>> samples = Suppliers.memoize(() -> entityTypes.stream().flatMap((t) -> sampleEntities(resolver, t, location).stream()).toList());
                LootPage page = new LootPage(location, LootContextParamSets.ENTITY, Collections.emptyList(), entityTypes, samples);
                List<ILootModifier<?>> lootModifiers = Stream.concat(Stream.concat(
                        entityLootModifiers.stream().filter((m) -> samples.get().stream().anyMatch((e) -> predicateModifier(m, e))),
                        lootTableLootModifiers.stream().filter((m) -> predicateModifier(m, location))
                ), unboundedLootModifiers.stream()).toList();

                pages.add(new PendingPage(PageKind.ENTITY, page, lootTable, lootModifiers, entityPage.reason()));
            }
        }

        lootTables.keySet().removeAll(disabledLootTables);
    }

    private static void writeLootData(AliServerRegistry serverRegistry, RegistryFriendlyByteBuf buf, Map<Identifier, IDataNode> lootNodes) {
        int countIndex = buf.writerIndex();
        int successfulNodes = 0;

        buf.writeInt(lootNodes.size());

        for (Map.Entry<Identifier, IDataNode> entry : lootNodes.entrySet()) {
            int startOfEntry = buf.writerIndex();

            buf.writeIdentifier(entry.getKey());
            buf.writeIdentifier(entry.getValue().getId());

            if (NetworkUtils.writeNodeData(Utils.MOD_ID, serverRegistry, buf, entry.getKey(), entry.getValue())) {
                successfulNodes++;
            } else {
                buf.writerIndex(startOfEntry);
            }
        }

        if (successfulNodes != lootNodes.size()) {
            LOGGER.warn("Only {} of {} node(s) were encoded successfully", successfulNodes, lootNodes.size());

            int endIndex = buf.writerIndex();

            buf.writerIndex(countIndex);
            buf.writeInt(successfulNodes);
            buf.writerIndex(endIndex);
        }

        lootNodes.clear();
    }

    @NotNull
    private static List<Entity> sampleEntities(EntityLootTableResolver resolver, EntityType<?> type, Identifier lootTable) {
        List<Entity> entities = resolver.getEntities(type);
        List<Entity> variants = entities.stream().filter((e) -> e instanceof Mob mob && mob.getLootTable().isPresent() && lootTable.equals(mob.getLootTable().get().identifier())).toList();

        // a table claimed by entityLootTables or a plugin can have an id no instance of the type reports, so testing
        // the modifier against nothing would silently drop it
        return variants.isEmpty() ? entities : variants;
    }

    @NotNull
    private static IDataNode asEntityNode(IDataNode node, Identifier location, List<EntityType<?>> entityTypes, @Nullable SpawnInfo spawnInfo,
                                          @Nullable EntityLootTableResolver.PageReason reason) {
        if (node instanceof LootTableNode lootTableNode) {
            List<EntityLootTableNode.Owner> owners = entityTypes.stream().map((entityType) -> {
                TooltipNode spawnTooltip = spawnInfo != null ? spawnInfo.getEntityTooltip(entityType) : TooltipNode.empty();

                return new EntityLootTableNode.Owner(entityType, infoTooltip(location, reason, spawnTooltip));
            }).toList();

            return new EntityLootTableNode(lootTableNode, owners);
        }

        return node;
    }

    @NotNull
    private static TooltipNode infoTooltip(Identifier location, @Nullable EntityLootTableResolver.PageReason reason, TooltipNode spawnTooltip) {
        if (reason == null) {
            return spawnTooltip;
        }

        return TooltipBuilder.branch((b) -> {
            b.add(TooltipBuilder.keyOnly(switch (reason) {
                case VARIANT -> Lang.Description.VARIANT_LOOT;
                case CONFIGURATION -> Lang.Description.CONFIGURED_LOOT;
                case PLUGIN -> Lang.Description.PLUGIN_LOOT;
            }));
            b.add(TooltipBuilder.value(location).key(Lang.Value.LOOT_TABLE));
            b.add(spawnTooltip);
        }).build();
    }

    private static void addEntitiesWithoutLoot(AliConfig config, SpawnInfo spawnInfo, Map<Identifier, IDataNode> lootNodes) {
        Set<EntityType<?>> shownEntities = lootNodes.values().stream()
                .filter((n) -> n instanceof EntityLootTableNode)
                .flatMap((n) -> ((EntityLootTableNode) n).getOwners().stream())
                .map(EntityLootTableNode.Owner::entityType)
                .collect(Collectors.toSet());
        int addedEntities = 0;

        for (EntityType<?> entityType : spawnInfo.getEntityTypes()) {
            try {
                Identifier location = entityType.getDefaultLootTable().map(ResourceKey::identifier).orElse(null);

                if (location == null || shownEntities.contains(entityType) || lootNodes.containsKey(location) || config.disabledEntities.contains(BuiltInRegistries.ENTITY_TYPE.getKey(entityType))
                        || !config.entityCategories.stream().filter((f) -> f.validate(entityType)).findFirst().map((f) -> !f.isHidden()).orElse(false)) {
                    continue;
                }

                LootTableNode emptyTable = new LootTableNode(Collections.emptyList(), TooltipNode.empty());

                lootNodes.put(location, new EntityLootTableNode(emptyTable, List.of(new EntityLootTableNode.Owner(entityType, spawnInfo.getEntityTooltip(entityType)))));
                addedEntities++;
            } catch (Throwable e) {
                LOGGER.warn("Failed to add spawning entity {} without loot", BuiltInRegistries.ENTITY_TYPE.getKey(entityType), e);
            }
        }

        LOGGER.info("Added {} spawning entities without loot", addedEntities);
    }

    private static void collectGameplayPages(AliConfig config, Map<Identifier, LootTable> lootTables, List<ILootModifier<?>> lootTableLootModifiers,
                                             List<ILootModifier<?>> unboundedLootModifiers, List<PendingPage> pages) {
        for (Map.Entry<Identifier, LootTable> entry : lootTables.entrySet()) {
            Identifier location = entry.getKey();

            if (config.gameplayCategories.stream().filter((f) -> f.validate(location)).findFirst().map((f) -> !f.isHidden()).orElse(false)) {
                LootTable lootTable = entry.getValue();
                List<ILootModifier<?>> lootModifiers = Stream.concat(
                        lootTableLootModifiers.stream().filter((m) -> predicateModifier(m, location)),
                        unboundedLootModifiers.stream()
                ).toList();
                boolean playerTable = EntityTypes.PLAYER.getDefaultLootTable().map(ResourceKey::identifier).filter(location::equals).isPresent();
                List<EntityType<?>> entityTypes = playerTable ? List.of(EntityTypes.PLAYER) : List.of();
                LootPage page = new LootPage(location, lootTable.getParamSet(), Collections.emptyList(), entityTypes, Collections::emptyList);

                pages.add(new PendingPage(PageKind.GAMEPLAY, page, lootTable, lootModifiers));
            }
        }

        lootTables.clear();
    }

    @NotNull
    private static Set<IPageLootModifier> evaluatePages(AliConfig config, List<PendingPage> pages, List<IPageLootModifier> pageLootModifiers) {
        Map<IPageLootModifier, PageMatch.Strength> strengths = new IdentityHashMap<>();

        for (PendingPage pending : pages) {
            for (IPageLootModifier modifier : pageLootModifiers) {
                PageMatch match = testModifier(modifier, pending.page());

                if (match.match() == Match.YES) {
                    pending.boundLootModifiers().add(new MatchedModifier(modifier, match));
                    strengths.merge(modifier, match.strength(), BinaryOperator.maxBy(Comparator.naturalOrder()));
                } else if (match.match() == Match.UNKNOWN && config.showUnboundedGlobalLootModifiers) {
                    pending.unknownLootModifiers().add(new MatchedModifier(modifier, match));
                }
            }
        }

        for (PendingPage pending : pages) {
            pending.boundLootModifiers().removeIf((m) -> m.match().strength() != strengths.get(m.modifier()));
        }

        return strengths.keySet();
    }

    @NotNull
    private static PageMatch testModifier(IPageLootModifier modifier, LootPage page) {
        try {
            return modifier.test(page);
        } catch (Throwable e) {
            LOGGER.warn("Failed to evaluate loot modifier for {}: {}", page.tableId(), e.getMessage(), e);
            return PageMatch.NO;
        }
    }

    @NotNull
    private static Map<Identifier, IDataNode> buildPages(AliServerRegistry serverRegistry, AliConfig config, @Nullable SpawnInfo spawnInfo, List<PendingPage> pages,
                                                               Map<Identifier, LootTable> fakeLootTables, Map<Identifier, List<Block>> blocksByLootTable,
                                                               Map<LootTable, LootModel.Table> models,
                                                               List<IPageLootModifier> pageLootModifiers,
                                                               List<IPageLootModifier> lazyLootModifiers, Set<IPageLootModifier> boundLootModifiers,
                                                               Set<Object> attachedLootModifiers) {
        Map<Identifier, IDataNode> lootNodes = new HashMap<>();
        Map<IPageLootModifier, Integer> modifierOrder = new IdentityHashMap<>();
        Map<IPageLootModifier, PageMatch.Strength> strengths = new IdentityHashMap<>();
        int defaultDropLootTables = 0;
        int itemlessPages = 0;

        for (int i = 0; i < pageLootModifiers.size(); i++) {
            modifierOrder.put(pageLootModifiers.get(i), i);
        }

        for (PendingPage pending : pages) {
            LootPage page = pending.page();
            Identifier location = page.tableId();

            TooltipContext.set(location);
            serverRegistry.setCurrentBlock(getOnlyBlock(blocksByLootTable, location));

            try {
                PageTable table = new PageTable(serverRegistry, pending.lootTable(), location, fakeLootTables, models);
                List<Candidate> lootModifiers = filterByItems(getCandidates(pending, boundLootModifiers), table, attachedLootModifiers);

                if (pending.lootTable() == null && (!lootModifiers.isEmpty() || !lazyLootModifiers.isEmpty()) && !fakeLootTables.containsKey(location)
                        && lootModifiers.stream().noneMatch(AbstractServer::addsItems)) {
                    itemlessPages++;
                    continue;
                }

                if (pending.kind() == PageKind.BLOCK && config.hideDefaultBlockLoot && lootModifiers.stream().allMatch(AbstractServer::isAutoDetected) && !fakeLootTables.containsKey(location)
                        && page.blocks().stream().anyMatch((b) -> isDefaultBlockDrop(serverRegistry, config, b, pending.lootTable()))) {
                    defaultDropLootTables++;
                    continue;
                }

                if (!lazyLootModifiers.isEmpty()) {
                    lootModifiers = addLazyCandidates(pages, pending, lazyLootModifiers, modifierOrder, strengths, lootModifiers, table, attachedLootModifiers);
                }

                IDataNode node = parseNode(serverRegistry, lootModifiers, table);

                if (node != null) {
                    lootNodes.put(location, pending.kind() == PageKind.ENTITY ? asEntityNode(node, location, page.entityTypes(), spawnInfo, pending.reason()) : node);
                } else if (pending.kind() == PageKind.BLOCK && page.blocks().stream().noneMatch((b) -> b.getLootTable().isEmpty())) {
                    // noLootTable() blocks are keyed by themselves and have no table by definition
                    LOGGER.debug("Missing block loot table for {}", location);
                } else if (pending.kind() == PageKind.ENTITY) {
                    LOGGER.debug("Missing entity loot table for {}", location);
                }
            } catch (Throwable e) {
                LOGGER.warn("Failed to parse {} loot table {} with error {}", pending.kind().name().toLowerCase(Locale.ROOT), location, e.getMessage(), e);
            } finally {
                serverRegistry.clearCurrentBlock();
                TooltipContext.clear();
            }
        }

        if (defaultDropLootTables > 0) {
            LOGGER.info("Skipped {} block loot tables dropping only the block itself", defaultDropLootTables);
        }

        if (itemlessPages > 0) {
            LOGGER.info("Skipped {} pages without a loot table that no loot modifier adds items to", itemlessPages);
        }

        return lootNodes;
    }

    @NotNull
    private static List<Candidate> addLazyCandidates(List<PendingPage> pages, PendingPage pending, List<IPageLootModifier> lazyLootModifiers,
                                                     Map<IPageLootModifier, Integer> modifierOrder, Map<IPageLootModifier, PageMatch.Strength> strengths,
                                                     List<Candidate> candidates, PageTable table, Set<Object> attachedLootModifiers) {
        List<Candidate> lazyCandidates = new ArrayList<>();

        for (IPageLootModifier modifier : lazyLootModifiers) {
            PageMatch match = testModifier(modifier, pending.page());

            if (match.match() == Match.YES && (match.strength() == PageMatch.Strength.STRONG || match.strength() == getStrength(pages, modifier, strengths))) {
                addCandidate(lazyCandidates, modifier, () -> modifier.getModifications(pending.page(), match), false);
            }
        }

        if (lazyCandidates.isEmpty()) {
            return candidates;
        }

        List<Candidate> merged = new ArrayList<>(candidates);

        merged.addAll(filterByItems(lazyCandidates, table, attachedLootModifiers));
        merged.sort(Comparator.comparingInt((c) -> c.source() instanceof IPageLootModifier modifier ? 1 + modifierOrder.get(modifier) : 0));
        return merged;
    }

    @NotNull
    private static PageMatch.Strength getStrength(List<PendingPage> pages, IPageLootModifier modifier, Map<IPageLootModifier, PageMatch.Strength> strengths) {
        return strengths.computeIfAbsent(modifier, (m) -> {
            PageMatch.Strength strongest = PageMatch.Strength.CONSTANT;

            for (PendingPage pending : pages) {
                PageMatch match = testModifier(m, pending.page());

                if (match.match() == Match.YES && match.strength().compareTo(strongest) > 0) {
                    strongest = match.strength();

                    if (strongest == PageMatch.Strength.STRONG) {
                        break;
                    }
                }
            }

            return strongest;
        });
    }

    @Nullable
    private static IDataNode parseNode(AliServerRegistry serverRegistry, List<Candidate> lootModifiers, PageTable table) {
        List<Modification> modifications = lootModifiers.stream().flatMap((m) -> m.modifications().stream()).toList();
        IDataNode node;

        if (table.lootTable() != null && modifications.isEmpty()) {
            node = table.getPlainNode();
        } else if (table.lootTable() != null) {
            node = serverRegistry.parseTable(table.getModel(), modifications);
        } else if (!lootModifiers.isEmpty()) {
            node = serverRegistry.parseTable(modifications);
        } else {
            LootTable fakeLootTable = table.fakeLootTables().get(table.location());

            return fakeLootTable != null ? serverRegistry.parseTable(table.model(fakeLootTable), List.of()) : null;
        }

        if (node instanceof LootTableNode lootTableNode) {
            table.getFakePools().forEach(lootTableNode::addChildren);
        }

        return node;
    }

    private static void logUnregisteredTraders(AliServerRegistry serverRegistry, AliConfig config) {
        long startTime = System.currentTimeMillis();
        Set<EntityType<?>> registered = serverRegistry.getTrades().values().stream()
                .map(AliServerRegistry.Trades::entityType)
                .collect(Collectors.toSet());
        TraderDetector detector = new TraderDetector(serverRegistry, serverRegistry.getServerLevel());

        detector.findTraders((type) -> !registered.contains(type)).forEach((type, entityClass) ->
                LOGGER.warn("Unregistered trading entity {} ({})", BuiltInRegistries.ENTITY_TYPE.getKey(type), entityClass.getName()));

        if (config.logMoreStatistics) {
            LOGGER.info("Detecting unregistered trading entities took {}ms, {} entity types had to be created", System.currentTimeMillis() - startTime, detector.getCreatedTypes());
        }
    }

    @NotNull
    private static Map<Identifier, IDataNode> processTrades(AliServerRegistry serverRegistry, AliConfig config) {
        Map<Identifier, IDataNode> nodes = new HashMap<>();

        for (Map.Entry<Identifier, AliServerRegistry.Trades> entry : serverRegistry.getTrades().entrySet()) {
            processTrade(config, nodes, entry.getKey(), () -> serverRegistry.parseTrade(entry.getKey(), entry.getValue()));
        }

        return nodes;
    }

    private static boolean isTradeShown(AliConfig config, Identifier location) {
        return config.tradeCategories.stream().filter((f) -> f.validate(location)).findFirst().map((f) -> !f.isHidden()).orElse(false);
    }

    private static void processTrade(AliConfig config, Map<Identifier, IDataNode> nodes, Identifier location, Supplier<TradeNode> parser) {
        TooltipContext.set(location);

        if (isTradeShown(config, location)) {
            try {
                TradeNode tradeNode = parser.get();

                if (!tradeNode.nodes().isEmpty()) {
                    nodes.put(location, tradeNode);
                } else {
                    LOGGER.warn("No trades defined for {}", location);
                }
            } catch (Throwable e) {
                LOGGER.warn("Failed to parse trade for {} with error {}", location, e.getMessage(), e);
            }
        }

        TooltipContext.clear();
    }

    private static <T> boolean predicateModifier(ILootModifier<?> modifier, T value) {
        try {
            //noinspection unchecked
            return ((ILootModifier<T>) modifier).predicate(value);
        } catch (Throwable e) {
            LOGGER.warn("Failed to evaluate loot modifier predicate for {}: {}", value, e.getMessage(), e);
            return false;
        }
    }

    @NotNull
    private static List<Candidate> getCandidates(PendingPage pending, Set<IPageLootModifier> boundLootModifiers) {
        List<Candidate> candidates = new ArrayList<>();

        pending.lootModifiers().forEach((m) -> addCandidate(candidates, m, m::getModifications, m.getType() == ILootModifier.IType.UNBOUNDED));
        pending.boundLootModifiers().forEach((m) -> addCandidate(candidates, m.modifier(), () -> m.modifier().getModifications(pending.page(), m.match()), false));
        pending.unknownLootModifiers().stream()
                .filter((m) -> !boundLootModifiers.contains(m.modifier()))
                .forEach((m) -> addCandidate(candidates, m.modifier(), () -> m.modifier().getModifications(pending.page(), m.match()), true));
        return candidates;
    }

    private static void addCandidate(List<Candidate> candidates, Object source, Supplier<List<Modification>> modifications, boolean unbounded) {
        try {
            candidates.add(new Candidate(source, modifications.get(), unbounded));
        } catch (Throwable e) {
            LOGGER.warn("Failed to get loot modifier modifications: {}", e.getMessage(), e);
        }
    }

    @NotNull
    private static List<Candidate> filterByItems(List<Candidate> candidates, PageTable table, Set<Object> attachedLootModifiers) {
        if (candidates.isEmpty()) {
            return candidates;
        }

        List<ItemStack> items = table.getItems();
        List<Candidate> matched = candidates.stream().filter((c) -> matchesItems(c, items)).toList();

        matched.forEach((c) -> attachedLootModifiers.add(c.source()));
        return matched;
    }

    private static boolean isAutoDetected(Candidate candidate) {
        return candidate.source() instanceof IPageLootModifier modifier && modifier.isAutoDetected();
    }

    private static boolean addsItems(Candidate candidate) {
        return candidate.modifications().stream().anyMatch((m) -> m instanceof Modification.Add add && hasItems(add.content()));
    }

    private static boolean hasItems(LootModel.Table table) {
        return table.pools().stream().anyMatch((pool) -> pool.entries().stream().anyMatch(AbstractServer::hasItems));
    }

    private static boolean hasItems(LootModel entry) {
        if (entry instanceof LootModel.Leaf leaf) {
            return leaf.item() != null && !NodeUtils.resolveItems(leaf.item()).isEmpty();
        } else if (entry instanceof LootModel.Composite composite) {
            return composite.children().stream().anyMatch(AbstractServer::hasItems);
        }

        return hasItems(((LootModel.SubTable) entry).table());
    }

    private static boolean matchesItems(Candidate candidate, List<ItemStack> items) {
        if (items.isEmpty()) {
            return !candidate.unbounded();
        }

        try {
            return items.stream().anyMatch((i) -> candidate.modifications().stream().anyMatch((m) -> m.target().test(i)));
        } catch (Throwable e) {
            LOGGER.warn("Failed to evaluate loot modifier target: {}", e.getMessage(), e);
            return !candidate.unbounded();
        }
    }

    @Unmodifiable
    @NotNull
    private static List<ItemStack> collectItems(IDataNode node) {
        List<ItemStack> itemStacks = new ArrayList<>();

        if (node instanceof ListNode listNode) {
            for (IDataNode n : listNode.nodes()) {
                itemStacks.addAll(collectItems(n));
            }
        } else if (node instanceof IItemNode itemNode) {
            itemStacks.addAll(itemNode.getItems());
        }

        return itemStacks.stream().filter((f) -> !f.isEmpty()).toList();
    }

    @NotNull
    private static Set<Identifier> collectReferencedLootTables(AliServerRegistry serverRegistry, Map<Identifier, LootTable> lootTables,
                                                                    Map<Identifier, LootTable> fakeLootTables, Map<Identifier, List<Block>> blocksByLootTable,
                                                                    Map<LootTable, LootModel.Table> models) {
        Set<Identifier> referenced = new HashSet<>(serverRegistry.getLootTableReferences());

        Stream.concat(lootTables.entrySet().stream(), fakeLootTables.entrySet().stream()).forEach((entry) -> {
            TooltipContext.set(entry.getKey());
            serverRegistry.setCurrentBlock(getOnlyBlock(blocksByLootTable, entry.getKey()));
            collectReferences(models.computeIfAbsent(entry.getValue(), (t) -> NodeUtils.getTableModel(serverRegistry, t, List.of(), List.of())), referenced);
            serverRegistry.clearCurrentBlock();
            TooltipContext.clear();
        });

        return referenced;
    }

    private static void collectReferences(LootModel.Table table, Set<Identifier> referenced) {
        table.pools().forEach((pool) -> pool.entries().forEach((entry) -> collectReferences(entry, referenced)));
    }

    private static void collectReferences(LootModel entry, Set<Identifier> referenced) {
        if (entry instanceof LootModel.SubTable subTable) {
            if (subTable.id() != null) {
                referenced.add(subTable.id());
            }

            collectReferences(subTable.table(), referenced);
        } else if (entry instanceof LootModel.Composite composite) {
            composite.children().forEach((child) -> collectReferences(child, referenced));
        }
    }

    private static List<IDataNode> getFakeLootPools(PageTable table) {
        LootTable fakeLootTable = table.fakeLootTables().get(table.location());

        if (fakeLootTable != null) {
            IDataNode fakeNode = table.serverRegistry.parseTable(table.model(fakeLootTable), List.of());

            if (fakeNode instanceof LootTableNode fakeLootTableNode) {
                return fakeLootTableNode.nodes();
            }
        }

        return Collections.emptyList();
    }

    private enum PageKind {
        BLOCK,
        ENTITY,
        GAMEPLAY,
    }

    private record PendingPage(PageKind kind, LootPage page, @Nullable LootTable lootTable, List<ILootModifier<?>> lootModifiers,
                               @Nullable EntityLootTableResolver.PageReason reason, List<MatchedModifier> boundLootModifiers,
                               List<MatchedModifier> unknownLootModifiers) {
        private PendingPage(PageKind kind, LootPage page, @Nullable LootTable lootTable, List<ILootModifier<?>> lootModifiers) {
            this(kind, page, lootTable, lootModifiers, null);
        }

        private PendingPage(PageKind kind, LootPage page, @Nullable LootTable lootTable, List<ILootModifier<?>> lootModifiers,
                            @Nullable EntityLootTableResolver.PageReason reason) {
            this(kind, page, lootTable, lootModifiers, reason, new ArrayList<>(), new ArrayList<>());
        }
    }

    private record Candidate(Object source, List<Modification> modifications, boolean unbounded) {}

    private record MatchedModifier(IPageLootModifier modifier, PageMatch match) {}

    private static final class PageTable {
        private final AliServerRegistry serverRegistry;
        @Nullable
        private final LootTable lootTable;
        private final Identifier location;
        private final Map<Identifier, LootTable> fakeLootTables;
        private final Map<LootTable, LootModel.Table> models;
        @Nullable
        private LootTableNode plainNode;
        @Nullable
        private List<IDataNode> fakePools;
        @Nullable
        private List<ItemStack> items;

        private PageTable(AliServerRegistry serverRegistry, @Nullable LootTable lootTable, Identifier location, Map<Identifier, LootTable> fakeLootTables,
                          Map<LootTable, LootModel.Table> models) {
            this.serverRegistry = serverRegistry;
            this.lootTable = lootTable;
            this.location = location;
            this.fakeLootTables = fakeLootTables;
            this.models = models;
        }

        @Nullable
        private LootTable lootTable() {
            return lootTable;
        }

        private Identifier location() {
            return location;
        }

        private Map<Identifier, LootTable> fakeLootTables() {
            return fakeLootTables;
        }

        @NotNull
        private LootModel.Table getModel() {
            return model(Objects.requireNonNull(lootTable));
        }

        @NotNull
        private LootModel.Table model(LootTable table) {
            return models.computeIfAbsent(table, (t) -> NodeUtils.getTableModel(serverRegistry, t, List.of(), List.of()));
        }

        @NotNull
        private LootTableNode getPlainNode() {
            if (plainNode == null) {
                plainNode = (LootTableNode) serverRegistry.parseTable(getModel(), List.of());
            }

            return plainNode;
        }

        @NotNull
        private List<IDataNode> getFakePools() {
            if (fakePools == null) {
                fakePools = getFakeLootPools(this);
            }

            return fakePools;
        }

        @NotNull
        private List<ItemStack> getItems() {
            if (items == null) {
                items = new ArrayList<>();

                try {
                    if (lootTable != null) {
                        items.addAll(collectItems(getPlainNode()));
                    }

                    getFakePools().forEach((node) -> items.addAll(collectItems(node)));
                } catch (Throwable e) {
                    LOGGER.warn("Failed to collect items of loot table {} with error {}", location, e.getMessage(), e);
                }
            }

            return items;
        }
    }
}
