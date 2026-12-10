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
import com.yanny.ali.lootjs.node.ItemStackNode;
import com.yanny.ali.plugin.client.TooltipUtils;
import com.yanny.ali.plugin.common.nodes.EmptyNode;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;

import static com.yanny.aci.test.utils.TestUtils.assertTooltip;
import static com.yanny.ali.lootjs.test.LootJsTestUtils.mock;
import static com.yanny.ali.test.TooltipTestSuite.UTILS;

public class LootJsUtilsTest {
    @Test
    public void testItemGeneratorNode() {
        ItemStackNode node = (ItemStackNode) getEntry(new ItemStack(Items.DIAMOND, 3), 0.25, null);

        Assertions.assertEquals(0.25F, node.getChance());
    }

    @Test
    public void testItemGeneratorAirNode() {
        IDataNode node = getEntry(new ItemStack(Items.AIR), 0.25, null);

        Assertions.assertEquals(EmptyNode.ID, node.getId());
        Assertions.assertEquals(0.25F, node.getChance());
        assertTooltip(node.getTooltip(), List.of(
                "Drops nothing",
                "Chance: 25%"
        ));
    }

    @Test
    public void testItemGeneratorNodeWithPreservedCount() {
        ItemStackNode node = (ItemStackNode) getEntry(new ItemStack(Items.DIAMOND, 3), 1, NumberExpr.constant(6));

        Assertions.assertEquals("6", slot(node));
    }

    @Test
    public void testMergesEntryModifiersWithPassedOnes() {
        LootEntry entry = entry(new ItemStack(Items.DIAMOND),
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

    private static IDataNode getEntry(ItemStack itemStack, double chance, NumberExpr preservedCount) {
        return Utils.getEntry(UTILS, entry(itemStack, List.of(), List.of()), LootChance.of(LootCount.of(NumberExpr.constant(chance))), List.of(), List.of(), preservedCount);
    }

    private static LootEntry entry(ItemStack itemStack, List<LootItemFunction> postModifications, List<LootItemCondition> conditions) {
        LootEntry entry = mock(LootEntry.class, MixinLootEntry.class);

        Mockito.when(((MixinLootEntry) entry).getItemStack()).thenReturn(itemStack);
        Mockito.when(((MixinLootEntry) entry).getPostModifications()).thenReturn(postModifications);
        Mockito.when(((MixinLootEntry) entry).getConditions()).thenReturn(conditions);
        return entry;
    }

    private static String slot(IItemNode node) {
        return NumberFormatter.slot(TooltipUtils.getSlotCount(node));
    }
}
