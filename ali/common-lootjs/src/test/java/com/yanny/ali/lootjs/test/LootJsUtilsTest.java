package com.yanny.ali.lootjs.test;

import com.almostreliable.lootjs.core.LootEntry;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.number.NumberFormatter;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IItemNode;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.lootjs.Utils;
import com.yanny.ali.lootjs.mixin.MixinLootEntry;
import com.yanny.ali.lootjs.node.IngredientNode;
import com.yanny.ali.lootjs.node.ItemStackNode;
import com.yanny.ali.lootjs.node.ItemTagNode;
import com.yanny.ali.plugin.client.TooltipUtils;
import com.yanny.ali.plugin.common.nodes.EmptyNode;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.common.nodes.MissingNode;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.entries.TagEntry;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.util.List;

import static com.yanny.aci.test.utils.TestUtils.assertTooltip;
import static com.yanny.ali.lootjs.test.LootJsTestUtils.mock;
import static com.yanny.ali.test.TooltipTestSuite.UTILS;

public class LootJsUtilsTest {
    @Test
    public void testItemGeneratorNode() {
        ItemStackNode node = (ItemStackNode) getEntry(new LootEntry.ItemGenerator(new ItemStack(Items.DIAMOND, 3)), 0.25, null);

        Assertions.assertEquals(0.25F, node.getChance());
    }

    @Test
    public void testItemGeneratorAirNode() {
        IDataNode node = getEntry(new LootEntry.ItemGenerator(new ItemStack(Items.AIR)), 0.25, null);

        Assertions.assertEquals(EmptyNode.ID, node.getId());
        Assertions.assertEquals(0.25F, node.getChance());
        assertTooltip(node.getTooltip(), List.of(
                "Drops nothing",
                "Chance: 25%"
        ));
    }

    @Test
    public void testItemGeneratorNodeWithPreservedCount() {
        ItemStackNode node = (ItemStackNode) getEntry(new LootEntry.ItemGenerator(new ItemStack(Items.DIAMOND, 3)), 1, NumberExpr.constant(6));

        Assertions.assertEquals("6", slot(node));
    }

    @Test
    public void testVanillaWrappedGeneratorNode() {
        IDataNode node = getEntry(new LootEntry.VanillaWrappedLootEntry(LootItem.lootTableItem(Items.DIAMOND).build()), 1, null);

        Assertions.assertEquals(ItemNode.ID, node.getId());
        assertTooltip(node.getTooltip(), List.of("Count: 1"));
    }

    @Test
    public void testVanillaWrappedGeneratorNodeWithPreservedCount() {
        ItemStackNode node = (ItemStackNode) getEntry(new LootEntry.VanillaWrappedLootEntry(
                LootItem.lootTableItem(Items.DIAMOND).apply(SetItemCountFunction.setCount(ConstantValue.exactly(5))).build()
        ), 1, NumberExpr.constant(3));

        Assertions.assertEquals("3", slot(node));
    }

    @Test
    public void testVanillaWrappedTagGeneratorNodeWithPreservedCount() {
        ItemTagNode node = (ItemTagNode) getEntry(new LootEntry.VanillaWrappedLootEntry(
                TagEntry.expandTag(ItemTags.PLANKS).build()
        ), 1, NumberExpr.constant(4));

        Assertions.assertEquals("4", slot(node));
    }

    @Test
    public void testRandomIngredientGeneratorItemValue() {
        ItemStackNode node = (ItemStackNode) getEntry(new LootEntry.RandomIngredientGenerator(Ingredient.of(Items.DIAMOND)), 0.5, null);

        Assertions.assertEquals(0.5F, node.getChance());
    }

    @Test
    public void testRandomIngredientGeneratorTagValue() {
        ItemTagNode node = (ItemTagNode) getEntry(new LootEntry.RandomIngredientGenerator(Ingredient.of(ItemTags.PLANKS)), 0.5, null);

        Assertions.assertEquals(0.5F, node.getChance());
        assertTooltip(node.getTooltip(), List.of(
                "Chance: 50%",
                "Chance per item: 4.55%",
                "Count: 1"
        ));
    }

