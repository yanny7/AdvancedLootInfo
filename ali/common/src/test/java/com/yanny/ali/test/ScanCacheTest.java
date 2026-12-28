package com.yanny.ali.test;

import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.ListNode;
import com.yanny.ali.manager.AliServerRegistry;
import com.yanny.ali.manager.PluginManager;
import com.yanny.ali.plugin.Plugin;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.ScanCache;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import net.minecraft.advancements.predicates.StatePropertiesPredicate;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.entries.NestedLootTable;
import net.minecraft.world.level.storage.loot.entries.UniformContainerBase;
import net.minecraft.world.level.storage.loot.predicates.MatchBlock;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.yanny.aci.test.utils.TestUtils.assertTooltip;
import static com.yanny.ali.test.TooltipTestSuite.LOOKUP;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class ScanCacheTest {
    private static final Identifier FIRST = Identifier.fromNamespaceAndPath("ali_test", "first");
    private static final Identifier SECOND = Identifier.fromNamespaceAndPath("ali_test", "second");

    private AliServerRegistry registry;

    @BeforeEach
    public void setUpRegistry() {
        PluginManager manager = PluginManager.getInstance();

        registry = new AliServerRegistry(manager.commonRegistry, manager.serverRegistry.getServerLevel());
        new Plugin().registerServer(registry);
        ScanCache.clear();
    }

    @AfterEach
    public void clearCache() {
        ScanCache.clear();
    }

    @Test
    public void sharedTableIsRenderedForEachBlock() {
        registry.addLootTable(FIRST, table(LootItem.lootTableItem(Items.WHEAT).when(MatchBlock.blockMatches(LOOKUP.lookupOrThrow(Registries.BLOCK), Blocks.WHEAT,
                StatePropertiesPredicate.Builder.properties().hasProperty(CropBlock.AGE, CropBlock.MAX_AGE)))));

        LootTable page = table(reference(FIRST));

        assertBlockShown(page, null);
        assertBlockLeftOut(page, Blocks.WHEAT);
        assertBlockShown(page, Blocks.CARROTS);
        assertBlockShown(page, null);
    }

    @Test
    public void tableReferencedTwiceKeepsBothChances() {
        registry.addLootTable(FIRST, table(LootItem.lootTableItem(Items.DIAMOND)));

        List<ItemNode> items = items(table(
                reference(FIRST).setWeight(1),
                reference(FIRST).setWeight(3)
        ));

        assertEquals(2, items.size());
        assertEquals(0.25f, items.getFirst().getChance(), 1e-6);
        assertEquals(0.75f, items.get(1).getChance(), 1e-6);
    }

    @Test
    public void recursiveTablesDoNotDependOnThePageShownBefore() {
        LootTable first = table(LootItem.lootTableItem(Items.STONE), reference(SECOND));
        LootTable second = table(LootItem.lootTableItem(Items.DIRT), reference(FIRST));

        registry.addLootTable(FIRST, first);
        registry.addLootTable(SECOND, second);

        assertItems(first, Items.STONE, Items.DIRT, Items.STONE);
        assertItems(second, Items.DIRT, Items.STONE, Items.DIRT);
    }

    private void assertBlockShown(LootTable page, @Nullable Block block) {
        assertTooltip(itemOnPage(page, block).getTooltip(), List.of(
                "Count: 1",
                "----- Predicates -----",
                "Match Block:",
                "  -> Block: minecraft:wheat",
                "  -> Properties: age: 7"
        ));
    }

    private void assertBlockLeftOut(LootTable page, Block block) {
        assertTooltip(itemOnPage(page, block).getTooltip(), List.of(
                "Count: 1",
                "----- Predicates -----",
                "Match Block:",
                "  -> Properties: age: 7"
        ));
    }

    private void assertItems(LootTable page, Item... expected) {
        assertEquals(List.of(expected), items(page).stream().map((n) -> n.getItem().left().orElseThrow().getItem()).toList());
    }

    @NotNull
    private ItemNode itemOnPage(LootTable page, @Nullable Block block) {
        registry.setCurrentBlock(block);

        List<ItemNode> items = items(page);

        assertEquals(1, items.size());
        return items.getFirst();
    }

    @NotNull
    private List<ItemNode> items(LootTable page) {
        List<ItemNode> items = new ArrayList<>();

        collect(NodeUtils.getLootTableNode(registry, page, List.of(), List.of()), items);
        return items;
    }

    private static void collect(IDataNode node, List<ItemNode> items) {
        if (node instanceof ItemNode item) {
            items.add(item);
        }
        if (node instanceof ListNode list) {
            list.nodes().forEach((n) -> collect(n, items));
        }
    }

    @NotNull
    private static UniformContainerBase.Builder<?> reference(Identifier table) {
        return NestedLootTable.lootTableReference(Holder.Reference.createStandAlone(LOOKUP.lookupOrThrow(Registries.LOOT_TABLE), ResourceKey.create(Registries.LOOT_TABLE, table)));
    }

    @NotNull
    private static LootTable table(LootPoolEntryContainer.Builder<?>... entries) {
        LootPool.Builder pool = LootPool.lootPool();

        for (LootPoolEntryContainer.Builder<?> entry : entries) {
            pool.add(entry);
        }

        return LootTable.lootTable().withPool(pool).build();
    }
}
