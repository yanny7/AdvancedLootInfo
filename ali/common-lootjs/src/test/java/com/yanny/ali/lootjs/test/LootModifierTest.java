package com.yanny.ali.lootjs.test;

import com.almostreliable.lootjs.core.AbstractLootModification;
import com.almostreliable.lootjs.core.ILootAction;
import com.almostreliable.lootjs.core.ILootHandler;
import com.almostreliable.lootjs.core.LootEntry;
import com.almostreliable.lootjs.loot.action.*;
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
import com.yanny.ali.lootjs.LootModifier;
import com.yanny.ali.lootjs.mixin.*;
import com.yanny.ali.lootjs.node.AddLootNode;
import com.yanny.ali.lootjs.node.GroupLootNode;
import com.yanny.ali.lootjs.node.ItemStackNode;
import com.yanny.ali.lootjs.node.WeightedAddLootNode;
import com.yanny.ali.plugin.client.TooltipUtils;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.common.nodes.LootTableNode;
import com.yanny.ali.plugin.common.nodes.ModifiedNode;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.EntryGroup;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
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
import static com.yanny.ali.lootjs.test.LootJsTestUtils.mock;
import static com.yanny.ali.lootjs.test.LootJsTestUtils.wrap;
import static com.yanny.ali.test.TooltipTestSuite.UTILS;

public class LootModifierTest {
    private static final LootChance CERTAIN = LootChance.of(LootCount.of(NumberExpr.constant(1)));
    private static final LootChance HALF = LootChance.of(LootCount.of(NumberExpr.constant(0.5)));

    @Test
    public void testConditionHandlerAppliesToLaterActions() {
        List<Modification> modifications = modifications(
                addLootAction(itemEntry(Items.EMERALD)),
                wrap(LootItemRandomChanceCondition.randomChance(0.25F).build()),
                addLootAction(itemEntry(Items.DIAMOND))
        );

        assertTooltip(child(node(modifications, 0), 0).getTooltip(), List.of(
                "Count: 1"
        ));
        assertTooltip(child(node(modifications, 1), 0).getTooltip(), List.of(
                "Chance: 25%",
                "Count: 1",
                "----- Predicates -----",
                "Random Chance:",
                "  -> Probability: 0.25"
        ));
    }

    @Test
    public void testFunctionHandlerAppliesToEarlierActions() {
        List<Modification> modifications = modifications(
                addLootAction(itemEntry(Items.EMERALD)),
                setCount(3),
                addLootAction(itemEntry(Items.DIAMOND))
        );

        assertTooltip(child(node(modifications, 0), 0).getTooltip(), List.of(
                "Count: 3",
                "----- Modifiers -----",
                "Set Count:",
                "  -> Count: 3",
                "  -> Add: False"
        ));
        assertTooltip(child(node(modifications, 2), 0).getTooltip(), List.of(
                "Count: 1"
        ));
    }

    @Test
    public void testFunctionHandlerAppliesToReplacedItem() {
        Modification.Replace replace = (Modification.Replace) modifications(
                setCount(5),
                replaceLootAction(itemEntry(Items.EMERALD), false),
                setCount(3)
        ).get(1);

        Assertions.assertEquals("3", slot((IItemNode) replace.factory().create(itemNode(1), CERTAIN)));
    }

    @Test
    public void testGroupConditionHandlerAppliesToLaterEntries() {
        GroupLootNode group = (GroupLootNode) node(modifications(groupedLootAction(
                addLootAction(itemEntry(Items.EMERALD)),
                wrap(LootItemRandomChanceCondition.randomChance(0.25F).build()),
                addLootAction(itemEntry(Items.DIAMOND))
        )), 0);

        assertTooltip(child(child(group, 0), 0).getTooltip(), List.of(
                "Count: 1"
        ));
        assertTooltip(child(child(group, 1), 0).getTooltip(), List.of(
                "Chance: 25%",
                "Count: 1",
                "----- Predicates -----",
                "Random Chance:",
                "  -> Probability: 0.25"
        ));
    }

    @Test
    public void testGroupFunctionHandlerAppliesToEarlierEntriesBeforeOuterOnes() {
        GroupLootNode group = (GroupLootNode) node(modifications(
                setCount(9),
                groupedLootAction(
                        addLootAction(itemEntry(Items.EMERALD)),
                        setCount(2),
                        addLootAction(itemEntry(Items.DIAMOND))
                ),
                setCount(5)
        ), 1);
        IItemNode emerald = (IItemNode) child(child(group, 0), 0);
        IItemNode diamond = (IItemNode) child(child(group, 1), 0);

        Assertions.assertEquals("5", slot(emerald));
        Assertions.assertEquals(2, emerald.getFunctions().size());
        Assertions.assertEquals("5", slot(diamond));
        Assertions.assertEquals(1, diamond.getFunctions().size());
    }

