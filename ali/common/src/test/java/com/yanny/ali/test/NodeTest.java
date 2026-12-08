package com.yanny.ali.test;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IClientUtils;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.ITradeNode;
import com.yanny.ali.api.ListNode;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.plugin.common.ModelNodeBuilder;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.*;
import com.yanny.ali.plugin.common.trades.EmeraldsForVillagerTypeItemNode;
import com.yanny.ali.plugin.common.trades.TradeUtils;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.IntRange;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.entries.NestedLootTable;
import net.minecraft.world.level.storage.loot.functions.EnchantedCountIncreaseFunction;
import net.minecraft.world.level.storage.loot.functions.LimitCount;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.predicates.BonusLevelTableCondition;
import net.minecraft.world.level.storage.loot.predicates.ExplosionCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemKilledByPlayerCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.UniformGenerator;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.yanny.ali.test.TooltipTestSuite.LOOKUP;
import static com.yanny.ali.test.TooltipTestSuite.UTILS;
import static com.yanny.aci.test.utils.TestUtils.assertTooltip;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

public class NodeTest {
    @Test
    public void testSpiderStringDrop() {
        IDataNode node = NodeUtils.getEntryNode(
                UTILS,
                LootItem.lootTableItem(Items.STRING)
                        .apply(SetItemCountFunction.setCount(UniformGenerator.between(0, 2)))
                        .apply(EnchantedCountIncreaseFunction.lootingMultiplier(LOOKUP, UniformGenerator.between(0, 1)))
                        .build()
        );

        assertTooltip(node.getTooltip(), List.of(
                "Count: 0 to 2",
                "  -> Looting I: 0 to 3  ~1 to 2 (33%)",
                "  -> Looting II: 0 to 4  ~2 (33%)",
                "  -> Looting III: 0 to 5  ~2 to 3 (28%)",
                "Average: 1",
                "  -> Looting I: 1.5",
                "  -> Looting II: 2",
                "  -> Looting III: 2.5",
                "----- Modifiers -----",
                "Set Count:",
                "  -> Count: 0 to 2",
                "  -> Add: False",
                "Enchanted Count Increase:",
                "  -> Enchantment: minecraft:looting",
                "  -> Value: 0 to 1"
        ));
    }

    @Test
    public void testFunctionsApplyFromEntryToTable() {
        LootPool pool = LootPool.lootPool()
                .add(LootItem.lootTableItem(Items.STRING).apply(SetItemCountFunction.setCount(UniformGenerator.between(1, 3))))
                .apply(SetItemCountFunction.setCount(ConstantValue.exactly(2), true))
                .build();
        LootItemFunction tableFunction = LimitCount.limitCount(IntRange.upperBound(2)).build();
        LootPoolNode node = (LootPoolNode) ModelNodeBuilder.build(new LootModel.Table(List.of(NodeUtils.getPoolModel(UTILS, pool, List.of(tableFunction), List.of())), (p) -> p.get(0)));

        Assertions.assertEquals(List.of(SetItemCountFunction.class, SetItemCountFunction.class, LimitCount.class),
                ((ItemNode) node.nodes().get(0)).getFunctions().stream().map(Object::getClass).toList());
        assertTooltip(node.nodes().get(0).getTooltip(), List.of(
                "Count: 2",
                "----- Modifiers -----",
                "Set Count:",
                "  -> Count: 1 to 3",
                "  -> Add: False",
                "Set Count:",
                "  -> Count: 2",
                "  -> Add: True",
                "Limit Count:",
                "  -> Limit: ≤ 2"
        ));
    }