    @Test
    public void testRandomIngredientGeneratorEmptyIngredient() {
        IDataNode node = getEntry(new LootEntry.RandomIngredientGenerator(Ingredient.EMPTY), 1, null);

        Assertions.assertEquals(EmptyNode.ID, node.getId());
        assertTooltip(node.getTooltip(), List.of("Drops nothing"));
    }

    @Test
    public void testRandomIngredientGeneratorItemValuesShareOneSlot() {
        IngredientNode node = (IngredientNode) getEntry(new LootEntry.RandomIngredientGenerator(Ingredient.of(Items.DIAMOND, Items.EMERALD)), 0.5, null);

        Assertions.assertEquals(0.5F, node.getChance());
        Assertions.assertEquals(2, node.nodes().size());
        assertTooltip(node.nodes().get(1).getTooltip(), List.of(
                "Chance: 50%",
                "Chance per item: 25%",
                "Count: 1"
        ));
    }

    @Test
    public void testRandomIngredientGeneratorCustomValue() throws NoSuchFieldException, IllegalAccessException {
        Ingredient ingredient = Ingredient.of(Items.DIAMOND);
        Ingredient.Value value = Mockito.mock(Ingredient.Value.class);
        Field values = Ingredient.class.getDeclaredField("values");

        Mockito.when(value.getItems()).thenReturn(List.of(new ItemStack(Items.DIAMOND), new ItemStack(Items.EMERALD), new ItemStack(Items.GOLD_INGOT)));
        values.setAccessible(true);
        values.set(ingredient, new Ingredient.Value[]{value});

        IngredientNode node = (IngredientNode) getEntry(new LootEntry.RandomIngredientGenerator(ingredient), 1, null);

        Assertions.assertEquals(List.of(Items.DIAMOND, Items.EMERALD, Items.GOLD_INGOT), node.nodes().stream().map((n) -> ((ItemStackNode) n).getItems().get(0).getItem()).toList());
    }

    @Test
    public void testUnknownGenerator() {
        IDataNode node = getEntry(Mockito.mock(LootEntry.Generator.class), 1, null);

        Assertions.assertEquals(MissingNode.ID, node.getId());
    }

    @Test
    public void testMergesEntryModifiersWithPassedOnes() {
        LootEntry entry = entry(new LootEntry.ItemGenerator(new ItemStack(Items.DIAMOND)),
                List.of(SetItemCountFunction.setCount(ConstantValue.exactly(5), true).build()),
                List.of(LootItemRandomChanceCondition.randomChance(0.5F).build())
        );
        ItemStackNode node = (ItemStackNode) Utils.getEntry(UTILS, entry, LootChance.of(LootCount.of(NumberExpr.constant(0.125))),
                List.of(SetItemCountFunction.setCount(ConstantValue.exactly(2)).build()),
                List.of(LootItemRandomChanceCondition.randomChance(0.25F).build()),
                null
        );

        Assertions.assertEquals("2", slot(node));
        assertTooltip(node.getTooltip(), List.of(
                "Chance: 12.5%",
                "Count: 2",
                "----- Predicates -----",
                "Random Chance:",
                "  -> Probability: 0.25",
                "Random Chance:",
                "  -> Probability: 0.5",
                "----- Modifiers -----",
                "Set Count:",
                "  -> Count: 5",
                "  -> Add: True",
                "Set Count:",
                "  -> Count: 2",
                "  -> Add: False"
        ));
    }

    private static IDataNode getEntry(LootEntry.Generator generator, double chance, NumberExpr preservedCount) {
        return Utils.getEntry(UTILS, entry(generator, List.of(), List.of()), LootChance.of(LootCount.of(NumberExpr.constant(chance))), List.of(), List.of(), preservedCount);
    }

    private static LootEntry entry(LootEntry.Generator generator, List<LootItemFunction> postModifications, List<LootItemCondition> conditions) {
        LootEntry entry = mock(LootEntry.class, MixinLootEntry.class);

        Mockito.when(((MixinLootEntry) entry).getGenerator()).thenReturn(generator);
        Mockito.when(((MixinLootEntry) entry).getPostModifications()).thenReturn(postModifications);
        Mockito.when(((MixinLootEntry) entry).getConditions()).thenReturn(conditions);
        return entry;
    }

    private static String slot(IItemNode node) {
        return NumberFormatter.slot(TooltipUtils.getSlotCount(node));
    }
}
