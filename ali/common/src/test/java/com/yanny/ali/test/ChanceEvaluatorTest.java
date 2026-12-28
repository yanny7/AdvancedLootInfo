package com.yanny.ali.test;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.api.NumberFunctions;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Modification;
import com.yanny.ali.api.Prob;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.chance.ChanceEvaluator;
import com.yanny.ali.plugin.common.chance.Chances;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.storage.loot.predicates.ExplosionCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemKilledByPlayerCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceWithEnchantedBonusCondition;
import net.minecraft.world.level.storage.loot.predicates.WeatherCheck;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static com.yanny.ali.test.TooltipTestSuite.UTILS;
import static org.junit.jupiter.api.Assertions.*;

public class ChanceEvaluatorTest {
    private static final NumberExpr.Var LOOTING = NumberExpr.level("minecraft:looting", 3);
    private static final NumberExpr.Var FORTUNE = NumberExpr.level("minecraft:fortune", 3);

    @Test
    public void multiplicityCountsEveryCandidate() {
        LootModel.Leaf tag = leaf(Prob.ALWAYS, 1, 3);
        LootModel.Leaf other = leaf(Prob.ALWAYS, 3, 1);
        Results results = evaluate(pool(Prob.ALWAYS, tag, other));

        assertConstant(1.0 / 6, results.chance(tag));
        assertConstant(0.5, results.chance(other));
    }

    @Test
    public void fractionalWeights() {
        LootModel.Leaf small = leaf(Prob.ALWAYS, 0.5, 1);
        LootModel.Leaf large = leaf(Prob.ALWAYS, 1.5, 1);
        Results results = evaluate(pool(Prob.ALWAYS, small, large));

        assertConstant(0.25, results.chance(small));
        assertConstant(0.75, results.chance(large));
    }

    @Test
    public void unknownChanceIsOpaque() {
        LootModel.Leaf unknown = leaf(Prob.chance(NumberExpr.opaque("test:score")), 1, 1);
        LootModel.Leaf other = leaf(Prob.ALWAYS, 1, 1);
        Results results = evaluate(pool(Prob.ALWAYS, unknown, other));

        assertInstanceOf(NumberExpr.Opaque.class, results.chance(unknown).value());
        assertInstanceOf(NumberExpr.Opaque.class, results.chance(other).value());
    }

    @Test
    public void subTableGuardsClash() {
        Prob killed = killed();
        LootModel.Leaf clash = leaf(Prob.not(killed), 1, 1);
        LootModel.Leaf match = leaf(killed, 1, 1);
        LootModel.SubTable reference = new LootModel.SubTable(killed, NumberExpr.constant(1), table(pool(Prob.ALWAYS, clash, match)), null, (c, n) -> null);
        LootModel.Leaf sibling = leaf(Prob.ALWAYS, 1, 1);
        Results results = evaluate(pool(Prob.ALWAYS, reference, sibling));

        assertConstant(0, results.chance(clash));
        assertConstant(0.5, results.chance(match));
        assertConstant(0.5, results.chance(reference));
        assertBranches(results.chance(sibling), List.of(0.5), 1);
        assertEquals(List.of(atomTooltip(killed)), results.chance(sibling).conditions());
    }

    @Test
    public void requiredEventLeavesOtherEventsFalse() {
        Prob killed = killed();
        Prob explosion = explosion();
        LootModel.Leaf diamond = leaf(killed, 1, 1);
        LootModel.Leaf emerald = leaf(explosion, 1, 1);
        LootModel.Leaf stone = leaf(Prob.ALWAYS, 2, 1);
        Results results = evaluate(pool(Prob.ALWAYS, diamond, emerald, stone));

        assertConstant(1.0 / 3, results.chance(diamond));
        assertConstant(1.0 / 3, results.chance(emerald));
        assertBranches(results.chance(stone), List.of(0.5, 2.0 / 3, 2.0 / 3), 1);
        assertEquals(List.of(atomTooltip(killed), atomTooltip(explosion)), results.chance(stone).conditions().subList(1, 3));
    }

