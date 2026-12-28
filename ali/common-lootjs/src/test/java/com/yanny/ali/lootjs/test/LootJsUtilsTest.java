package com.yanny.ali.lootjs.test;

import com.almostreliable.lootjs.core.LootType;
import com.almostreliable.lootjs.core.entry.ItemLootEntry;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.number.NumberFormatter;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IItemNode;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.lootjs.Utils;
import com.yanny.ali.lootjs.node.ItemStackNode;
import com.yanny.ali.plugin.client.TooltipUtils;
import com.yanny.ali.plugin.common.nodes.EmptyNode;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.function.Predicate;

import static com.yanny.aci.test.utils.TestUtils.assertTooltip;
import static com.yanny.ali.test.TooltipTestSuite.UTILS;

public class LootJsUtilsTest {
    @Test
    public void testGetCapturedInstancesFindsRequiredType() {
        String captured = "captured";
        Predicate<Object> predicate = captured::equals;

        Assertions.assertEquals(List.of(captured), Utils.getCapturedInstances(predicate, String.class));
    }

    @Test
    public void testGetCapturedInstancesSkipsOtherTypes() {
        Integer captured = 42;
        Predicate<Object> predicate = captured::equals;

        Assertions.assertTrue(Utils.getCapturedInstances(predicate, String.class).isEmpty());
    }

    @Test
    public void testGetCapturedInstancesOnPredicateWithoutCaptures() {
        Assertions.assertTrue(Utils.getCapturedInstances((value) -> true, String.class).isEmpty());
    }

    @Test
    public void testTypePredicateMatchesTablePath() {
        Assertions.assertTrue(matches(LootType.BLOCK, "blocks/stone"));
        Assertions.assertTrue(matches(LootType.BLOCK_USE, "blocks/stone"));
        Assertions.assertFalse(matches(LootType.BLOCK, "entities/zombie"));
        Assertions.assertTrue(matches(LootType.CHEST, "chests/igloo_chest"));
        Assertions.assertTrue(matches(LootType.FISHING, "gameplay/fishing/fish"));
        Assertions.assertTrue(matches(LootType.ENTITY, "entities/zombie"));
        Assertions.assertTrue(matches(LootType.EQUIPMENT, "equipment/trial_chamber"));
        Assertions.assertTrue(matches(LootType.ARCHAEOLOGY, "archaeology/desert_pyramid"));
        Assertions.assertTrue(matches(LootType.GIFT, "gameplay/hero_of_the_village/farmer_gift"));
        Assertions.assertTrue(matches(LootType.PIGLIN_BARTER, "gameplay/piglin_bartering"));
        Assertions.assertTrue(matches(LootType.SHEARING, "shearing/bogged"));
        Assertions.assertTrue(matches(LootType.GENERIC, "anything/at/all"));
    }

    @Test
    public void testTypePredicateNeverMatchesUnsupportedTypes() {
        Assertions.assertFalse(matches(LootType.UNKNOWN, "blocks/stone"));
        Assertions.assertFalse(matches(LootType.VAULT, "blocks/stone"));
        Assertions.assertFalse(matches(LootType.ADVANCEMENT_REWARD, "blocks/stone"));
        Assertions.assertFalse(matches(LootType.ADVANCEMENT_ENTITY, "blocks/stone"));
        Assertions.assertFalse(matches(LootType.ADVANCEMENT_LOCATION, "blocks/stone"));
        Assertions.assertFalse(matches(LootType.COMMAND, "blocks/stone"));
        Assertions.assertFalse(matches(LootType.SELECTOR, "blocks/stone"));
    }

    @Test
    public void testGetEntryUsesEntryCount() {
        ItemStackNode node = (ItemStackNode) Utils.getEntry(UTILS, itemEntry(Items.DIAMOND, 4), given(1), List.of(), List.of(), null);

        Assertions.assertEquals("4", slot(node));
    }

    @Test
    public void testGetEntryPreservesCount() {
        ItemStackNode node = (ItemStackNode) Utils.getEntry(UTILS, itemEntry(Items.DIAMOND, 4), given(1), List.of(), List.of(), NumberExpr.constant(6));

        Assertions.assertEquals("6", slot(node));
    }

    @Test
    public void testGetEntryAirIsEmptyNode() {
        IDataNode node = Utils.getEntry(UTILS, new ItemLootEntry((LootItem) LootItem.lootTableItem(Items.AIR).build()), given(0.25), List.of(), List.of(), null);

        Assertions.assertEquals(EmptyNode.ID, node.getId());
        Assertions.assertEquals(0.25F, node.getChance());
        assertTooltip(node.getTooltip(), List.of(
                "Drops nothing",
                "Chance: 25%"
        ));
    }

    @Test
    public void testGetEntryMergesEntryModifiersWithPassedOnes() {
        ItemLootEntry entry = new ItemLootEntry((LootItem) LootItem.lootTableItem(Items.DIAMOND)
                .apply(SetItemCountFunction.setCount(ConstantValue.exactly(5)))
                .when(LootItemRandomChanceCondition.randomChance(0.5F))
                .build());
        ItemStackNode node = (ItemStackNode) Utils.getEntry(UTILS, entry, given(0.03125),
                List.of(SetItemCountFunction.setCount(ConstantValue.exactly(2), true).build()),
                List.of(LootItemRandomChanceCondition.randomChance(0.25F).build()),
                null
        );

        Assertions.assertEquals("7", slot(node));
        assertTooltip(node.getTooltip(), List.of(
                "Chance: 3.13%",
                "Count: 7",
                "----- Predicates -----",
                "Random Chance:",
                "  -> Chance: 0.25",
                "Random Chance:",
                "  -> Chance: 0.5",
                "----- Modifiers -----",
                "Set Count:",
                "  -> Count: 5",
                "  -> Add: False",
                "Set Count:",
                "  -> Count: 2",
                "  -> Add: True"
        ));
    }

    private static LootChance given(double chance) {
        return LootChance.of(LootCount.of(NumberExpr.constant(chance)));
    }

    private static ItemLootEntry itemEntry(Item item, int count) {
        return new ItemLootEntry((LootItem) LootItem.lootTableItem(item)
                .apply(SetItemCountFunction.setCount(ConstantValue.exactly(count)))
                .build());
    }

    private static boolean matches(LootType type, String path) {
        return Utils.typePredicate(UTILS, type).test(ResourceLocation.withDefaultNamespace(path));
    }

    private static String slot(IItemNode node) {
        return NumberFormatter.slot(TooltipUtils.getSlotCount(node));
    }
}
