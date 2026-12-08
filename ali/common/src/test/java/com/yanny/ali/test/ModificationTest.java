package com.yanny.ali.test;

import com.mojang.datafixers.util.Either;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Modification;
import com.yanny.ali.api.Prob;
import com.yanny.ali.plugin.common.ModelNodeBuilder;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.DynamicNode;
import com.yanny.ali.plugin.common.nodes.GroupNode;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.common.nodes.LootPoolNode;
import com.yanny.ali.plugin.common.nodes.LootTableNode;
import com.yanny.ali.plugin.common.nodes.ModifiedNode;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.predicates.LootItemKilledByPlayerCondition;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.yanny.ali.test.TooltipTestSuite.UTILS;
import static org.junit.jupiter.api.Assertions.*;

public class ModificationTest {
    private final Map<String, List<LootCount>> built = new HashMap<>();

    @Test
    public void addedTableTakesTheEventProbability() {
        LootModel.Table added = table(pool(item("diamond", Items.DIAMOND, 1), item("emerald", Items.EMERALD, 1)));
        LootTableNode node = build(table(pool(item("stone", Items.STONE, 1))), new Modification.Add(Prob.constant(0.5), added));

        assertEquals(2, node.nodes().size());
        assertChances("stone", 1);
        assertChances("diamond", 0.25);
        assertChances("emerald", 0.25);
    }

    @Test
    public void removedItemKeepsItsWeight() {
        LootTableNode node = build(table(pool(item("stone", Items.STONE, 1), item("dirt", Items.DIRT, 1))),
                new Modification.Remove(Prob.constant(0.25), (stack) -> stack.is(Items.STONE)));

        assertInstanceOf(ItemNode.class, pool(node, 0).nodes().get(0));
        assertChances("stone", 0.375);
        assertChances("dirt", 0.5);
    }

    @Test
    public void removedItemBranchesOnNonRandomEvent() {
        Prob killed = UTILS.getConditionProbability(UTILS, LootItemKilledByPlayerCondition.killedByPlayer().build());

        build(table(pool(item("stone", Items.STONE, 1), item("dirt", Items.DIRT, 1))), new Modification.Remove(killed, (stack) -> stack.is(Items.STONE)));

        NumberExpr.Cond cond = assertInstanceOf(NumberExpr.Cond.class, single("stone").value());

        assertEquals(1, cond.branches().size());
        assertConstant(0, cond.branches().get(0).value());
        assertConstant(0.5, cond.otherwise());
        assertEquals(List.of(((Prob.Atom) killed).condition()), single("stone").conditions());
        assertChances("dirt", 0.5);
    }

    @Test
    public void replacedItemShowsBothOutcomes() {
        List<LootChance> effects = new ArrayList<>();
        LootTableNode node = build(table(pool(item("stone", Items.STONE, 1))), new Modification.Replace(Prob.constant(0.5), (stack) -> stack.is(Items.STONE), (original, chance) -> {
            effects.add(chance);
            assertEquals(Items.STONE, ((ItemNode) original).getItem().left().orElseThrow().getItem());
            return itemNode(Items.EMERALD, chance);
        }));

        ModifiedNode modified = assertInstanceOf(ModifiedNode.class, pool(node, 0).nodes().get(0));

        assertEquals(Items.EMERALD, item(modified.nodes().get(0)));
        assertEquals(Items.STONE, item(modified.nodes().get(1)));
        assertChances("stone", 0.5, 0.5);
        assertEquals(1, effects.size());
        assertConstant(0.5, effects.get(0).chance().value());
    }

    @Test
    public void alwaysReplacedItemShowsOnlyTheReplacement() {
        LootTableNode node = build(table(pool(item("stone", Items.STONE, 1))),
                new Modification.Replace(Prob.ALWAYS, (stack) -> stack.is(Items.STONE), (original, chance) -> itemNode(Items.EMERALD, chance)));

        assertEquals(Items.EMERALD, item(pool(node, 0).nodes().get(0)));
        assertEquals(1, pool(node, 0).nodes().size());
    }

    @Test
    public void failingReplaceKeepsTheOriginal() {
        LootTableNode node = build(table(pool(item("stone", Items.STONE, 1))), new Modification.Replace(Prob.ALWAYS, (stack) -> stack.is(Items.STONE), (original, chance) -> {
            throw new IllegalStateException("broken");
        }));

        assertEquals(Items.STONE, item(pool(node, 0).nodes().get(0)));
    }

    @Test
    public void alwaysRemovedLastItemDropsItsPool() {
        LootTableNode node = build(table(pool(item("stone", Items.STONE, 1)), pool(item("dirt", Items.DIRT, 1))),
                new Modification.Remove(Prob.ALWAYS, (stack) -> stack.is(Items.STONE)));

        assertEquals(1, node.nodes().size());
        assertEquals(Items.DIRT, item(pool(node, 0).nodes().get(0)));
    }

    @Test
    public void emptiedCompositeDisappears() {
        LootModel.Composite group = new LootModel.Composite(LootModel.Mode.ALL, Prob.ALWAYS, List.of(item("diamond", Items.DIAMOND, 1)),
                (children) -> new GroupNode(children, TooltipNode.empty()));
        LootTableNode node = build(table(pool(group, item("emerald", Items.EMERALD, 1))), new Modification.Remove(Prob.ALWAYS, (stack) -> stack.is(Items.DIAMOND)));

        assertEquals(1, pool(node, 0).nodes().size());
        assertEquals(Items.EMERALD, item(pool(node, 0).nodes().get(0)));
    }