    @Test
    public void ownEventsIgnoreOnlyTheirPool() {
        Prob jungle = raining();
        Prob killed = killed();
        Prob explosion = explosion();
        LootModel.Leaf bamboo = leaf(jungle, 1, 1);
        LootModel.Leaf sibling = leaf(killed, 1, 1);
        LootModel.Leaf plain = leaf(Prob.ALWAYS, 1, 1);
        LootModel.SubTable junk = new LootModel.SubTable(Prob.ALWAYS, NumberExpr.constant(1), table(pool(Prob.ALWAYS, bamboo, sibling, plain)), null, (c, n) -> null);
        LootModel.Leaf treasure = leaf(explosion, 1, 1);
        Results results = evaluate(pool(Prob.ALWAYS, junk, treasure));

        assertBranches(results.chance(bamboo), List.of(0.25), 0.5);
        assertEquals(List.of(atomTooltip(explosion)), results.chance(bamboo).conditions());
    }

    @Test
    public void independentEventsStayUncombined() {
        Prob killed = killed();
        Prob explosion = explosion();
        LootModel.Leaf diamond = leaf(killed, 1, 1);
        LootModel.Leaf stone = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Leaf emerald = leaf(explosion, 1, 1);
        LootModel.Leaf dirt = leaf(Prob.ALWAYS, 1, 1);
        Results results = evaluate(pool(Prob.ALWAYS, diamond, stone), pool(Prob.ALWAYS, emerald, dirt));

        assertBranches(results.chance(stone), List.of(0.5), 1);
        assertBranches(results.chance(dirt), List.of(0.5), 1);
    }

    @Test
    public void requirementsFollowFromEarlierAlternatives() {
        Prob layer = killed();
        Prob silk = explosion();
        LootModel.Leaf snowball = leaf(layer, 1, 1);
        LootModel.Composite withoutSilk = new LootModel.Composite(LootModel.Mode.FIRST, Prob.not(silk), List.of(snowball), (c) -> null);
        LootModel.Leaf snow = leaf(layer, 1, 1);
        LootModel.Composite alternatives = new LootModel.Composite(LootModel.Mode.FIRST, Prob.ALWAYS, List.of(withoutSilk, snow), (c) -> null);
        Results results = evaluate(pool(Prob.ALWAYS, alternatives));

        assertConstant(1, results.chance(snowball));
        assertConstant(1, results.chance(snow));
    }

    @Test
    public void modifiedOriginalBranchesOnTheModifierEvent() {
        Prob killed = killed();
        LootModel.Leaf removed = leaf(killed, 3, 1);
        LootModel.Leaf stone = leaf(Prob.ALWAYS, 3, 1);
        LootModel.Modified modified = new LootModel.Modified(Prob.ALWAYS, killed, removed, stone, (m, o) -> null);
        LootModel.Leaf apple = leaf(Prob.ALWAYS, 1, 1);
        Results results = evaluate(pool(Prob.ALWAYS, modified, apple));

        assertBranches(results.chance(stone), List.of(0.0), 0.75);
        assertEquals(List.of(atomTooltip(killed)), results.chance(stone).conditions());
        assertConstant(0.75, results.chance(removed));
        assertConstant(0.25, results.chance(apple));
    }

    @Test
    public void unchangedBranchesAreDropped() {
        Prob killed = killed();
        LootModel.Leaf first = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Leaf second = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Composite group = new LootModel.Composite(LootModel.Mode.ALL, Prob.ALWAYS, List.of(first), (c) -> null);
        LootModel.Leaf guarded = leaf(killed, 0, 1);
        Results results = evaluate(pool(Prob.ALWAYS, group, guarded, second));

        assertConstant(0.5, results.chance(first));
        assertTrue(results.chance(first).conditions().isEmpty());
    }

    @Test
    public void sequenceStopsAtFirstFailure() {
        LootModel.Leaf first = leaf(Prob.constant(0.5), 1, 1);
        LootModel.Leaf second = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Leaf third = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Composite sequence = new LootModel.Composite(LootModel.Mode.SEQUENCE, Prob.ALWAYS, List.of(first, second), (c) -> null);
        Results results = evaluate(pool(Prob.ALWAYS, sequence, third));

        assertConstant(0.5 / 3, results.chance(first));
        assertConstant(0.5 / 3, results.chance(second));
        assertConstant(0.5 / 3 + 0.5, results.chance(third));
    }

