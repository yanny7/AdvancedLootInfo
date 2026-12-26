package com.yanny.ali.test;

import com.google.gson.JsonParser;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.JsonOps;
import com.yanny.aci.tooltip.CoreTooltipUtils;
import com.yanny.aci.tooltip.NumberOptions;
import com.yanny.aci.tooltip.TooltipStyle;
import com.yanny.aci.test.utils.TestUtils;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IItemNode;
import com.yanny.ali.api.ListNode;
import com.yanny.ali.manager.PluginManager;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.SlotNode;
import net.minecraft.advancements.predicates.ItemPredicate;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.LevelBasedValue;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.FloatRangePredicate;
import net.minecraft.world.level.storage.loot.IntRangePredicate;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.*;
import net.minecraft.world.level.storage.loot.functions.EnchantedCountIncreaseFunction;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.predicates.*;
import net.minecraft.world.level.storage.loot.providers.number.DispatcherProvider;
import net.minecraft.world.level.storage.loot.providers.number.floats.ConditionalValue;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProvider;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProviders;
import net.minecraft.world.level.storage.loot.providers.number.floats.FromInt;
import net.minecraft.world.level.storage.loot.providers.number.floats.NumberDispatcher;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

import static com.yanny.ali.test.TooltipTestSuite.LOOKUP;
import static com.yanny.ali.test.TooltipTestSuite.UTILS;
import static org.junit.jupiter.api.Assertions.assertEquals;

public class ChanceModelTest {
    static final Identifier INNER_CLASH = Identifier.fromNamespaceAndPath("ali_test", "inner_clash");
    static final Identifier INNER_PLAIN = Identifier.fromNamespaceAndPath("ali_test", "inner_plain");
    static final Identifier INNER_ROLLS = Identifier.fromNamespaceAndPath("ali_test", "inner_rolls");
    static final List<Item> DYES = List.of(Items.DYE.white(), Items.DYE.orange(), Items.DYE.magenta(), Items.DYE.lightBlue(), Items.DYE.yellow(),
            Items.DYE.lime(), Items.DYE.pink(), Items.DYE.gray(), Items.DYE.lightGray(), Items.DYE.cyan());

    @Test
    public void plainWeights() {
        LootTable table = plainWeightsTable();

        assertChance(table, Items.STONE, "Chance: 25%");
        assertChance(table, Items.DIRT, "Chance: 75%");
    }

    @Test
    public void randomSiblingsBeyondCap() {
        LootTable table = randomSiblingsBeyondCapTable();

        for (Item dye : DYES) {
            assertChance(table, dye, "Chance: 8.18%");
        }

        assertChance(table, Items.STONE, "Chance: 18.17%");
    }

    @Test
    public void sequenceRandomChildren() {
        LootTable table = sequenceRandomChildrenTable();

        assertChance(table, Items.SHEARS, "Chance: 37.5%");
        assertChance(table, Items.EMERALD, "Chance: 37.5%");
        assertChance(table, Items.DIRT, "Chance: 37.5%");
        assertChance(table, Items.GRAVEL, "Chance: 0%");
        assertChance(table, Items.APPLE, "Chance: 37.5%");
        assertChance(table, Items.BREAD, "Chance: 12.5%");
        assertChance(table, Items.CAKE, "Chance: 12.5%");
    }

    @Test
    public void groupRandomChildren() {
        LootTable table = groupRandomChildrenTable();

        assertChance(table, Items.APPLE, "Chance: 15.83%");
        assertChance(table, Items.BREAD, "Chance: 5.83%");
        assertChance(table, Items.STONE, "Chance: 78.33%");
    }

    @Test
    public void groupOwnCondition() {
        LootTable table = groupOwnConditionTable();

        assertChance(table, Items.APPLE, "Chance: 12.5%");
        assertChance(table, Items.BREAD, "Chance: 12.5%");
        assertChance(table, Items.STONE, "Chance: 75%");
    }

    @Test
    public void alternativesNested() {
        LootTable table = alternativesNestedTable();

        assertChance(table, Items.APPLE, "Chance: 25%");
        assertChance(table, Items.BREAD, "Chance: 8.33%");
        assertChance(table, Items.CAKE, "Chance: 8.33%");
        assertChance(table, Items.CARROT, "Chance: 12.5%");
        assertChance(table, Items.STONE, "Chance: 45.83%");
    }

    @Test
    public void valueCheckRandomValue() {
        LootTable table = table(LootPool.lootPool().add(item(Items.STONE, 1).when(IntValueCheck.hasValue(ContextIntProviders.between(1, 4), IntRangePredicate.lowerBound(3)))));

        assertChance(table, Items.STONE, "Chance: 50%");
    }

    @Test
    public void tagExpand() {
        LootTable table = tagExpandTable();

        assertChance(table, ItemTags.ANVIL,
                "Chance: 50%",
                "Chance per item: 16.67%"
        );
        assertChance(table, Items.STONE, "Chance: 50%");
    }

    @Test
    public void tagContents() {
        LootTable table = tagContentsTable();

        assertChance(table, ItemTags.ANVIL, "Chance: 25%");
        assertChance(table, Items.STONE, "Chance: 75%");
    }

    @Test
    public void emptyAndZeroWeight() {
        LootTable table = emptyAndZeroWeightTable();

        assertChance(table, Items.STONE, "Chance: 50%");
        assertChance(table, Items.DIRT, "Chance: 0%");
    }

    @Test
    public void slotLoot() {
        LootTable table = slotLootTable();

        assertSlotChance(table, "Chance: 25%");
        assertChance(table, Items.STONE, "Chance: 75%");
    }

