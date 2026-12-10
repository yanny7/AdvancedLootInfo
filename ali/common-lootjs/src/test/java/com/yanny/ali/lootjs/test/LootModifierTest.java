package com.yanny.ali.lootjs.test;

import com.almostreliable.lootjs.core.entry.ItemLootEntry;
import com.almostreliable.lootjs.core.entry.LootEntry;
import com.almostreliable.lootjs.core.filters.ItemFilter;
import com.almostreliable.lootjs.loot.modifier.LootAction;
import com.almostreliable.lootjs.loot.modifier.LootModifier;
import com.almostreliable.lootjs.loot.modifier.handler.*;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.number.NumberFormatter;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IItemNode;
import com.yanny.ali.api.ILootModifier;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.ListNode;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.Modification;
import com.yanny.ali.lootjs.AbstractLootModifier;
import com.yanny.ali.lootjs.node.ItemStackNode;
import com.yanny.ali.plugin.client.TooltipUtils;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.AlternativesNode;
import com.yanny.ali.plugin.common.nodes.GroupNode;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.common.nodes.LootPoolNode;
import com.yanny.ali.plugin.common.nodes.LootTableNode;
import com.yanny.ali.plugin.common.nodes.ModifiedNode;
import com.yanny.ali.plugin.common.nodes.SequenceNode;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.AlternativesEntry;
import net.minecraft.world.level.storage.loot.entries.EntryGroup;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.entries.SequentialEntry;
import net.minecraft.world.level.storage.loot.entries.TagEntry;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static com.yanny.aci.test.utils.TestUtils.assertTooltip;
import static com.yanny.ali.test.TooltipTestSuite.UTILS;

public class LootModifierTest {
    private static final LootChance CERTAIN = LootChance.of(LootCount.of(NumberExpr.constant(1)));

    @Test
    public void testUnknownActionIsSkipped() {
        Assertions.assertTrue(modifications(List.of(), List.of(), Mockito.mock(LootAction.class)).isEmpty());
    }

    @Test
    public void testAddLootActionBecomesOneModificationPerEntry() {
        List<Modification> modifications = modifications(List.of(), List.of(), new AddLootAction(
                itemEntry(Items.DIAMOND),
                itemEntry(Items.EMERALD)
        ));

        Assertions.assertEquals(2, modifications.size());
        Assertions.assertEquals(ItemNode.ID, node(modifications, 0).getId());
        Assertions.assertEquals(ItemNode.ID, node(modifications, 1).getId());
        Assertions.assertTrue(modifications.getFirst().target().test(new ItemStack(Items.STICK)));
    }

    @Test
    public void testAddLootActionWithVanillaGroupAddsEveryChild() {
        LootEntry group = new LootEntry.Unknown(EntryGroup.list(LootItem.lootTableItem(Items.EMERALD), LootItem.lootTableItem(Items.DIAMOND).setWeight(3)).build());
        IDataNode node = node(modifications(List.of(), List.of(), new AddLootAction(group)), 0);

        Assertions.assertEquals(GroupNode.ID, node.getId());
        Assertions.assertEquals(1F, child(node, 0).getChance());
        Assertions.assertEquals(1F, child(node, 1).getChance());
    }

    @Test
    public void testAddLootActionWithSequenceAddsEveryPassingChild() {
        LootEntry sequence = new LootEntry.Unknown(SequentialEntry.sequential(
                LootItem.lootTableItem(Items.APPLE).setWeight(5).when(LootItemRandomChanceCondition.randomChance(0.5F)),
                LootItem.lootTableItem(Items.STICK)
        ).build());
        IDataNode node = node(modifications(List.of(), List.of(), new AddLootAction(sequence)), 0);

        Assertions.assertEquals(SequenceNode.ID, node.getId());
        Assertions.assertEquals(0.5F, child(node, 0).getChance());
        Assertions.assertEquals(0.5F, child(node, 1).getChance());
    }