    @Test
    public void variablesNestInOrderOfAppearance() {
        LootModel.Leaf looting = leaf(Prob.chance(NumberExpr.mul(LOOTING, NumberExpr.constant(0.25))), 1, 1);
        LootModel.Leaf fortune = leaf(Prob.chance(NumberExpr.mul(FORTUNE, NumberExpr.constant(0.25))), 1, 1);
        LootModel.Leaf coin = leaf(Prob.constant(0.5), 1, 1);
        LootModel.Leaf plain = leaf(Prob.ALWAYS, 1, 1);
        Results results = evaluate(pool(Prob.ALWAYS, looting, fortune, coin, plain));
        NumberExpr.Lookup outer = assertInstanceOf(NumberExpr.Lookup.class, results.chance(plain).value());

        assertEquals(LOOTING, outer.index());
        assertEquals(FORTUNE, assertInstanceOf(NumberExpr.Lookup.class, outer.values().get(1)).index());
        assertEquals(FORTUNE, assertInstanceOf(NumberExpr.Lookup.class, outer.values().get(0)).index());
    }

    @Test
    public void ownChanceStaysFormula() {
        NumberExpr own = NumberExpr.add(NumberExpr.constant(0.025), NumberExpr.mul(LOOTING, NumberExpr.constant(0.01)));
        LootModel.Leaf skull = leaf(Prob.chance(own), 1, 1);
        LootModel.Leaf sibling = leaf(Prob.ALWAYS, 1, 1);
        Results results = evaluate(pool(Prob.ALWAYS, skull, sibling));

        assertEquals(NumberExpr.mul(NumberExpr.constant(0.5), own), results.chance(skull).value());
    }

    @Test
    public void earlierAlternativeStaysFormula() {
        NumberExpr bonus = NumberExpr.lookup(FORTUNE, List.of(NumberExpr.constant(0.1), NumberExpr.constant(0.25), NumberExpr.constant(1)), null);
        LootModel.Leaf flint = leaf(Prob.chance(bonus), 1, 1);
        LootModel.Leaf gravel = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Composite alternatives = new LootModel.Composite(LootModel.Mode.FIRST, Prob.ALWAYS, List.of(flint, gravel), (c) -> null);
        Results results = evaluate(pool(Prob.ALWAYS, alternatives));

        assertEquals(bonus, results.chance(flint).value());
        assertEquals(NumberExpr.sub(NumberExpr.constant(1), bonus), results.chance(gravel).value());
    }

    @Test
    public void randomSiblingsStayFormula() {
        LootModel.Leaf looting = leaf(Prob.chance(NumberExpr.mul(LOOTING, NumberExpr.constant(0.25))), 1, 1);
        LootModel.Leaf fortune = leaf(Prob.chance(NumberExpr.mul(FORTUNE, NumberExpr.constant(0.25))), 1, 1);
        Results results = evaluate(pool(Prob.ALWAYS, looting, fortune));
        NumberExpr formula = results.chance(looting).value();

        assertInstanceOf(NumberExpr.Fn.class, formula);
        assertEquals(NumberExpr.constant(0.3125), formula.bind(LOOTING, 2).bind(FORTUNE, 3));
    }

    @Test
    public void weightRatioStaysFormula() {
        NumberExpr luck = NumberExpr.add(NumberExpr.constant(2), LOOTING);
        LootModel.Leaf target = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Leaf other = new LootModel.Leaf(Prob.ALWAYS, luck, 1, null, null, (c) -> null);
        Results results = evaluate(pool(Prob.ALWAYS, target, other));

        assertEquals(NumberExpr.ratio(NumberExpr.constant(1), NumberExpr.add(NumberExpr.constant(1), luck)), results.chance(target).value());
    }

    @Test
    public void conditionalFactorKeepsOnlyItsVariables() {
        NumberExpr own = NumberExpr.mul(LOOTING, NumberExpr.constant(0.25));
        LootModel.Leaf looting = leaf(Prob.chance(own), 1, 1);
        LootModel.Leaf fortune = leaf(Prob.chance(NumberExpr.mul(FORTUNE, NumberExpr.constant(0.25))), 1, 1);
        LootModel.Leaf first = leaf(Prob.constant(0.5), 1, 1);
        LootModel.Leaf second = leaf(Prob.constant(0.5), 1, 1);
        Results results = evaluate(pool(Prob.ALWAYS, looting, fortune, first, second));
        NumberExpr.Fn product = assertInstanceOf(NumberExpr.Fn.class, results.chance(looting).value());
        NumberExpr.Lookup conditional = product.args().stream().filter(NumberExpr.Lookup.class::isInstance).map(NumberExpr.Lookup.class::cast).findFirst().orElseThrow();

        assertEquals(FORTUNE, conditional.index());
        assertEquals(NumberExpr.mul(own, conditional), product);
    }