    @Test
    public void testCustomPlayerActionBecomesFunction() {
        List<Modification> modifications = modifications(
                new CustomPlayerAction((player) -> {}),
                addLootAction(itemEntry(Items.DIAMOND))
        );

        assertTooltip(child(node(modifications, 0), 0).getTooltip(), List.of(
                "Count: 1",
                "----- Modifiers -----",
                "Custom Player Modifier:",
                "  -> Detail Not Available"
        ));
    }

    @Test
    public void testUnknownHandlerIsSkipped() {
        Assertions.assertTrue(modifications(Mockito.mock(ILootHandler.class)).isEmpty());
    }

    @Test
    public void testUnknownActionIsSkipped() {
        Assertions.assertTrue(modifications(Mockito.mock(ILootAction.class)).isEmpty());
    }

    @Test
    public void testAddActionsBecomeAddModifications() {
        List<Modification> modifications = modifications(
                addLootAction(itemEntry(Items.DIAMOND)),
                weightedAddLootAction(itemEntry(Items.EMERALD)),
                groupedLootAction(addLootAction(itemEntry(Items.GOLD_INGOT)))
        );

        Assertions.assertEquals(AddLootNode.ID, node(modifications, 0).getId());
        Assertions.assertEquals(WeightedAddLootNode.ID, node(modifications, 1).getId());
        Assertions.assertEquals(GroupLootNode.ID, node(modifications, 2).getId());
        Assertions.assertTrue(modifications.get(0).target().test(new ItemStack(Items.STICK)));
    }

    @Test
    public void testAddActionWithVanillaGroupPicksStacksUniformly() {
        LootEntry group = vanillaEntry(EntryGroup.list(LootItem.lootTableItem(Items.EMERALD), LootItem.lootTableItem(Items.DIAMOND).setWeight(3)).build());
        IDataNode node = child(node(modifications(addLootAction(group)), 0), 0);

        Assertions.assertEquals(0.5F, child(node, 0).getChance());
        Assertions.assertEquals(0.5F, child(node, 1).getChance());
    }

    @Test
    public void testRemoveActionWithoutConditionsRemovesItem() {
        LootTableNode node = apply(diamondTable(), modifications(removeLootAction()));

        Assertions.assertTrue(node.nodes().isEmpty());
    }

    @Test
    public void testRemoveActionKeepsAddedItems() {
        LootTableNode node = apply(diamondTable(), modifications(addLootAction(itemEntry(Items.DIAMOND)), removeLootAction()));

        Assertions.assertEquals(1, node.nodes().size());
        Assertions.assertEquals(AddLootNode.ID, node.nodes().get(0).getId());
    }

    @Test
    public void testRemoveActionWithConditionsLowersChance() {
        LootTableNode node = apply(diamondTable(), modifications(
                wrap(LootItemRandomChanceCondition.randomChance(0.25F).build()),
                removeLootAction()
        ));

        assertTooltip(child(node.nodes().get(0), 0).getTooltip(), List.of(
                "Chance: 75%",
                "Count: 1"
        ));
    }

    @Test
    public void testReplaceActionUsesEntryCount() {
        Modification.Replace replace = (Modification.Replace) modifications(replaceLootAction(itemEntry(new ItemStack(Items.EMERALD, 7)), false)).get(0);

        Assertions.assertEquals("7", slot((ItemStackNode) replace.factory().create(itemNode(3), CERTAIN)));
    }

    @Test
    public void testReplaceActionPreservesReplacedCount() {
        Modification.Replace replace = (Modification.Replace) modifications(replaceLootAction(itemEntry(new ItemStack(Items.EMERALD, 7)), true)).get(0);

        Assertions.assertEquals("3", slot((ItemStackNode) replace.factory().create(itemNode(3), CERTAIN)));
    }

    @Test
    public void testReplaceActionWithVanillaEntryKeepsReplacedChance() {
        Modification.Replace replace = (Modification.Replace) modifications(replaceLootAction(vanillaEntry(LootItem.lootTableItem(Items.EMERALD).setWeight(5).build()), false)).get(0);
        IItemNode result = (IItemNode) replace.factory().create(itemNode(3), HALF);

        Assertions.assertEquals(0.5F, result.getChance(), 1e-6F);
    }

    @Test
    public void testReplaceActionWithVanillaEntryPreservingCountKeepsReplacedChance() {
        Modification.Replace replace = (Modification.Replace) modifications(replaceLootAction(vanillaEntry(LootItem.lootTableItem(Items.EMERALD).setWeight(5).build()), true)).get(0);
        IItemNode result = (IItemNode) replace.factory().create(itemNode(3), HALF);

        Assertions.assertEquals(0.5F, result.getChance(), 1e-6F);
        Assertions.assertEquals("3", slot(result));
    }