    @Test
    public void poolRandomCondition() {
        LootTable table = poolRandomConditionTable();

        assertChance(table, Items.STONE, "Chance: 25%");
        assertChance(table, Items.DIRT, "Chance: 25%");
    }

    @Test
    public void poolKilledByPlayer() {
        LootTable table = poolKilledByPlayerTable();

        assertChance(table, Items.STONE, "Chance: 50%");
        assertChance(table, Items.DIRT, "Chance: 50%");
    }

    @Test
    public void referenceGuardClash() {
        LootTable table = referenceGuardClashTable();

        registerReferences();
        assertChance(table, Items.EMERALD, "Chance: 50%");
        assertChance(table, Items.DIAMOND, "Chance: 0%");
        assertChance(table, Items.STONE,
                "Chance:",
                "  -> 50%",
                "    -> Killed by player",
                "  -> otherwise 100%"
        );
    }

    @Test
    public void referenceInAlternatives() {
        LootTable table = referenceInAlternativesTable();

        registerReferences();
        assertChance(table, Items.APPLE, "Chance: 12.5%");
        assertChance(table, Items.BREAD, "Chance: 12.5%");
        assertChance(table, Items.STONE, "Chance: 25%");
        assertChance(table, Items.DIRT, "Chance: 50%");
    }

    @Test
    public void lootingChance() {
        LootTable table = lootingChanceTable();

        assertChance(table, Items.DYE.orange(),
                "Chance: 5%",
                "  -> Looting I: 6%",
                "  -> Looting II: 7%",
                "  -> Looting III: 8%"
        );
        assertChance(table, Items.STONE,
                "Chance: 95%",
                "  -> Looting I: 94%",
                "  -> Looting II: 93%",
                "  -> Looting III: 92%"
        );
    }

    @Test
    public void fortuneChance() {
        LootTable table = fortuneChanceTable();

        assertChance(table, Items.DYE.yellow(),
                "Chance: 5%",
                "  -> Fortune I: 10%",
                "  -> Fortune II: 20%",
                "  -> Fortune III: 20%"
        );
        assertChance(table, Items.STONE,
                "Chance: 95%",
                "  -> Fortune I: 90%",
                "  -> Fortune II: 80%",
                "  -> Fortune III: 80%"
        );
    }

    @Test
    public void lootingAndFortune() {
        LootTable table = lootingAndFortuneTable();

        assertChance(table, Items.DYE.orange(),
                "Chance: 4.83%",
                "  -> Looting I: 5.8%",
                "  -> Looting II: 6.77%",
                "  -> Looting III: 7.73%",
                "  -> Fortune I: 4.67%",
                "  -> Fortune II: 4.33%",
                "  -> Fortune III: 4.33%"
        );
        assertChance(table, Items.DYE.yellow(),
                "Chance: 4.83%",
                "  -> Looting I: 4.8%",
                "  -> Looting II: 4.77%",
                "  -> Looting III: 4.73%",
                "  -> Fortune I: 9.67%",
                "  -> Fortune II: 19.33%",
                "  -> Fortune III: 19.33%"
        );
        assertChance(table, Items.STONE,
                "Chance: 90.33%",
                "  -> Looting I: 89.4%",
                "  -> Looting II: 88.47%",
                "  -> Looting III: 87.53%",
                "  -> Fortune I: 85.67%",
                "  -> Fortune II: 76.33%",
                "  -> Fortune III: 76.33%"
        );
    }

    @Test
    public void invertedRandom() {
        LootTable table = invertedRandomTable();

        assertChance(table, Items.STONE, "Chance: 35%");
        assertChance(table, Items.DIRT, "Chance: 65%");
    }

    @Test
    public void alternativeOfRandoms() {
        LootTable table = alternativeOfRandomsTable();

        assertChance(table, Items.STONE, "Chance: 32.5%");
        assertChance(table, Items.DIRT, "Chance: 67.5%");
    }

    @Test
    public void qualityWithRandom() {
        LootTable table = qualityWithRandomTable();

        assertChance(table, Items.STONE,
                "Chance: 33.33%",
                "  -> Bad Luck: 40%",
                "  -> Luck 1: 26.67%",
                "  -> Luck 2: 20%",
                "  -> Luck 3: 13.33%",
                "  -> Luck 4: 6.67%"
        );
        assertChance(table, Items.DIRT,
                "Chance: 66.67%",
                "  -> Bad Luck: 60%",
                "  -> Luck 1: 73.33%",
                "  -> Luck 2: 80%",
                "  -> Luck 3: 86.67%",
                "  -> Luck 4: 93.33%"
        );
    }

    @Test
    public void mixedGuard() {
        LootTable table = mixedGuardTable();

        assertChance(table, Items.DYE.red(),
                "Chance:",
                "  -> 50%",
                "    -> Match Tool:",
                "      -> Item: minecraft:shears",
                "  -> otherwise 0%",
                "    -> Killed by player",
                "  -> otherwise 35%"
        );
        assertChance(table, Items.STONE,
                "Chance:",
                "  -> 50%",
                "    -> Match Tool:",
                "      -> Item: minecraft:shears",
                "  -> otherwise 100%",
                "    -> Killed by player",
                "  -> otherwise 65%"
        );
    }

    @Test
    public void numberChance() {
        LootTable table = numberChanceTable();

        assertChance(table, Items.APPLE, "Chance: 25.97%");
        assertChance(table, Items.BREAD, "Chance: 33.06%");
        assertChance(table, Items.STONE, "Chance: 40.97%");
    }