    @Test
    public void testAddLootActionWithAlternativesAddsFirstPassingChild() {
        LootEntry alternatives = new LootEntry.Unknown(AlternativesEntry.alternatives(
                LootItem.lootTableItem(Items.APPLE).when(LootItemRandomChanceCondition.randomChance(0.25F)),
                LootItem.lootTableItem(Items.STICK)
        ).build());
        IDataNode node = node(modifications(List.of(), List.of(), new AddLootAction(alternatives)), 0);

        Assertions.assertEquals(AlternativesNode.ID, node.getId());
        Assertions.assertEquals(0.25F, child(node, 0).getChance());
        Assertions.assertEquals(0.75F, child(node, 1).getChance());
    }

    @Test
    public void testAddLootActionWithExpandedTagAddsEveryItem() {
        IDataNode node = node(modifications(List.of(), List.of(), new AddLootAction(new LootEntry.Unknown(TagEntry.expandTag(ItemTags.PLANKS).build()))), 0);

        Assertions.assertEquals(1F, node.getChance());
        assertTooltip(node.getTooltip(), List.of(
                "Chance: 100%",
                "Chance per item: 100%",
                "Count: 1"
        ));
    }

    @Test
    public void testLootPoolActionBecomesAddModification() {
        List<Modification> modifications = modifications(List.of(), List.of(), new LootPoolAction(
                LootPool.lootPool().add(LootItem.lootTableItem(Items.DIAMOND)).build()
        ));

        Assertions.assertEquals(LootPoolNode.ID, node(modifications, 0).getId());
    }

    @Test
    public void testModifierConditionsAndFunctionsApplyToAddedEntries() {
        List<Modification> modifications = modifications(
                List.of(LootItemRandomChanceCondition.randomChance(0.25F).build()),
                List.of(SetItemCountFunction.setCount(ConstantValue.exactly(3)).build()),
                new AddLootAction(itemEntry(Items.DIAMOND))
        );

        assertTooltip(node(modifications, 0).getTooltip(), List.of(
                "Chance: 25%",
                "Count: 3",
                "Average: 0.75",
                "----- Predicates -----",
                "Random Chance:",
                "  -> Chance: 0.25",
                "----- Modifiers -----",
                "Set Count:",
                "  -> Count: 3",
                "  -> Add: False"
        ));
    }

    @Test
    public void testCustomPlayerActionBecomesFunctionOnAddedEntries() {
        List<Modification> modifications = modifications(List.of(), List.of(),
                new CustomPlayerAction((player) -> {}),
                new AddLootAction(itemEntry(Items.DIAMOND))
        );

        Assertions.assertEquals(1, modifications.size());
        assertTooltip(node(modifications, 0).getTooltip(), List.of(
                "Count: 1",
                "----- Modifiers -----",
                "Player Action:",
                "  -> Detail Not Available"
        ));
    }

    @Test
    public void testCustomPlayerActionAppliesToEarlierActionsToo() {
        List<Modification> modifications = modifications(List.of(), List.of(),
                new AddLootAction(itemEntry(Items.DIAMOND)),
                new CustomPlayerAction((player) -> {})
        );

        assertTooltip(node(modifications, 0).getTooltip(), List.of(
                "Count: 1",
                "----- Modifiers -----",
                "Player Action:",
                "  -> Detail Not Available"
        ));
    }

    @Test
    public void testRemoveActionWithoutConditionsRemovesItem() {
        LootTableNode node = apply(diamondTable(), modifications(List.of(), List.of(), removeLootAction()));

        Assertions.assertTrue(node.nodes().isEmpty());
    }

    @Test
    public void testRemoveActionKeepsAddedItems() {
        LootTableNode node = apply(diamondTable(), modifications(List.of(), List.of(), new AddLootAction(itemEntry(Items.DIAMOND)), removeLootAction()));

        Assertions.assertEquals(List.of(ItemNode.ID), node.nodes().stream().map(IDataNode::getId).toList());
    }