    @Test
    public void testReplaceActionLimitsPreservedCountToStackOfReplacement() {
        Modification.Replace replace = (Modification.Replace) modifications(replaceLootAction(itemEntry(Items.ENDER_PEARL), true)).get(0);

        Assertions.assertEquals("16", slot((ItemStackNode) replace.factory().create(itemNode(40), CERTAIN)));
    }

    @Test
    public void testReplaceActionWithConditionsSplitsChance() {
        LootTableNode node = apply(diamondTable(), modifications(
                wrap(LootItemRandomChanceCondition.randomChance(0.25F).build()),
                replaceLootAction(itemEntry(Items.EMERALD), false)
        ));
        ModifiedNode modified = (ModifiedNode) child(node.nodes().get(0), 0);

        Assertions.assertEquals(0.25F, child(modified, 0).getChance());
        Assertions.assertEquals(0.75F, child(modified, 1).getChance());
    }

    @Test
    public void testReplaceActionKeepsOriginalWhenEntryConditionFails() {
        LootEntry emerald = itemEntry(new ItemStack(Items.EMERALD), LootItemRandomChanceCondition.randomChance(0.5F).build());
        LootTableNode node = apply(diamondTable(), modifications(replaceLootAction(emerald, false)));
        ModifiedNode modified = (ModifiedNode) child(node.nodes().get(0), 0);

        Assertions.assertEquals(0.5F, child(modified, 0).getChance());
        Assertions.assertEquals(0.5F, child(modified, 1).getChance());
    }

    @Test
    public void testModifyActionMarksNodeModifiedAndKeepsCount() {
        Modification.Replace replace = (Modification.Replace) modifications(modifyLootAction()).get(0);
        ItemStackNode result = (ItemStackNode) replace.factory().create(itemNode(3), CERTAIN);

        Assertions.assertTrue(result.isModified());
        Assertions.assertEquals("3", slot(result));
        assertTooltip(result.getTooltip(), List.of(
                "Count: 3",
                "----- Modifiers -----",
                "Modified dynamically!"
        ));
    }

    private static IDataNode node(List<Modification> modifications, int index) {
        return NodeUtils.getLootTableNode(UTILS, List.of(modifications.get(index))).nodes().get(0);
    }

    @NotNull
    private static LootTableNode apply(LootTable table, List<Modification> modifications) {
        return NodeUtils.getLootTableNode(UTILS, NodeUtils.getTableModel(UTILS, table, List.of(), List.of()), modifications);
    }

    @NotNull
    private static LootTable diamondTable() {
        return LootTable.lootTable().withPool(LootPool.lootPool().add(LootItem.lootTableItem(Items.DIAMOND))).build();
    }

    private static List<Modification> modifications(ILootHandler... handlers) {
        List<ILootHandler> list = List.of(handlers);
        AbstractLootModification modification = mock(AbstractLootModification.class, MixinCompositeLootAction.class);

        Mockito.when(((MixinCompositeLootAction) modification).getHandlers()).thenReturn(list);
        return new TestLootModifier(UTILS, modification).getModifications();
    }

    private static IDataNode child(IDataNode node, int index) {
        return ((ListNode) node).nodes().get(index);
    }

    private static LootItemFunctionWrapperAction setCount(int count) {
        return new LootItemFunctionWrapperAction(SetItemCountFunction.setCount(ConstantValue.exactly(count)).build());
    }

    private static ItemNode itemNode(int count) {
        return new ItemNode(1, NumberExpr.constant(count), new ItemStack(Items.DIAMOND), TooltipBuilder.empty().build(), List.of(), List.of());
    }

    private static LootEntry vanillaEntry(LootPoolEntryContainer container) {
        LootEntry entry = mock(LootEntry.class, MixinLootEntry.class);

        Mockito.when(((MixinLootEntry) entry).getGenerator()).thenReturn(new LootEntry.VanillaWrappedLootEntry(container));
        Mockito.when(((MixinLootEntry) entry).getPostModifications()).thenReturn(List.of());
        Mockito.when(((MixinLootEntry) entry).getConditions()).thenReturn(List.of());
        Mockito.when(((MixinLootEntry) entry).getWeight()).thenReturn(1);
        Mockito.when(entry.getWeight()).thenReturn(1);
        return entry;
    }