    @Test
    public void enchantedBonus() {
        LootTable table = enchantedBonusTable();

        assertChance(table, Items.DYE.orange(),
                "Chance: 2.33%",
                "  -> Looting I: 11.25%",
                "  -> Looting II: 24.17%",
                "  -> Looting III: 30%"
        );
        assertChance(table, Items.DYE.yellow(),
                "Chance: 9.83%",
                "  -> Looting I: 13.75%",
                "  -> Looting II: 4.17%",
                "  -> Looting III: 22.5%"
        );
        assertChance(table, Items.STONE,
                "Chance: 87.83%",
                "  -> Looting I: 75%",
                "  -> Looting II: 71.67%",
                "  -> Looting III: 47.5%"
        );
    }

    @Test
    public void rollsConstant() {
        LootTable table = table(LootPool.lootPool().setRolls(ContextIntProviders.exactly(3))
                .add(item(Items.BONE, 55).apply(SetItemCountFunction.setCount(ContextIntProviders.between(1, 2))))
                .add(item(Items.STONE, 45)));

        assertSummary(table, Items.BONE, false,
                "Chance: 90.89%",
                "Count: 1 to 2 (3x) ~2.48"
        );
        assertSummary(table, Items.BONE, true,
                "Chance: 90.89%",
                "Chance per roll: 55%",
                "Count: 1 to 2 (3x) ~2.48"
        );
    }

    @Test
    public void inlineTable() {
        LootTable table = inlineTableTable();

        assertChance(table, Items.APPLE, "Chance: 12.5%");
        assertChance(table, Items.BREAD, "Chance: 12.5%");
        assertChance(table, Items.EMERALD, "Chance: 12.5%");
        assertChance(table, Items.STONE, "Chance: 25%");
        assertChance(table, Items.DIRT, "Chance: 50%");
    }

    @Test
    public void holderSetSingle() {
        LootTable table = holderSetSingleTable();

        assertChance(table, Items.APPLE, "Chance: 25%");
        assertChance(table, Items.STONE, "Chance: 75%");
    }

    @Test
    public void holderSetExpanded() {
        LootTable table = holderSetExpandedTable();

        assertChance(table, Items.APPLE, "Chance: 16.67%");
        assertChance(table, Items.BREAD, "Chance: 16.67%");
        assertChance(table, Items.STONE, "Chance: 66.67%");
    }

    @Test
    public void holderSetGroup() {
        LootTable table = holderSetGroupTable();

        assertChance(table, Items.APPLE, "Chance: 25%");
        assertChance(table, Items.BREAD, "Chance: 25%");
        assertChance(table, Items.STONE, "Chance: 75%");
    }

    @Test
    public void floatValueCheck() {
        LootTable table = floatValueCheckTable();

        assertChance(table, Items.STONE, "Chance: 25%");
    }

    @Test
    public void conditionalChance() {
        LootTable table = conditionalChanceTable();

        assertChance(table, Items.APPLE, "Chance: 16.67%");
        assertChance(table, Items.BREAD, "Chance: 21.67%");
        assertChance(table, Items.STONE, "Chance: 61.67%");
    }

    @Test
    public void conditionalEnchanted() {
        LootTable table = conditionalEnchantedTable();

        assertChance(table, Items.APPLE,
                "Chance: 5%",
                "  -> Looting I: 10%",
                "  -> Looting II: 20%",
                "  -> Looting III: 30%"
        );
        assertChance(table, Items.STONE,
                "Chance: 95%",
                "  -> Looting I: 90%",
                "  -> Looting II: 80%",
                "  -> Looting III: 70%"
        );
    }

    @Test
    public void rollsUniform() {
        LootTable table = table(LootPool.lootPool().setRolls(ContextIntProviders.between(1, 3))
                .add(item(Items.BONE, 55).apply(SetItemCountFunction.setCount(ContextIntProviders.between(1, 2))))
                .add(item(Items.STONE, 45)));

        assertSummary(table, Items.BONE, false,
                "Chance: 75.21%",
                "Count: 1 to 2 (1-3x) ~1.65"
        );
    }

    @Test
    public void rollsBinomial() {
        LootTable table = table(LootPool.lootPool().setRolls(ContextIntProviders.binomial(4, 0.5f))
                .add(item(Items.BONE, 3))
                .add(item(Items.STONE, 7)));

        assertSummary(table, Items.BONE, true,
                "Chance: 47.8%",
                "Chance per roll: 30%",
                "Count: 1 (0-4x) ~0.6"
        );
    }

    @Test
    public void rollsEventBranches() {
        LootTable table = table(LootPool.lootPool().setRolls(ContextIntProviders.exactly(3))
                .add(item(Items.BONE, 3))
                .add(item(Items.STONE, 2))
                .add(item(Items.DIRT, 1).when(LootItemKilledByPlayerCondition.killedByPlayer())));

        assertSummary(table, Items.BONE, true,
                "Chance:",
                "  -> 87.5%",
                "    -> Killed by player",
                "  -> otherwise 93.6%",
                "Chance per roll:",
                "  -> 50%",
                "    -> Killed by player",
                "  -> otherwise 60%",
                "Count: 1 (3x)",
                "Average:",
                "  -> 1.5",
                "    -> Killed by player",
                "  -> otherwise 1.8"
        );
    }