    @Test
    public void modifierEventKeepsSiblingBranches() {
        Prob killed = killed();
        Prob explosion = explosion();
        LootModel.Leaf sibling = leaf(killed, 1, 1);
        LootModel.Leaf removed = leaf(explosion, 1, 1);
        LootModel.Leaf unchanged = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Modified modified = new LootModel.Modified(Prob.ALWAYS, explosion, removed, unchanged, (m, o) -> null);
        Results results = evaluate(pool(Prob.ALWAYS, sibling, modified));

        assertBranches(results.chance(unchanged), List.of(0.0, 0.5, 0.0), 1);
        assertEquals(List.of(atomTooltip(killed), atomTooltip(explosion)), results.chance(unchanged).conditions().subList(1, 3));
        assertBranches(results.chance(removed), List.of(0.5), 1);
        assertEquals(List.of(atomTooltip(killed)), results.chance(removed).conditions());
    }

    @Test
    public void unrelatedPoolsDoNotLimitCombinations() {
        LootModel.Leaf first = leaf(killed(), 1, 1);
        LootModel.Leaf second = leaf(raining(), 1, 1);
        LootModel.Leaf target = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Pool unrelated = pool(Prob.ALWAYS, leaf(atom("test.p"), 1, 1), leaf(atom("test.q"), 1, 1), leaf(atom("test.r"), 1, 1), leaf(Prob.ALWAYS, 1, 1));
        Results results = evaluate(pool(Prob.ALWAYS, first, second, target), unrelated);

        assertBranches(results.chance(target), List.of(1.0 / 3, 0.5, 0.5), 1);
    }

    @Test
    public void unknownSubTableKeepsItsLeavesUnknown() {
        LootModel.Leaf inner = leaf(Prob.ALWAYS, 1, 1);
        LootModel.SubTable reference = new LootModel.SubTable(Prob.ALWAYS, NumberExpr.constant(1), table(pool(Prob.ALWAYS, inner)), null, (c, n) -> null);
        LootModel.Leaf unknown = leaf(Prob.chance(NumberExpr.opaque("test:score")), 1, 1);
        Results results = evaluate(pool(Prob.ALWAYS, reference, unknown));

        assertInstanceOf(NumberExpr.Opaque.class, results.chance(reference).value());
        assertInstanceOf(NumberExpr.Opaque.class, results.chance(inner).value());
    }

    @Test
    public void largePoolWithEnchantedChancesStaysFast() {
        List<LootModel> entries = new ArrayList<>();

        for (int i = 0; i < 80; i++) {
            entries.add(leaf(Prob.chance(NumberExpr.add(NumberExpr.constant(0.05), NumberExpr.mul(LOOTING, NumberExpr.constant(0.01)))), 1 + i % 7, 1));
        }

        assertTimeout(Duration.ofSeconds(20), () -> ChanceEvaluator.evaluate(table(new LootModel.Pool(Prob.ALWAYS, entries, (c) -> null))));
    }

    @Test
    public void rollsWithoutDistributionGiveRange() {
        LootModel.Leaf target = leaf(Prob.ALWAYS, 1, 1);
        LootChance chance = ChanceEvaluator.evaluate(table(rolled(LootCount.of(NumberExpr.range(1, 3)), target, leaf(Prob.ALWAYS, 1, 1)))).chance(target);

        assertEquals(NumberExpr.range(0.5, 0.875), chance.chance().value());
        assertConstant(0.5, chance.perRoll());
    }

    @Test
    public void unknownRollsAreOpaque() {
        LootModel.Leaf target = leaf(Prob.ALWAYS, 1, 1);
        LootChance chance = ChanceEvaluator.evaluate(table(rolled(LootCount.of(NumberExpr.opaque("test:rolls")), target, leaf(Prob.ALWAYS, 1, 1)))).chance(target);

        assertInstanceOf(NumberExpr.Opaque.class, chance.chance().value());
        assertConstant(0.5, chance.perRoll());
    }