    private static LootEntry itemEntry(ItemStack itemStack, LootItemCondition... conditions) {
        LootEntry entry = mock(LootEntry.class, MixinLootEntry.class);

        Mockito.when(((MixinLootEntry) entry).getGenerator()).thenReturn(new LootEntry.ItemGenerator(itemStack));
        Mockito.when(((MixinLootEntry) entry).getPostModifications()).thenReturn(List.of());
        Mockito.when(((MixinLootEntry) entry).getConditions()).thenReturn(List.of(conditions));
        Mockito.when(((MixinLootEntry) entry).getWeight()).thenReturn(1);
        Mockito.when(entry.getWeight()).thenReturn(1);
        return entry;
    }

    private static LootEntry itemEntry(net.minecraft.world.item.Item item) {
        return itemEntry(new ItemStack(item));
    }

    private static AddLootAction addLootAction(LootEntry... entries) {
        AddLootAction action = mock(AddLootAction.class, MixinAddLootAction.class);

        Mockito.when(((MixinAddLootAction) action).getEntries()).thenReturn(entries);
        Mockito.when(((MixinAddLootAction) action).getType()).thenReturn(AddLootAction.AddType.DEFAULT);
        return action;
    }

    @SuppressWarnings("unchecked")
    private static WeightedAddLootAction weightedAddLootAction(LootEntry... entries) {
        com.google.common.collect.ImmutableList.Builder<net.minecraft.util.random.WeightedEntry.Wrapper<LootEntry>> items = com.google.common.collect.ImmutableList.builder();
        int totalWeight = 0;

        for (LootEntry entry : entries) {
            items.add(net.minecraft.util.random.WeightedEntry.wrap(entry, entry.getWeight()));
            totalWeight += entry.getWeight();
        }

        net.minecraft.util.random.SimpleWeightedRandomList<LootEntry> list = mock(net.minecraft.util.random.SimpleWeightedRandomList.class, MixinWeightedRandomList.class);

        Mockito.when(((MixinWeightedRandomList<net.minecraft.util.random.WeightedEntry.Wrapper<LootEntry>>) list).getAliItems()).thenReturn(items.build());
        Mockito.when(((MixinWeightedRandomList<net.minecraft.util.random.WeightedEntry.Wrapper<LootEntry>>) list).getAliTotalWeight()).thenReturn(totalWeight);

        WeightedAddLootAction action = mock(WeightedAddLootAction.class, MixinWeightedAddLootAction.class);

        Mockito.when(((MixinWeightedAddLootAction) action).getWeightedRandomList()).thenReturn(list);
        Mockito.when(((MixinWeightedAddLootAction) action).getNumberProvider()).thenReturn(ConstantValue.exactly(1));
        Mockito.when(((MixinWeightedAddLootAction) action).getAllowDuplicateLoot()).thenReturn(false);
        return action;
    }

    private static GroupedLootAction groupedLootAction(ILootHandler... handlers) {
        List<ILootHandler> list = List.of(handlers);
        GroupedLootAction action = mock(GroupedLootAction.class, MixinGroupedLootAction.class, MixinCompositeLootAction.class);

        Mockito.when(((MixinGroupedLootAction) action).getNumberProvider()).thenReturn(ConstantValue.exactly(1));
        Mockito.when(((MixinCompositeLootAction) action).getHandlers()).thenReturn(list);
        return action;
    }

    private static RemoveLootAction removeLootAction() {
        RemoveLootAction action = mock(RemoveLootAction.class, MixinRemoveLootAction.class);

        Mockito.when(((MixinRemoveLootAction) action).getPredicate()).thenReturn((itemStack) -> true);
        return action;
    }

    private static ReplaceLootAction replaceLootAction(LootEntry entry, boolean preserveCount) {
        ReplaceLootAction action = mock(ReplaceLootAction.class, MixinReplaceLootAction.class);

        Mockito.when(((MixinReplaceLootAction) action).getPredicate()).thenReturn((itemStack) -> true);
        Mockito.when(((MixinReplaceLootAction) action).getLootEntry()).thenReturn(entry);
        Mockito.when(((MixinReplaceLootAction) action).getPreserveCount()).thenReturn(preserveCount);
        return action;
    }

    private static ModifyLootAction modifyLootAction() {
        ModifyLootAction action = mock(ModifyLootAction.class, MixinModifyLootAction.class);

        Mockito.when(((MixinModifyLootAction) action).getPredicate()).thenReturn((itemStack) -> true);
        return action;
    }

    private static class TestLootModifier extends LootModifier<ResourceLocation> {
        TestLootModifier(IServerUtils utils, AbstractLootModification modification) {
            super(utils, modification);
        }

        @Override
        public boolean predicate(ResourceLocation value) {
            return true;
        }

        @NotNull
        @Override
        public ILootModifier.IType<ResourceLocation> getType() {
            return ILootModifier.IType.LOOT_TABLE;
        }
    }

    private static String slot(IItemNode node) {
        return NumberFormatter.slot(TooltipUtils.getSlotCount(node));
    }
}