    @Test
    public void rollsBonusLuck() {
        LootTable table = table(LootPool.lootPool().setRolls(ContextIntProviders.exactly(1)).setBonusRolls(ContextFloatProviders.exactly(1))
                .add(item(Items.BONE, 55))
                .add(item(Items.STONE, 45)));

        assertSummary(table, Items.BONE, true,
                "Chance: 55%",
                "  -> Bad Luck: 0%",
                "  -> Luck 1: 79.75%",
                "  -> Luck 2: 90.89%",
                "  -> Luck 3: 95.9%",
                "  -> Luck 4: 98.15%",
                "Chance per roll: 55%",
                "Count: 1 (0-5x) ~0.55",
                "  -> Bad Luck: 1 ~0",
                "  -> Luck 1: 1 ~1.1",
                "  -> Luck 2: 1 ~1.65",
                "  -> Luck 3: 1 ~2.2",
                "  -> Luck 4: 1 ~2.75"
        );
    }

    @Test
    public void rollsRandomPoolGuard() {
        LootTable table = table(LootPool.lootPool().setRolls(ContextIntProviders.exactly(3)).when(LootItemRandomChanceCondition.randomChance(0.5f))
                .add(item(Items.BONE, 1))
                .add(item(Items.STONE, 2)));

        assertSummary(table, Items.BONE, true,
                "Chance: 35.19%",
                "Chance per roll: 16.67%",
                "Count: 1 (3x) ~0.5"
        );
    }

    @Test
    public void rollsNestedTable() {
        registerReferences();

        LootTable table = table(LootPool.lootPool().setRolls(ContextIntProviders.exactly(2))
                .add(NestedLootTable.lootTableReference(Holder.Reference.createStandAlone(LOOKUP.lookupOrThrow(Registries.LOOT_TABLE), ResourceKey.create(Registries.LOOT_TABLE, INNER_ROLLS))).setWeight(1))
                .add(item(Items.STONE, 3)));

        assertSummary(table, Items.DIAMOND, true,
                "Chance: 13.09%",
                "Chance per roll: 6.78%",
                "Count: 1 (6x) ~0.15"
        );
    }

    @Test
    public void rollsOnlyInNestedTable() {
        registerReferences();

        LootTable table = table(LootPool.lootPool()
                .add(NestedLootTable.lootTableReference(Holder.Reference.createStandAlone(LOOKUP.lookupOrThrow(Registries.LOOT_TABLE), ResourceKey.create(Registries.LOOT_TABLE, INNER_ROLLS))).setWeight(1))
                .add(item(Items.STONE, 3)));

        assertSummary(table, Items.DIAMOND, true,
                "Chance: 6.78%",
                "Count: 1 (3x) ~0.075"
        );
    }

    @Test
    public void rollsExpandedTag() {
        LootTable table = table(LootPool.lootPool().setRolls(ContextIntProviders.exactly(2))
                .add(TagEntry.expandTag(BuiltInRegistries.ITEM.getOrThrow(ItemTags.COALS)).setWeight(1))
                .add(item(Items.STONE, 2)));

        assertSummary(table, ItemTags.COALS, true,
                "Chance: 75%",
                "Chance per item: 43.75%",
                "Chance per roll: 50%",
                "Count: 1 (2x) ~1"
        );
    }

    @Test
    public void averageOfConditionalCount() {
        LootTable table = table(LootPool.lootPool().setRolls(ContextIntProviders.exactly(2))
                .add(item(Items.GOLD_INGOT, 1).apply(SetItemCountFunction.setCount(ContextIntProviders.exactly(4)).when(LootItemKilledByPlayerCondition.killedByPlayer())))
                .add(item(Items.STONE, 3)));

        assertSummary(table, Items.GOLD_INGOT, false,
                "Chance: 43.75%",
                "Count:",
                "  -> 4 (2x) ~2",
                "    -> Killed by player",
                "  -> otherwise 1 (2x) ~0.5"
        );
    }

    @Test
    public void averageOfCountGuardedBySameEvent() {
        LootTable table = table(LootPool.lootPool().setRolls(ContextIntProviders.exactly(2))
                .add(item(Items.REDSTONE, 1).when(LootItemKilledByPlayerCondition.killedByPlayer())
                        .apply(SetItemCountFunction.setCount(ContextIntProviders.exactly(3)).when(LootItemKilledByPlayerCondition.killedByPlayer())))
                .add(item(Items.STONE, 3)));

        assertSummary(table, Items.REDSTONE, false,
                "Chance: 43.75%",
                "Count:",
                "  -> 3 (2x)",
                "    -> Killed by player",
                "  -> otherwise 1 (2x)",
                "Average: 1.5"
        );
    }

    @Test
    public void averageOfLootingCount() {
        LootTable table = table(LootPool.lootPool()
                .add(item(Items.EMERALD, 1).apply(SetItemCountFunction.setCount(ContextIntProviders.between(1, 3)))
                        .apply(EnchantedCountIncreaseFunction.lootingMultiplier(LOOKUP.lookupOrThrow(Registries.ENCHANTMENT), ContextFloatProviders.between(0, 1))))
                .add(item(Items.STONE, 1)));

        assertSummary(table, Items.EMERALD, false,
                "Chance: 50%",
                "Count: 1 to 3 ~1",
                "  -> Looting I: 1 to 4  ~2 to 3 (33%) ~1.25",
                "  -> Looting II: 1 to 5  ~3 (33%) ~1.5",
                "  -> Looting III: 1 to 6  ~3 to 4 (28%) ~1.75"
        );
    }