    @Test
    public void rollsBranchOnTheirConditions() {
        Prob killed = killed();
        NumberExpr rolls = NumberExpr.cond(List.of(new NumberExpr.Branch(0, NumberExpr.constant(3))), NumberExpr.constant(1));
        LootModel.Leaf target = leaf(Prob.ALWAYS, 1, 1);
        LootChance chance = ChanceEvaluator.evaluate(table(rolled(new LootCount(rolls, List.of(atomTooltip(killed))), target, leaf(Prob.ALWAYS, 1, 1)))).chance(target);

        assertBranches(chance.chance(), List.of(0.875), 0.5);
        assertEquals(List.of(atomTooltip(killed)), chance.chance().conditions());
        assertConstant(0.5, chance.perRoll());
    }

    @Test
    public void averageMultipliesRollsChanceAndCount() {
        LootModel.Leaf target = counted(1, NumberExpr.uniformInt(1, 3));
        LootChance chance = ChanceEvaluator.evaluate(table(rolled(LootCount.of(NumberExpr.constant(3)), target, leaf(Prob.ALWAYS, 1, 1)))).chance(target);

        assertConstant(0.875, chance.chance());
        assertConstant(0.5, chance.perRoll());
        assertConstant(3, chance.average());
    }

    @Test
    public void singleRollHidesPerRollAndAverageOfOne() {
        LootModel.Leaf one = counted(1, NumberExpr.constant(1));
        LootModel.Leaf two = counted(1, NumberExpr.constant(2));
        Chances chances = ChanceEvaluator.evaluate(table(pool(Prob.ALWAYS, one, two)));

        assertNull(chances.chance(one).perRoll());
        assertNull(chances.chance(one).average());
        assertConstant(1, chances.chance(two).average());
    }

    @Test
    public void leafWithoutCountHasNoAverage() {
        LootModel.Leaf target = leaf(Prob.ALWAYS, 1, 1);
        LootChance chance = ChanceEvaluator.evaluate(table(rolled(LootCount.of(NumberExpr.constant(2)), target, leaf(Prob.ALWAYS, 1, 1)))).chance(target);

        assertNull(chance.average());
    }

    @Test
    public void averageBranchesOnCountConditions() {
        Prob killed = killed();
        NumberExpr count = NumberExpr.cond(List.of(new NumberExpr.Branch(0, NumberExpr.constant(4))), NumberExpr.constant(1));
        LootModel.Leaf target = new LootModel.Leaf(Prob.ALWAYS, NumberExpr.constant(1), 1, null, new LootCount(count, List.of(atomTooltip(killed))), (c) -> null);
        LootChance chance = ChanceEvaluator.evaluate(table(rolled(LootCount.of(NumberExpr.constant(2)), target, leaf(Prob.ALWAYS, 3, 1)))).chance(target);

        assertConstant(0.4375, chance.chance());
        assertBranches(chance.average(), List.of(2.0), 0.5);
        assertEquals(List.of(atomTooltip(killed)), chance.average().conditions());
    }

    @Test
    public void countConditionsExcludeEachOther() {
        List<TooltipNode> conditions = List.of(atomTooltip(atom("test.four")), atomTooltip(atom("test.three")));
        NumberExpr count = NumberExpr.cond(List.of(new NumberExpr.Branch(0, NumberExpr.constant(4)), new NumberExpr.Branch(1, NumberExpr.constant(3))), NumberExpr.constant(1));
        LootModel.Leaf target = new LootModel.Leaf(Prob.ALWAYS, NumberExpr.constant(1), 1, null, new LootCount(count, conditions), (c) -> null);
        LootChance chance = ChanceEvaluator.evaluate(table(pool(Prob.ALWAYS, target, leaf(Prob.ALWAYS, 1, 1)))).chance(target);

        assertBranches(chance.average(), List.of(2.0, 1.5), 0.5);
        assertEquals(conditions, chance.average().conditions());
    }