    @Test
    public void testRemoveActionWithConditionsLowersChance() {
        LootTableNode node = apply(diamondTable(), modifications(List.of(LootItemRandomChanceCondition.randomChance(0.25F).build()), List.of(), removeLootAction()));

        assertTooltip(child(node.nodes().getFirst(), 0).getTooltip(), List.of(
                "Chance: 75%",
                "Count: 1"
        ));
    }

    @Test
    public void testReplaceActionPreservedCountWinsOverEntryCountFunction() {
        ItemStackNode result = (ItemStackNode) replace(List.of(), itemEntry(Items.EMERALD, 7), true).factory().create(itemNode(3), CERTAIN);

        Assertions.assertEquals("3", slot(result));
        assertTooltip(result.getTooltip(), List.of(
                "Count: 3",
                "----- Modifiers -----",
                "Set Count:",
                "  -> Count: 7",
                "  -> Add: False"
        ));
    }

    @Test
    public void testReplaceActionUsesEntryCount() {
        IDataNode result = replace(List.of(), itemEntry(Items.EMERALD, 7), false).factory().create(itemNode(3), CERTAIN);

        Assertions.assertEquals("7", slot((ItemStackNode) result));
    }

    @Test
    public void testReplaceActionPreservesReplacedCount() {
        IDataNode result = replace(List.of(), itemEntry(Items.EMERALD, 7), true).factory().create(itemNode(3), CERTAIN);

        Assertions.assertEquals("3", slot((ItemStackNode) result));
    }

    @Test
    public void testReplaceActionShowsPreservedComponents() {
        ItemStackNode result = (ItemStackNode) replace(List.of(), itemEntry(Items.EMERALD), false, new DataComponentType<?>[]{
                DataComponents.ENCHANTMENTS,
                DataComponents.DAMAGE
        }).factory().create(itemNode(3), CERTAIN);

        assertTooltip(result.getTooltip(), List.of(
                "Count: 1",
                "----- Modifiers -----",
                "Preserve Components:",
                "  -> minecraft:enchantments",
                "  -> minecraft:damage"
        ));
    }

    @Test
    public void testReplaceActionWithConditionsSplitsChance() {
        LootTableNode node = apply(diamondTable(), modifications(List.of(LootItemRandomChanceCondition.randomChance(0.25F).build()), List.of(),
                new ReplaceLootAction(ItemFilter.ANY, itemEntry(Items.EMERALD), false, new DataComponentType<?>[0])));
        ModifiedNode modified = (ModifiedNode) child(node.nodes().getFirst(), 0);

        Assertions.assertEquals(0.25F, child(modified, 0).getChance());
        Assertions.assertEquals(0.75F, child(modified, 1).getChance());
    }

    @Test
    public void testReplaceActionRemovesItemWhenEntryConditionFails() {
        ItemLootEntry emerald = new ItemLootEntry((LootItem) LootItem.lootTableItem(Items.EMERALD).when(LootItemRandomChanceCondition.randomChance(0.5F)).build());
        LootTableNode node = apply(diamondTable(), modifications(List.of(), List.of(),
                new ReplaceLootAction(ItemFilter.ANY, emerald, false, new DataComponentType<?>[0])));
        IDataNode replaced = child(node.nodes().getFirst(), 0);

        Assertions.assertEquals(ItemStackNode.class, replaced.getClass());
        Assertions.assertEquals(0.5F, replaced.getChance());
    }

    @Test
    public void testReplaceActionWithConditionsRemovesItemWhenEntryConditionFails() {
        ItemLootEntry emerald = new ItemLootEntry((LootItem) LootItem.lootTableItem(Items.EMERALD).when(LootItemRandomChanceCondition.randomChance(0.5F)).build());
        LootTableNode node = apply(diamondTable(), modifications(List.of(LootItemRandomChanceCondition.randomChance(0.25F).build()), List.of(),
                new ReplaceLootAction(ItemFilter.ANY, emerald, false, new DataComponentType<?>[0])));
        ModifiedNode modified = (ModifiedNode) child(node.nodes().getFirst(), 0);

        Assertions.assertEquals(0.125F, child(modified, 0).getChance());
        Assertions.assertEquals(0.75F, child(modified, 1).getChance());
    }