    @Test
    public void averageOfCountUnderConditionWithoutTooltip() {
        LootTable table = table(LootPool.lootPool()
                .add(item(Items.EMERALD, 1)
                        .apply(SetItemCountFunction.setCount(ContextIntProviders.exactly(3)).when(LootItemKilledByPlayerCondition.killedByPlayer()))
                        .apply(SetItemCountFunction.setCount(ContextIntProviders.exactly(5)).when(WeatherCheck.weather())))
                .add(item(Items.STONE, 1)));

        assertSummary(table, Items.EMERALD, false,
                "Chance: 50%",
                "Count:",
                "  -> 5",
                "  -> otherwise 3",
                "    -> Killed by player",
                "  -> otherwise 1",
                "Average:",
                "  -> 1.5",
                "    -> Killed by player",
                "  -> otherwise 0.5"
        );
    }

    @Test
    public void averageOfCountUnderOnlyConditionWithoutTooltip() {
        LootTable table = table(LootPool.lootPool()
                .add(item(Items.EMERALD, 1).apply(SetItemCountFunction.setCount(ContextIntProviders.exactly(5)).when(WeatherCheck.weather())))
                .add(item(Items.STONE, 1)));

        assertSummary(table, Items.EMERALD, false,
                "Chance: 50%",
                "Count:",
                "  -> 5",
                "  -> otherwise 1",
                "Average: 0.5"
        );
    }

    @Test
    public void averageOfRandomCountWithLevels() {
        LootTable table = table(LootPool.lootPool()
                .add(item(Items.EMERALD, 1).apply(SetItemCountFunction.setCount(ContextIntProviders.between(1, 3)).when(LootItemRandomChanceCondition.randomChance(0.5f))))
                .when(LootItemRandomChanceWithEnchantedBonusCondition.randomChanceAndLootingBoost(LOOKUP.lookupOrThrow(Registries.ENCHANTMENT), 0.1f, 0.05f)));

        assertSummary(table, Items.EMERALD, false,
                "Chance: 10%",
                "  -> Looting I: 15%",
                "  -> Looting II: 20%",
                "  -> Looting III: 25%",
                "Count: 1 to 3  ~1 (67%) ~0.15",
                "  -> 1 to 3 (50%)",
                "  -> 1 (50%)",
                "  -> Looting I: 1 to 3  ~1 (67%) ~0.23",
                "  -> Looting II: 1 to 3  ~1 (67%) ~0.3",
                "  -> Looting III: 1 to 3  ~1 (67%) ~0.38"
        );
    }

    @Test
    public void averageOfRandomCountWithoutLevels() {
        LootTable table = table(LootPool.lootPool()
                .add(item(Items.EMERALD, 1).apply(SetItemCountFunction.setCount(ContextIntProviders.exactly(3)).when(LootItemRandomChanceCondition.randomChance(0.5f))))
                .add(item(Items.STONE, 1)));

        assertSummary(table, Items.EMERALD, false,
                "Chance: 50%",
                "Count: 1 to 3 ~1",
                "  -> 3 (50%)",
                "  -> 1 (50%)"
        );
    }

    @Test
    public void averageOfUnstackableItemIsNotCapped() {
        LootTable table = table(LootPool.lootPool().setRolls(ContextIntProviders.exactly(2))
                .add(item(Items.WATER_BUCKET, 1).apply(SetItemCountFunction.setCount(ContextIntProviders.between(1, 3))))
                .add(item(Items.STONE, 1)));

        assertSummary(table, Items.WATER_BUCKET, false,
                "Chance: 75%",
                "Count: 1 to 3 (2x) ~2"
        );
    }

    @Test
    public void singleRollShowsNoAverage() {
        LootTable table = table(LootPool.lootPool().add(item(Items.BONE, 1)).add(item(Items.STONE, 3)));

        assertSummary(table, Items.BONE, true,
                "Chance: 25%",
                "Count: 1"
        );
    }

    static LootTable plainWeightsTable() {
        return table(LootPool.lootPool().add(item(Items.STONE, 1)).add(item(Items.DIRT, 3)));
    }

    static LootTable randomSiblingsBeyondCapTable() {
        LootPool.Builder pool = LootPool.lootPool();

        for (Item dye : DYES) {
            pool.add(item(dye, 1).when(LootItemRandomChanceCondition.randomChance(0.5f)));
        }

        return table(pool.add(item(Items.STONE, 1)));
    }

    static LootTable sequenceRandomChildrenTable() {
        return table(LootPool.lootPool()
                .add(AlternativesEntry.alternatives(
                        item(Items.SHEARS, 1).when(shears()),
                        item(Items.EMERALD, 1).when(LootItemKilledByPlayerCondition.killedByPlayer()),
                        item(Items.DIRT, 1),
                        item(Items.GRAVEL, 1)
                ))
                .add(EntryGroup.list(
                        item(Items.APPLE, 1),
                        SequentialEntry.sequential(item(Items.BREAD, 1).when(LootItemRandomChanceCondition.randomChance(0.5f)), item(Items.CAKE, 1))
                )));
    }

    static LootTable groupRandomChildrenTable() {
        return table(LootPool.lootPool()
                .add(EntryGroup.list(
                        item(Items.APPLE, 1).when(LootItemRandomChanceCondition.randomChance(0.5f)),
                        item(Items.BREAD, 1).when(LootItemRandomChanceCondition.randomChance(0.2f))
                ))
                .add(item(Items.STONE, 2)));
    }

    static LootTable groupOwnConditionTable() {
        return table(LootPool.lootPool()
                .add(EntryGroup.list(item(Items.APPLE, 1), item(Items.BREAD, 1)).when(LootItemRandomChanceCondition.randomChance(0.5f)))
                .add(item(Items.STONE, 2)));
    }