    @Test
    public void testSpiderEyeDrop() {
        IDataNode node = NodeUtils.getEntryNode(
                UTILS,
                LootItem.lootTableItem(Items.SPIDER_EYE)
                        .when(LootItemKilledByPlayerCondition.killedByPlayer())
                        .apply(SetItemCountFunction.setCount(UniformGenerator.between(-1, 1)))
                        .apply(EnchantedCountIncreaseFunction.lootingMultiplier(LOOKUP, UniformGenerator.between(0, 1)))
                        .build()
        );

        assertTooltip(node.getTooltip(), List.of(
                "Count: 0 to 1  ~0 (67%)",
                "  -> Looting I: 0 to 2  ~1 (50%)",
                "  -> Looting II: 0 to 3  ~1 (42%)",
                "  -> Looting III: 0 to 4  ~2 (33%)",
                "Average: 0.33",
                "  -> Looting I: 0.83",
                "  -> Looting II: 1.33",
                "  -> Looting III: 1.83",
                "----- Predicates -----",
                "Killed by player",
                "----- Modifiers -----",
                "Set Count:",
                "  -> Count: −1 to 1",
                "  -> Add: False",
                "Enchanted Count Increase:",
                "  -> Enchantment: minecraft:looting",
                "  -> Value: 0 to 1"
        ));
    }

    @Test
    public void testSaplingDrop() {
        IDataNode node = NodeUtils.getEntryNode(
                UTILS,
                LootItem.lootTableItem(Items.SPRUCE_SAPLING)
                        .when(ExplosionCondition.survivesExplosion())
                        .when(BonusLevelTableCondition.bonusLevelFlatChance(LOOKUP.lookup(Registries.ENCHANTMENT).orElseThrow().get(Enchantments.FORTUNE).orElseThrow(), 0.05f, 0.0625f, 0.083333336f, 0.1f))
                        .build()
        );

        assertTooltip(node.getTooltip(), List.of(
                "Chance: 5%",
                "  -> Fortune I: 6.25%",
                "  -> Fortune II: 8.33%",
                "  -> Fortune III: 10%",
                "Count: 1",
                "----- Predicates -----",
                "Survives Explosion",
                "Table Bonus:",
                "  -> Enchantment: minecraft:fortune",
                "  -> Values: 5%",
                "    -> Fortune I: 6.25%",
                "    -> Fortune II: 8.33%",
                "    -> Fortune III: 10%"
        ));
    }

    @Test
    public void testReferenceToEmptyTableDropsNothing() {
        IDataNode node = NodeUtils.getEntryNode(UTILS, NestedLootTable.lootTableReference(BuiltInLootTables.EMPTY).build());

        Assertions.assertEquals(EmptyNode.ID, node.getId());
    }

    @Test
    public void testReplaceEmptyItems() {
        TooltipNode tooltip = TooltipNode.empty();
        LootTableNode table = table(pool(
                new ItemNode(0.25F, NumberExpr.constant(1), ItemStack.EMPTY, tooltip, List.of(), List.of()),
                new GroupNode(List.of(new ItemNode(1, NumberExpr.constant(1), new ItemStack(Items.AIR), tooltip, List.of(), List.of())), TooltipNode.empty()),
                item(Items.DIAMOND)
        ));

        NodeUtils.replaceEmptyItems(table);

        IDataNode empty = child(table, 0).nodes().getFirst();

        Assertions.assertEquals(List.of(EmptyNode.ID, GroupNode.ID, ItemNode.ID), ids(child(table, 0)));
        Assertions.assertEquals(0.25F, empty.getChance());
        Assertions.assertSame(tooltip, empty.getTooltip());
        Assertions.assertEquals(List.of(EmptyNode.ID), ids(child(child(table, 0), 1)));
    }

