package com.yanny.alicompat.test;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.ListNode;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.Modification;
import com.yanny.ali.manager.PluginManager;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.*;
import com.yanny.alicompat.accessor.GlmNodeUtils;
import com.yanny.alicompat.accessor.SmeltingUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CookingBookCategory;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.yanny.ali.test.TooltipTestSuite.UTILS;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

public class GlmNodeUtilsTest {
    private static final LootItemCondition HALF = LootItemRandomChanceCondition.randomChance(0.5f).build();

    @AfterEach
    public void clearSmeltingCache() {
        SmeltingUtils.clearCache();
    }

    @Test
    public void addedItemTakesEventAndOwnChance() {
        LootTableNode node = build(table(Items.STONE), GlmNodeUtils.addItem(UTILS, List.of(HALF), new ItemStack(Items.DIAMOND), 0.2f, NumberExpr.constant(3)));
        ItemNode diamond = assertInstanceOf(ItemNode.class, node.nodes().get(1));

        assertEquals(Items.DIAMOND, item(diamond));
        assertEquals(0.1f, diamond.getChance(), 1e-6);
        assertEquals(NumberExpr.constant(3), diamond.getCount());
        assertEquals(List.of(HALF), diamond.getConditions());
    }

    @Test
    public void addedTableIsReferencedWithEventChance() {
        Identifier id = Identifier.fromNamespaceAndPath("alicompat_test", "added");

        PluginManager.getInstance().serverRegistry.addLootTable(id, table(Items.EMERALD));

        LootTableNode node = build(table(Items.STONE), GlmNodeUtils.addTable(UTILS, List.of(HALF), id));
        ReferenceNode reference = assertInstanceOf(ReferenceNode.class, node.nodes().get(1));
        ItemNode emerald = assertInstanceOf(ItemNode.class, child(child(reference, 0), 0).nodes().getFirst());

        assertEquals(0.5f, reference.getChance(), 1e-6);
        assertEquals(Items.EMERALD, item(emerald));
        assertEquals(0.5f, emerald.getChance(), 1e-6);
    }

    @Test
    public void addedMissingTableShowsMissingNode() {
        LootTableNode node = build(table(Items.STONE), GlmNodeUtils.addTable(UTILS, List.of(), Identifier.fromNamespaceAndPath("alicompat_test", "missing")));
        ReferenceNode reference = assertInstanceOf(ReferenceNode.class, node.nodes().get(1));

        assertInstanceOf(MissingReferenceNode.class, reference.nodes().getFirst());
    }

    @Test
    public void removedItemKeepsTheRestOfItsChance() {
        LootTableNode node = build(table(Items.STONE), GlmNodeUtils.remove(UTILS, List.of(HALF), (stack) -> stack.is(Items.STONE)));
        ItemNode stone = assertInstanceOf(ItemNode.class, child(node, 0).nodes().getFirst());

        assertEquals(0.5f, stone.getChance(), 1e-6);
    }

    @Test
    public void replacedItemShowsBothOutcomes() {
        LootTableNode node = build(table(Items.STONE), GlmNodeUtils.replaceItem(UTILS, List.of(HALF), (stack) -> stack.is(Items.STONE), new ItemStack(Items.EMERALD), NumberExpr.constant(2)));
        ModifiedNode modified = assertInstanceOf(ModifiedNode.class, child(node, 0).nodes().getFirst());
        ItemNode emerald = assertInstanceOf(ItemNode.class, modified.nodes().getFirst());
        ItemNode stone = assertInstanceOf(ItemNode.class, modified.nodes().get(1));

        assertEquals(Items.EMERALD, item(emerald));
        assertEquals(0.5f, emerald.getChance(), 1e-6);
        assertEquals(NumberExpr.constant(2), emerald.getCount());
        assertTrue(emerald.getConditions().contains(HALF));
        assertEquals(Items.STONE, item(stone));
        assertEquals(0.5f, stone.getChance(), 1e-6);
    }

    @Test
    public void replacementLeavesNonItemNodesAlone() {
        IDataNode empty = new EmptyNode(1, TooltipNode.empty());

        assertSame(empty, GlmNodeUtils.replacedNode(UTILS, List.of(), empty, LootChance.of(LootCount.of(NumberExpr.constant(1))), new ItemStack(Items.EMERALD), NumberExpr.constant(1)));
    }

    @Test
    public void smeltedItemIsReplacedByTheRecipeResult() {
        RecipeManager recipes = mock(RecipeManager.class);
        RecipeHolder<SmeltingRecipe> recipe = new RecipeHolder<>(ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath("alicompat_test", "iron")), new SmeltingRecipe(new Recipe.CommonInfo(true), new AbstractCookingRecipe.CookingBookInfo(CookingBookCategory.MISC, ""), Ingredient.of(Items.RAW_IRON), new ItemStackTemplate(Items.IRON_INGOT), 0, 200));

        doReturn(List.of(recipe)).when(recipes).getRecipes();
        doReturn(recipes).when(UTILS.getServerLevel()).recipeAccess();

        LootTableNode node = build(table(Items.RAW_IRON, Items.STONE), SmeltingUtils.smelted(UTILS, List.of(), (stack) -> true));
        List<IDataNode> items = child(node, 0).nodes();

        assertEquals(List.of(Items.IRON_INGOT, Items.STONE), items.stream().map(GlmNodeUtilsTest::item).toList());
        assertEquals(0.5f, items.getFirst().getChance(), 1e-6);
        assertEquals(NumberExpr.constant(1), ((ItemNode) items.getFirst()).getCount());
    }

    @NotNull
    private static LootTableNode build(LootTable table, Modification modification) {
        return NodeUtils.getLootTableNode(UTILS, NodeUtils.getTableModel(UTILS, table, List.of(), List.of()), List.of(modification));
    }

    @NotNull
    private static LootTable table(Item... items) {
        LootPool.Builder pool = LootPool.lootPool();

        for (Item item : items) {
            pool.add(LootItem.lootTableItem(item));
        }

        return LootTable.lootTable().withPool(pool).build();
    }

    @NotNull
    private static ListNode child(ListNode node, int index) {
        return assertInstanceOf(ListNode.class, node.nodes().get(index));
    }

    @NotNull
    private static Item item(IDataNode node) {
        return assertInstanceOf(ItemNode.class, node).getItem().left().orElseThrow().getItem();
    }
}