    static LootTable alternativesNestedTable() {
        return table(LootPool.lootPool()
                .add(AlternativesEntry.alternatives(
                        item(Items.APPLE, 1).when(LootItemRandomChanceCondition.randomChance(0.5f)),
                        EntryGroup.list(item(Items.BREAD, 1), item(Items.CAKE, 1)).when(LootItemRandomChanceCondition.randomChance(0.5f)),
                        item(Items.CARROT, 1)
                ))
                .add(item(Items.STONE, 1)));
    }

    static LootTable tagExpandTable() {
        return table(LootPool.lootPool().add(TagEntry.expandTag(BuiltInRegistries.ITEM.getOrThrow(ItemTags.ANVIL)).setWeight(1)).add(item(Items.STONE, 3)));
    }

    static LootTable tagContentsTable() {
        return table(LootPool.lootPool().add(TagEntry.tagContents(BuiltInRegistries.ITEM.getOrThrow(ItemTags.ANVIL)).setWeight(1)).add(item(Items.STONE, 3)));
    }

    static LootTable emptyAndZeroWeightTable() {
        return table(LootPool.lootPool().add(EmptyLootItem.emptyItem().setWeight(1)).add(item(Items.STONE, 1)).add(item(Items.DIRT, 0)));
    }

    static LootTable slotLootTable() {
        String json = """
                {"pools": [{"rolls": 1, "entries": [
                    {"type": "minecraft:slots", "slot_source": {"type": "minecraft:empty"}, "condition": {"type": "minecraft:random_chance", "chance": 0.5}},
                    {"type": "minecraft:item", "name": "minecraft:stone"}
                ]}]}""";

        return LootTable.DIRECT_CODEC.parse(LOOKUP.createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(json)).getOrThrow();
    }

    static LootTable poolRandomConditionTable() {
        return table(LootPool.lootPool().add(item(Items.STONE, 1)).add(item(Items.DIRT, 1)).when(LootItemRandomChanceCondition.randomChance(0.5f)));
    }

    static LootTable poolKilledByPlayerTable() {
        return table(LootPool.lootPool().add(item(Items.STONE, 1)).add(item(Items.DIRT, 1)).when(LootItemKilledByPlayerCondition.killedByPlayer()));
    }

    static LootTable referenceGuardClashTable() {
        return table(LootPool.lootPool()
                .add(NestedLootTable.lootTableReference(Holder.Reference.createStandAlone(LOOKUP.lookupOrThrow(Registries.LOOT_TABLE), ResourceKey.create(Registries.LOOT_TABLE, INNER_CLASH))).setWeight(1).when(LootItemKilledByPlayerCondition.killedByPlayer()))
                .add(item(Items.STONE, 1)));
    }

    static LootTable referenceInAlternativesTable() {
        return table(LootPool.lootPool()
                .add(AlternativesEntry.alternatives(
                        NestedLootTable.lootTableReference(Holder.Reference.createStandAlone(LOOKUP.lookupOrThrow(Registries.LOOT_TABLE), ResourceKey.create(Registries.LOOT_TABLE, INNER_PLAIN))).setWeight(1).when(LootItemRandomChanceCondition.randomChance(0.5f)),
                        item(Items.STONE, 1)
                ))
                .add(item(Items.DIRT, 1)));
    }

    static LootTable lootingChanceTable() {
        return table(LootPool.lootPool()
                .add(item(Items.DYE.orange(), 1).when(LootItemRandomChanceWithEnchantedBonusCondition.randomChanceAndLootingBoost(LOOKUP.lookupOrThrow(Registries.ENCHANTMENT), 0.1f, 0.02f)))
                .add(item(Items.STONE, 1)));
    }