    @Test
    public void testBlockTagSurvivesTheRoundTrip() {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));

        new ItemNode(1, NumberExpr.constant(1), BlockTags.WOODEN_DOORS, TooltipNode.empty(), List.of(), List.of()).encode(UTILS, buf);

        TagKey<?> decoded = new ItemNode(mock(IClientUtils.class, RETURNS_DEEP_STUBS), buf).getItem().right().orElseThrow();

        Assertions.assertEquals(BlockTags.WOODEN_DOORS, decoded);
    }

    private static LootTableNode table(IDataNode... children) {
        return new LootTableNode(List.of(children), TooltipNode.empty());
    }

    private static LootPoolNode pool(IDataNode... children) {
        return new LootPoolNode(List.of(children), TooltipNode.empty());
    }

    private static ItemNode item(Item item) {
        return new ItemNode(1, NumberExpr.constant(1), new ItemStack(item), TooltipNode.empty(), List.of(), List.of());
    }

    private static ListNode child(ListNode node, int index) {
        return (ListNode) node.nodes().get(index);
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testVillagerTypeTradesSkipForeignKeys() {
        Map<VillagerType, Item> trades = new HashMap<>();

        BuiltInRegistries.VILLAGER_TYPE.forEach((type) -> trades.put(type, Items.OAK_BOAT));

        VillagerTrades.EmeraldsForVillagerTypeItem listing = new VillagerTrades.EmeraldsForVillagerTypeItem(1, 12, 5, trades);

        ((Map<Object, Item>) (Map<?, ?>) trades).put(ResourceKey.create(Registries.VILLAGER_TYPE, ResourceLocation.fromNamespaceAndPath("ali", "foreign")), Items.APPLE);

        EmeraldsForVillagerTypeItemNode node = new EmeraldsForVillagerTypeItemNode(UTILS, listing, TooltipNode.empty());

        Assertions.assertEquals(BuiltInRegistries.VILLAGER_TYPE.size(), node.nodes().size());
    }

    @Test
    public void testVillagerTypeTradesBuyTheItem() {
        Map<VillagerType, Item> trades = new HashMap<>();

        BuiltInRegistries.VILLAGER_TYPE.forEach((type) -> trades.put(type, Items.OAK_BOAT));

        EmeraldsForVillagerTypeItemNode node = new EmeraldsForVillagerTypeItemNode(UTILS, new VillagerTrades.EmeraldsForVillagerTypeItem(3, 12, 5, trades), TooltipNode.empty());
        ITradeNode trade = (ITradeNode) node.nodes().get(0);

        Assertions.assertEquals(List.of(Items.OAK_BOAT), trade.getInputItems().stream().map(ItemStack::getItem).toList());
        Assertions.assertEquals(List.of(Items.EMERALD), trade.getOutputItems().stream().map(ItemStack::getItem).toList());
    }

    @Test
    public void testEnchantedBookTradeCostsABook() {
        ITradeNode trade = TradeUtils.getNode(UTILS, new VillagerTrades.EnchantBookForEmeralds(1, EnchantmentTags.TRADEABLE), TooltipNode.empty());

        Assertions.assertEquals(List.of(Items.EMERALD, Items.BOOK), trade.getInputItems().stream().map(ItemStack::getItem).toList());
        Assertions.assertEquals(List.of(Items.ENCHANTED_BOOK), trade.getOutputItems().stream().map(ItemStack::getItem).toList());
    }

    @Test
    public void testTwoCostTradesCostEmeraldsFirst() {
        ITradeNode fish = TradeUtils.getNode(UTILS, new VillagerTrades.ItemsAndEmeraldsToItems(Items.COD, 6, 1, Items.COOKED_COD, 6, 16, 1, 0.05F), TooltipNode.empty());
        ITradeNode arrow = TradeUtils.getNode(UTILS, new VillagerTrades.TippedArrowForItemsAndEmeralds(Items.ARROW, 5, Items.TIPPED_ARROW, 5, 2, 12, 30), TooltipNode.empty());

        Assertions.assertEquals(List.of(Items.EMERALD, Items.COD), fish.getInputItems().stream().map(ItemStack::getItem).toList());
        Assertions.assertEquals(List.of(Items.EMERALD, Items.ARROW), arrow.getInputItems().stream().map(ItemStack::getItem).toList());
    }

    private static List<ResourceLocation> ids(ListNode node) {
        return node.nodes().stream().map(IDataNode::getId).toList();
    }
}