    @Test
    public void certainLeafWithFixedCountHasNoAverage() {
        NumberExpr count = NumberExpr.cond(List.of(new NumberExpr.Branch(0, NumberExpr.constant(2))), NumberExpr.constant(1));
        LootModel.Leaf conditional = new LootModel.Leaf(Prob.ALWAYS, NumberExpr.constant(1), 1, null, new LootCount(count, List.of(atomTooltip(killed()))), (c) -> null);
        LootModel.Leaf leveled = counted(1, NumberExpr.add(NumberExpr.constant(1), NumberExpr.level("minecraft:looting", 3)));
        LootModel.Leaf random = counted(1, NumberExpr.uniformInt(0, 2));
        Chances chances = ChanceEvaluator.evaluate(table(pool(Prob.ALWAYS, conditional), pool(Prob.ALWAYS, leveled), pool(Prob.ALWAYS, random)));

        assertNull(chances.chance(conditional).average());
        assertNull(chances.chance(leveled).average());
        assertConstant(1, chances.chance(random).average());
    }

    @Test
    public void averageOfLootingCountIsFormula() {
        NumberExpr looting = NumberExpr.level("minecraft:looting", 3);
        NumberExpr count = NumberExpr.add(NumberExpr.uniformInt(0, 2), NumberExpr.fn(NumberFunctions.ROUND, NumberExpr.mul(looting, NumberExpr.uniformFloat(0, 1))));
        LootModel.Leaf target = counted(1, count);
        LootChance chance = ChanceEvaluator.evaluate(table(rolled(LootCount.of(NumberExpr.constant(2)), target, leaf(Prob.ALWAYS, 1, 1)))).chance(target);

        assertFalse(chance.average().tabulated());
        assertInstanceOf(NumberExpr.Fn.class, chance.average().value());
        assertAtLevels(chance.average(), looting, 1, 1.5, 2, 2.5);
    }

    @Test
    public void averageWithoutFormulaIsTabulated() {
        NumberExpr fortune = NumberExpr.level("minecraft:fortune", 3);
        LootModel.Leaf target = counted(1, NumberExpr.max(NumberExpr.constant(0), NumberExpr.uniformInt(NumberExpr.constant(-1), fortune)));
        LootChance chance = ChanceEvaluator.evaluate(table(pool(Prob.ALWAYS, target))).chance(target);

        assertTrue(chance.average().tabulated());
        assertAtLevels(chance.average(), fortune, 0, 1.0 / 3, 0.75, 1.2);
    }

    @Test
    public void chanceOverRollsIsTabulated() {
        Prob looting = UTILS.getConditionProbability(UTILS, LootItemRandomChanceWithEnchantedBonusCondition.randomChanceAndLootingBoost(TooltipTestSuite.LOOKUP.lookupOrThrow(Registries.ENCHANTMENT), 0.25f, 0.25f).build());
        LootModel.Leaf target = leaf(looting, 1, 1);
        LootChance chance = ChanceEvaluator.evaluate(table(rolled(LootCount.of(NumberExpr.constant(2)), target))).chance(target);

        assertTrue(chance.chance().tabulated());
        assertFalse(chance.perRoll().tabulated());
    }

    @Test
    public void tagWithRollsGivesTotalAndEachAtLeastOnce() {
        LootModel.Leaf tag = leaf(Prob.ALWAYS, 1, 3);
        LootChance chance = ChanceEvaluator.evaluate(table(rolled(LootCount.of(NumberExpr.constant(2)), tag, leaf(Prob.ALWAYS, 3, 1)))).chance(tag);

        assertConstant(0.75, chance.chance());
        assertConstant(0.5, chance.perRoll());
        assertConstant(1 - 25.0 / 36, chance.each());
    }

    @Test
    public void innerRollsOnlyHidePerRoll() {
        LootModel.Leaf diamond = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Table inner = table(rolled(LootCount.of(NumberExpr.constant(3)), diamond, leaf(Prob.ALWAYS, 9, 1)));
        LootModel.SubTable reference = new LootModel.SubTable(Prob.ALWAYS, NumberExpr.constant(1), inner, null, (c, n) -> null);
        LootChance chance = ChanceEvaluator.evaluate(table(pool(Prob.ALWAYS, reference, leaf(Prob.ALWAYS, 3, 1)))).chance(diamond);

        assertConstant(0.25 * 0.271, chance.chance());
        assertNull(chance.perRoll());
    }