    @Test
    public void nonItemLeafIsNeverMatched() {
        LootModel.Leaf dynamic = new LootModel.Leaf(Prob.ALWAYS, NumberExpr.constant(1), 1, null, null, (chance) -> new DynamicNode(NodeUtils.toFloat(chance.chance().value()), TooltipNode.empty()));
        LootTableNode node = build(table(pool(item("diamond", Items.DIAMOND, 1), dynamic)), new Modification.Remove(Prob.ALWAYS, (stack) -> true));

        assertEquals(1, pool(node, 0).nodes().size());
        assertInstanceOf(DynamicNode.class, pool(node, 0).nodes().get(0));
    }

    @Test
    public void tagIsModifiedOnlyWhenEveryMemberMatches() {
        LootModel.Table wool = table(pool(tag("wool", ItemTags.WOOL)));

        build(wool, new Modification.Remove(Prob.ALWAYS, (stack) -> stack.is(Items.WOOL.white())));
        assertChances("wool", 1);

        assertTrue(build(wool, new Modification.Remove(Prob.ALWAYS, (stack) -> stack.is(ItemTags.WOOL))).nodes().isEmpty());
    }

    @Test
    public void addedContentIsNotMatchedByLaterModifications() {
        LootModel.Table added = table(pool(item("diamond", Items.DIAMOND, 1)));

        build(table(pool(item("stone", Items.STONE, 1))), new Modification.Add(Prob.ALWAYS, added),
                new Modification.Remove(Prob.ALWAYS, (stack) -> stack.is(Items.DIAMOND)));

        assertChances("diamond", 1);
    }

    @Test
    public void modificationReachesReferencedTables() {
        LootModel.Table referenced = table(pool(item("stone", Items.STONE, 1), item("dirt", Items.DIRT, 1)));
        LootModel.SubTable reference = new LootModel.SubTable(Prob.ALWAYS, NumberExpr.constant(1), referenced, null, (chance, child) -> child);

        build(table(new LootModel.Pool(Prob.ALWAYS, List.of(reference), (c) -> new LootPoolNode(c, TooltipNode.empty()))),
                new Modification.Remove(Prob.constant(0.5), (stack) -> stack.is(Items.STONE)));

        assertChances("stone", 0.25);
        assertChances("dirt", 0.5);
    }

    @NotNull
    private LootTableNode build(LootModel.Table table, Modification... modifications) {
        return (LootTableNode) ModelNodeBuilder.build(NodeUtils.applyModifications(UTILS, table, List.of(modifications)));
    }

    @NotNull
    private LootModel.Leaf item(String label, Item item, double weight) {
        return new LootModel.Leaf(Prob.ALWAYS, NumberExpr.constant(weight), 1, Either.left(new ItemStack(item)), null, (chance) -> {
            built.computeIfAbsent(label, (l) -> new ArrayList<>()).add(chance.chance());
            return itemNode(item, chance);
        });
    }

    @NotNull
    private LootModel.Leaf tag(String label, TagKey<? extends ItemLike> tag) {
        return new LootModel.Leaf(Prob.ALWAYS, NumberExpr.constant(1), 1, Either.right(tag), null, (chance) -> {
            built.computeIfAbsent(label, (l) -> new ArrayList<>()).add(chance.chance());
            return new ItemNode(NodeUtils.toFloat(chance.chance().value()), NumberExpr.constant(1), tag, TooltipNode.empty(), List.of(), List.of());
        });
    }

    @NotNull
    private LootCount single(String label) {
        List<LootCount> chances = built.get(label);

        assertNotNull(chances, label);
        assertEquals(1, chances.size(), label);
        return chances.get(0);
    }

    private void assertChances(String label, double... expected) {
        List<LootCount> chances = built.get(label);

        assertNotNull(chances, label);
        assertEquals(expected.length, chances.size(), label);

        for (int i = 0; i < expected.length; i++) {
            assertConstant(expected[i], chances.get(i).value());
        }
    }

    @NotNull
    private static IDataNode itemNode(Item item, LootChance chance) {
        return new ItemNode(NodeUtils.toFloat(chance.chance().value()), NumberExpr.constant(1), new ItemStack(item), TooltipNode.empty(), List.of(), List.of());
    }

    @NotNull
    private static Item item(IDataNode node) {
        return assertInstanceOf(ItemNode.class, node).getItem().left().orElseThrow().getItem();
    }

    @NotNull
    private static LootPoolNode pool(LootTableNode table, int index) {
        return assertInstanceOf(LootPoolNode.class, table.nodes().get(index));
    }

    @NotNull
    private static LootModel.Table table(LootModel.Pool... pools) {
        return new LootModel.Table(List.of(pools), (c) -> new LootTableNode(c, TooltipNode.empty()));
    }

    @NotNull
    private static LootModel.Pool pool(LootModel... entries) {
        return new LootModel.Pool(Prob.ALWAYS, List.of(entries), (c) -> new LootPoolNode(c, TooltipNode.empty()));
    }

    private static void assertConstant(double expected, NumberExpr value) {
        assertEquals(expected, assertInstanceOf(NumberExpr.Const.class, value).value(), 1e-9);
    }
}