    @Test
    public void testModifyActionMarksNodeModifiedAndKeepsCount() {
        Modification.Replace replace = (Modification.Replace) modifications(List.of(), List.of(), new ModifyLootAction(ItemFilter.ANY, (stack) -> stack)).getFirst();
        ItemStackNode result = (ItemStackNode) replace.factory().create(itemNode(3), CERTAIN);

        Assertions.assertTrue(result.isModified());
        Assertions.assertEquals("3", slot(result));
        assertTooltip(result.getTooltip(), List.of(
                "Count: 3",
                "----- Modifiers -----",
                "Modified dynamically!"
        ));
    }

    private static Modification.Replace replace(List<LootItemCondition> conditions, ItemLootEntry entry, boolean preserveCount) {
        return replace(conditions, entry, preserveCount, new DataComponentType<?>[0]);
    }

    private static Modification.Replace replace(List<LootItemCondition> conditions, ItemLootEntry entry, boolean preserveCount, DataComponentType<?>[] preserveComponentTypes) {
        return (Modification.Replace) modifications(conditions, List.of(),
                new ReplaceLootAction(ItemFilter.ANY, entry, preserveCount, preserveComponentTypes)).getFirst();
    }

    private static ItemLootEntry itemEntry(Item item) {
        return new ItemLootEntry((LootItem) LootItem.lootTableItem(item).build());
    }

    private static ItemLootEntry itemEntry(Item item, int count) {
        return new ItemLootEntry((LootItem) LootItem.lootTableItem(item)
                .apply(SetItemCountFunction.setCount(ConstantValue.exactly(count)))
                .build());
    }

    private static RemoveLootAction removeLootAction() {
        return new RemoveLootAction(ItemFilter.ANY);
    }

    private static IDataNode node(List<Modification> modifications, int index) {
        return NodeUtils.getLootTableNode(UTILS, List.of(modifications.get(index))).nodes().getFirst();
    }

    @NotNull
    private static LootTableNode apply(LootTable table, List<Modification> modifications) {
        return NodeUtils.getLootTableNode(UTILS, NodeUtils.getTableModel(UTILS, table, List.of(), List.of()), modifications);
    }

    @NotNull
    private static LootTable diamondTable() {
        return LootTable.lootTable().withPool(LootPool.lootPool().add(LootItem.lootTableItem(Items.DIAMOND))).build();
    }

    private static IDataNode child(IDataNode node, int index) {
        return ((ListNode) node).nodes().get(index);
    }

    private static List<Modification> modifications(List<LootItemCondition> conditions, List<LootItemFunction> functions, LootAction... actions) {
        LootModifier modifier = new LootModifier((context) -> true, ConstantValue.exactly(1), conditions, functions,
                List.of(actions), "test", ItemFilter.ANY, false);

        return new TestLootModifier(UTILS, modifier).getModifications();
    }

    private static ItemNode itemNode(int count, LootItemFunction... functions) {
        return new ItemNode(1.0F, NumberExpr.constant(count), new ItemStack(Items.DIAMOND), TooltipBuilder.empty().build(), List.of(functions), List.of());
    }

    private static class TestLootModifier extends AbstractLootModifier<Identifier> {
        TestLootModifier(IServerUtils utils, LootModifier modifier) {
            super(utils, modifier);
        }

        @Override
        public boolean predicate(Identifier value) {
            return true;
        }

        @NotNull
        @Override
        public ILootModifier.IType<Identifier> getType() {
            return ILootModifier.IType.LOOT_TABLE;
        }
    }

    private static String slot(IItemNode node) {
        return NumberFormatter.slot(TooltipUtils.getSlotCount(node));
    }
}