    @Test
    public void nestedRollsCombineAtLeastOnce() {
        LootModel.Leaf diamond = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Table inner = table(rolled(LootCount.of(NumberExpr.constant(3)), diamond, leaf(Prob.ALWAYS, 9, 1)));
        LootModel.SubTable reference = new LootModel.SubTable(Prob.ALWAYS, NumberExpr.constant(1), inner, null, (c, n) -> null);
        LootChance chance = ChanceEvaluator.evaluate(table(rolled(LootCount.of(NumberExpr.constant(2)), reference, leaf(Prob.ALWAYS, 3, 1)))).chance(diamond);

        assertConstant(1 - Math.pow(1 - 0.25 * 0.271, 2), chance.chance());
        assertConstant(0.25 * 0.271, chance.perRoll());
    }

    @Test
    public void randomPoolGuardIsTestedOncePerLoot() {
        LootModel.Leaf target = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Pool pool = new LootModel.Pool(Prob.constant(0.5), LootCount.of(NumberExpr.constant(3)), List.of(target, leaf(Prob.ALWAYS, 2, 1)), (c) -> null);
        LootChance chance = ChanceEvaluator.evaluate(table(pool)).chance(target);

        assertConstant(0.5 * (1 - 8.0 / 27), chance.chance());
        assertConstant(0.5 / 3, chance.perRoll());
    }

    @Test
    public void modifierEventIsDrawnOncePerLoot() {
        Prob event = Prob.constant(0.5);
        LootModel.Leaf effect = leaf(event, 1, 1);
        LootModel.Leaf original = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Modified modified = new LootModel.Modified(Prob.ALWAYS, event, effect, original, (m, o) -> null);
        LootModel.Leaf stone = leaf(Prob.ALWAYS, 1, 1);
        Chances chances = ChanceEvaluator.evaluate(table(rolled(LootCount.of(NumberExpr.constant(2)), modified, stone)));

        assertConstant(0.375, chances.chance(effect).chance());
        assertConstant(0.25, chances.chance(effect).perRoll());
        assertConstant(0.375, chances.chance(original).chance());
        assertConstant(0.25, chances.chance(original).perRoll());
        assertConstant(0.75, chances.chance(stone).chance());
    }

    @Test
    public void replacementConditionIsDrawnPerStack() {
        Prob event = Prob.constant(0.5);
        LootModel.Leaf effect = leaf(Prob.and(List.of(event, Prob.constant(0.5))), 1, 1);
        LootModel.Leaf original = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Modified modified = new LootModel.Modified(Prob.ALWAYS, event, effect, original, (m, o) -> null);
        Chances chances = ChanceEvaluator.evaluate(table(rolled(LootCount.of(NumberExpr.constant(2)), modified)));

        assertConstant(0.375, chances.chance(effect).chance());
        assertConstant(0.875, chances.chance(original).chance());
    }

    @Test
    public void unknownChanceMakesItsAlternativeUnknown() {
        Prob unknown = Prob.chance(NumberExpr.opaque("test:score"));
        Prob event = Prob.constant(0.5);

        for (int rolls = 1; rolls <= 2; rolls++) {
            LootModel.Leaf first = leaf(unknown, 1, 1);
            LootModel.Leaf second = leaf(Prob.ALWAYS, 1, 1);
            LootModel.Composite alternatives = new LootModel.Composite(LootModel.Mode.FIRST, Prob.ALWAYS, List.of(first, second), (c) -> null);
            LootModel.Leaf effect = leaf(Prob.and(List.of(event, unknown)), 1, 1);
            LootModel.Leaf original = leaf(Prob.ALWAYS, 1, 1);
            LootModel.Modified modified = new LootModel.Modified(Prob.ALWAYS, event, effect, original, (m, o) -> null);
            LootCount count = LootCount.of(NumberExpr.constant(rolls));
            Chances chances = ChanceEvaluator.evaluate(table(rolled(count, alternatives), rolled(count, modified)));

            for (LootModel.Leaf leaf : List.of(first, second, effect, original)) {
                assertInstanceOf(NumberExpr.Opaque.class, chances.chance(leaf).chance().value());
            }
        }
    }

    @Test
    public void modifierEventsOfOneItemAreDrawnSeparately() {
        Prob event = Prob.constant(0.5);
        LootModel.Leaf first = leaf(event, 1, 1);
        LootModel.Leaf second = leaf(event, 1, 1);
        LootModel.Leaf original = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Modified inner = new LootModel.Modified(Prob.ALWAYS, event, second, original, (m, o) -> null);
        LootModel.Modified outer = new LootModel.Modified(Prob.ALWAYS, event, first, inner, (m, o) -> null);
        Chances chances = ChanceEvaluator.evaluate(table(rolled(LootCount.of(NumberExpr.constant(3)), outer)));

        assertConstant(0.5, chances.chance(first).chance());
        assertConstant(0.25, chances.chance(second).chance());
        assertConstant(0.25, chances.chance(original).chance());
    }