    static LootTable fortuneChanceTable() {
        return table(LootPool.lootPool()
                .add(item(Items.DYE.yellow(), 1).when(BonusLevelTableCondition.bonusLevelFlatChance(LOOKUP.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.FORTUNE), 0.1f, 0.2f, 0.4f)))
                .add(item(Items.STONE, 1)));
    }

    static LootTable lootingAndFortuneTable() {
        return table(LootPool.lootPool()
                .add(item(Items.DYE.orange(), 1).when(LootItemRandomChanceWithEnchantedBonusCondition.randomChanceAndLootingBoost(LOOKUP.lookupOrThrow(Registries.ENCHANTMENT), 0.1f, 0.02f)))
                .add(item(Items.DYE.yellow(), 1).when(BonusLevelTableCondition.bonusLevelFlatChance(LOOKUP.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.FORTUNE), 0.1f, 0.2f, 0.4f)))
                .add(item(Items.STONE, 1)));
    }

    static LootTable invertedRandomTable() {
        return table(LootPool.lootPool()
                .add(item(Items.STONE, 1).when(InvertedLootItemCondition.invert(LootItemRandomChanceCondition.randomChance(0.3f))))
                .add(item(Items.DIRT, 1)));
    }

    static LootTable alternativeOfRandomsTable() {
        return table(LootPool.lootPool()
                .add(item(Items.STONE, 1).when(AnyOfCondition.anyOf(
                        LootItemRandomChanceCondition.randomChance(0.3f),
                        LootItemRandomChanceCondition.randomChance(0.5f)
                )))
                .add(item(Items.DIRT, 1)));
    }

    static LootTable qualityWithRandomTable() {
        return table(LootPool.lootPool()
                .add(LootItem.lootTableItem(Items.STONE).setWeight(10).setQuality(-2).when(LootItemRandomChanceCondition.randomChance(0.5f)))
                .add(LootItem.lootTableItem(Items.DIRT).setWeight(5).setQuality(2)));
    }

    static LootTable mixedGuardTable() {
        return table(LootPool.lootPool()
                .add(item(Items.DYE.red(), 1).when(AnyOfCondition.anyOf(
                        shears(),
                        InvertedLootItemCondition.invert(AnyOfCondition.anyOf(
                                LootItemKilledByPlayerCondition.killedByPlayer(),
                                LootItemRandomChanceCondition.randomChance(0.3f)
                        ))
                )))
                .add(item(Items.STONE, 1)));
    }

    static LootTable numberChanceTable() {
        return table(LootPool.lootPool()
                .add(item(Items.APPLE, 1).when(LootItemRandomChanceCondition.randomChance(ContextFloatProviders.between(0.2f, 1.4f))))
                .add(item(Items.BREAD, 1).when(LootItemRandomChanceCondition.randomChance(Holder.direct(new FromInt(ContextIntProviders.binomial(3, 0.5f))))))
                .add(item(Items.STONE, 1)));
    }

    static LootTable enchantedBonusTable() {
        Holder<Enchantment> looting = LOOKUP.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING);
        LevelBasedValue quarter = new LevelBasedValue.Fraction(LevelBasedValue.perLevel(1), LevelBasedValue.constant(4));
        LevelBasedValue lookup = LevelBasedValue.lookup(List.of(0.3f, 0.1f), LevelBasedValue.constant(0.6f));

        return table(LootPool.lootPool()
                .add(item(Items.DYE.orange(), 1).when(() -> new LootItemRandomChanceWithEnchantedBonusCondition(0.05f, quarter, looting)))
                .add(item(Items.DYE.yellow(), 1).when(() -> new LootItemRandomChanceWithEnchantedBonusCondition(0.2f, lookup, looting)))
                .add(item(Items.STONE, 1)));
    }

    static LootTable inlineTableTable() {
        LootTable inner = LootTable.lootTable()
                .withPool(LootPool.lootPool().add(item(Items.APPLE, 1)).add(item(Items.BREAD, 1)))
                .withPool(LootPool.lootPool().add(item(Items.EMERALD, 1)).when(LootItemRandomChanceCondition.randomChance(0.5f)))
                .build();

        return table(LootPool.lootPool()
                .add(AlternativesEntry.alternatives(
                        NestedLootTable.inlineLootTable(inner).setWeight(1).when(LootItemRandomChanceCondition.randomChance(0.5f)),
                        item(Items.STONE, 1)
                ))
                .add(item(Items.DIRT, 1)));
    }

    static LootTable holderSetSingleTable() {
        return table(LootPool.lootPool()
                .add(TagEntry.tagContents(HolderSet.direct(BuiltInRegistries.ITEM.wrapAsHolder(Items.APPLE))).setWeight(1))
                .add(item(Items.STONE, 3)));
    }

    static LootTable holderSetExpandedTable() {
        return table(LootPool.lootPool()
                .add(TagEntry.expandTag(HolderSet.direct(BuiltInRegistries.ITEM.wrapAsHolder(Items.APPLE), BuiltInRegistries.ITEM.wrapAsHolder(Items.BREAD))).setWeight(2).when(LootItemRandomChanceCondition.randomChance(0.5f)))
                .add(item(Items.STONE, 2)));
    }

    static LootTable holderSetGroupTable() {
        return table(LootPool.lootPool()
                .add(TagEntry.tagContents(HolderSet.direct(BuiltInRegistries.ITEM.wrapAsHolder(Items.APPLE), BuiltInRegistries.ITEM.wrapAsHolder(Items.BREAD))).setWeight(1).when(LootItemRandomChanceCondition.randomChance(0.5f)))
                .add(item(Items.STONE, 1)));
    }

    static LootTable floatValueCheckTable() {
        return table(LootPool.lootPool().add(item(Items.STONE, 1).when(FloatValueCheck.hasValue(ContextFloatProviders.between(0, 2), FloatRangePredicate.range(0.5f, 1f)))));
    }

    static LootTable conditionalChanceTable() {
        Holder<ContextFloatProvider> conditional = Holder.direct(new ConditionalValue(Holder.direct(LootItemRandomChanceCondition.randomChance(0.25f).build()), ContextFloatProviders.exactly(1f), ContextFloatProviders.exactly(0.2f)));
        Holder<ContextFloatProvider> dispatcher = Holder.direct(new NumberDispatcher(List.of(new DispatcherProvider.Case<>(Holder.direct(LootItemRandomChanceCondition.randomChance(0.5f).build()), ContextFloatProviders.exactly(0.1f))), ContextFloatProviders.exactly(0.9f)));

        return table(LootPool.lootPool()
                .add(item(Items.APPLE, 1).when(LootItemRandomChanceCondition.randomChance(conditional)))
                .add(item(Items.BREAD, 1).when(LootItemRandomChanceCondition.randomChance(dispatcher)))
                .add(item(Items.STONE, 1)));
    }

    static LootTable conditionalEnchantedTable() {
        LootItemCondition bonus = new LootItemRandomChanceWithEnchantedBonusCondition(0.1f, LevelBasedValue.perLevel(0.2f), LOOKUP.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING));
        Holder<ContextFloatProvider> conditional = Holder.direct(new ConditionalValue(Holder.direct(bonus), ContextFloatProviders.exactly(1f), ContextFloatProviders.exactly(0f)));

        return table(LootPool.lootPool()
                .add(item(Items.APPLE, 1).when(LootItemRandomChanceCondition.randomChance(conditional)))
                .add(item(Items.STONE, 1)));
    }

    static Map<Identifier, LootTable> referencedTables() {
        return Map.of(
                INNER_CLASH, table(LootPool.lootPool()
                        .add(item(Items.DIAMOND, 1).when(InvertedLootItemCondition.invert(LootItemKilledByPlayerCondition.killedByPlayer())))
                        .add(item(Items.EMERALD, 1).when(LootItemKilledByPlayerCondition.killedByPlayer()))),
                INNER_PLAIN, table(LootPool.lootPool().add(item(Items.APPLE, 1)).add(item(Items.BREAD, 1))),
                INNER_ROLLS, table(LootPool.lootPool().setRolls(ContextIntProviders.exactly(3)).add(item(Items.DIAMOND, 1)).add(item(Items.GRAVEL, 9)))
        );
    }

    @NotNull
    private static LootItemCondition.Builder shears() {
        return MatchTool.toolMatches(ItemPredicate.Builder.item().of(LOOKUP.lookupOrThrow(Registries.ITEM), Items.SHEARS));
    }

    @NotNull
    private static UniformContainerBase.Builder<?> item(Item item, int weight) {
        return LootItem.lootTableItem(item).setWeight(weight);
    }

    @NotNull
    private static LootTable table(LootPool.Builder pool) {
        return LootTable.lootTable().withPool(pool).build();
    }

    private static void registerReferences() {
        referencedTables().forEach(PluginManager.getInstance().serverRegistry::addLootTable);
    }

    private static void assertChance(LootTable table, Item item, String... expected) {
        assertChance(table, Either.left(item), item.toString(), expected);
    }

    private static void assertChance(LootTable table, TagKey<Item> tag, String... expected) {
        assertChance(table, Either.right(tag), tag.location().toString(), expected);
    }

    private static void assertSlotChance(LootTable table, String... expected) {
        assertChance(table, (n) -> n.getId().equals(SlotNode.ID), "slot loot", expected);
    }

    private static void assertChance(LootTable table, Either<Item, TagKey<Item>> target, String name, String... expected) {
        assertChance(table, (n) -> n instanceof IItemNode itemNode && matches(itemNode.getItem(), target), name, expected);
    }

    private static void assertChance(LootTable table, Predicate<IDataNode> target, String name, String... expected) {
        IDataNode node = NodeUtils.getLootTableNode(UTILS, table, List.of(), List.of());
        List<IDataNode> found = new ArrayList<>();

        collect(node, target, found);
        assertEquals(1, found.size(), String.format("Nodes for %s", name));
        assertEquals(List.of(expected), chanceLines(found.getFirst()), String.format("Chance of %s", name));
    }

    private static void assertSummary(LootTable table, Item item, boolean advanced, String... expected) {
        assertSummary(table, Either.left(item), item.toString(), advanced, expected);
    }

    private static void assertSummary(LootTable table, TagKey<Item> tag, boolean advanced, String... expected) {
        assertSummary(table, Either.right(tag), tag.location().toString(), advanced, expected);
    }

    private static void assertSummary(LootTable table, Either<Item, TagKey<Item>> target, String name, boolean advanced, String... expected) {
        IDataNode node = NodeUtils.getLootTableNode(UTILS, table, List.of(), List.of());
        List<IDataNode> found = new ArrayList<>();

        collect(node, (n) -> n instanceof IItemNode itemNode && matches(itemNode.getItem(), target), found);
        assertEquals(1, found.size(), String.format("Nodes for %s", name));

        List<String> lines = TestUtils.toComponents(CoreTooltipUtils.toLines(found.getFirst().getTooltip(), 0, advanced, TooltipStyle.DEFAULT, NumberOptions.DEFAULT))
                .stream().map(TestUtils::componentToPlainString).takeWhile((l) -> !l.startsWith("-----")).toList();

        assertEquals(List.of(expected), lines, String.format("Summary of %s", name));
    }

    private static void collect(IDataNode node, Predicate<IDataNode> target, List<IDataNode> found) {
        if (target.test(node)) {
            found.add(node);
        }

        if (node instanceof ListNode list) {
            for (IDataNode child : list.nodes()) {
                collect(child, target, found);
            }
        }
    }

    private static boolean matches(Either<ItemStack, TagKey<? extends ItemLike>> item, Either<Item, TagKey<Item>> target) {
        Optional<ItemStack> stack = item.left();
        Optional<TagKey<? extends ItemLike>> tag = item.right();

        if (stack.isPresent()) {
            return target.left().filter((i) -> stack.get().is(i)).isPresent();
        }

        return tag.isPresent() && target.right().filter((t) -> t.equals(tag.get())).isPresent();
    }

    @NotNull
    private static List<String> chanceLines(IDataNode node) {
        List<String> lines = TestUtils.toComponents(CoreTooltipUtils.toLines(node.getTooltip(), 0, true, TooltipStyle.DEFAULT, NumberOptions.DEFAULT))
                .stream().map(TestUtils::componentToPlainString).toList();
        List<String> chance = new ArrayList<>();

        for (String line : lines) {
            if (line.startsWith("Chance")) {
                chance.add(line);
            } else if (!chance.isEmpty() && line.startsWith(" ")) {
                chance.add(line);
            } else if (!chance.isEmpty()) {
                break;
            }
        }

        return chance;
    }
}