    @Test
    public void additionKeepsItsOwnSingleRoll() {
        LootModel.Leaf added = counted(1, NumberExpr.constant(2));
        Modification addition = new Modification.Add(Prob.constant(0.5), table(pool(Prob.ALWAYS, added)));
        LootModel.Table modified = NodeUtils.applyModifications(UTILS, table(rolled(LootCount.of(NumberExpr.constant(3)), leaf(Prob.ALWAYS, 1, 1))), List.of(addition));
        LootChance chance = ChanceEvaluator.evaluate(modified).chance(added);

        assertConstant(0.5, chance.chance());
        assertNull(chance.perRoll());
        assertConstant(1, chance.average());
    }

    @NotNull
    private static Results evaluate(LootModel.Pool... pools) {
        return new Results(ChanceEvaluator.evaluate(table(pools)));
    }

    @NotNull
    private static LootModel.Table table(LootModel.Pool... pools) {
        return new LootModel.Table(List.of(pools), (c) -> null);
    }

    @NotNull
    private static LootModel.Pool pool(Prob guard, LootModel... entries) {
        return new LootModel.Pool(guard, List.of(entries), (c) -> null);
    }

    @NotNull
    private static LootModel.Pool rolled(LootCount rolls, LootModel... entries) {
        return new LootModel.Pool(Prob.ALWAYS, rolls, List.of(entries), (c) -> null);
    }

    @NotNull
    private static LootModel.Leaf counted(double weight, NumberExpr count) {
        return new LootModel.Leaf(Prob.ALWAYS, NumberExpr.constant(weight), 1, null, LootCount.of(count), (c) -> null);
    }

    @NotNull
    private static LootModel.Leaf leaf(Prob guard, double weight, int multiplicity) {
        return new LootModel.Leaf(guard, NumberExpr.constant(weight), multiplicity, null, null, (c) -> null);
    }

    @NotNull
    private static Prob atom(String key) {
        return Prob.atom(TooltipBuilder.keyOnly(key).build());
    }

    @NotNull
    private static Prob killed() {
        return UTILS.getConditionProbability(UTILS, LootItemKilledByPlayerCondition.killedByPlayer().build());
    }

    @NotNull
    private static Prob raining() {
        return UTILS.getConditionProbability(UTILS, WeatherCheck.weather().setRaining(true).build());
    }

    @NotNull
    private static Prob explosion() {
        return UTILS.getConditionProbability(UTILS, ExplosionCondition.survivesExplosion().build());
    }

    @NotNull
    private static TooltipNode atomTooltip(Prob atom) {
        return assertInstanceOf(Prob.Atom.class, atom).condition();
    }

    private static void assertAtLevels(LootCount count, NumberExpr level, double... expected) {
        for (int i = 0; i < expected.length; i++) {
            NumberExpr bound = count.value().bind((NumberExpr.Var) level, i);

            assertEquals(expected[i], assertInstanceOf(NumberExpr.Const.class, bound).value(), 1e-9, "level " + i);
        }
    }

    private static void assertConstant(double expected, LootCount count) {
        assertEquals(expected, assertInstanceOf(NumberExpr.Const.class, count.value()).value(), 1e-9);
    }

    private static void assertBranches(LootCount count, List<Double> branches, double otherwise) {
        NumberExpr.Cond cond = assertInstanceOf(NumberExpr.Cond.class, count.value());

        assertEquals(branches.size(), cond.branches().size());

        for (int i = 0; i < branches.size(); i++) {
            assertEquals(i, cond.branches().get(i).condition());
            assertEquals(branches.get(i), assertInstanceOf(NumberExpr.Const.class, cond.branches().get(i).value()).value(), 1e-9);
        }

        assertEquals(otherwise, assertInstanceOf(NumberExpr.Const.class, cond.otherwise()).value(), 1e-9);
    }

    private record Results(Chances chances) {
        @NotNull
        LootCount chance(LootModel.Candidate target) {
            LootChance chance = chances.chance(target);

            return chance.each() != null ? chance.each() : chance.chance();
        }
    }
}
