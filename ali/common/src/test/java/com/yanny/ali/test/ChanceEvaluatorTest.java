package com.yanny.ali.test;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import com.yanny.ali.plugin.common.ChanceEvaluator;
import com.yanny.ali.plugin.server.LootCount;
import net.minecraft.world.level.storage.loot.predicates.ExplosionCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemKilledByPlayerCondition;
import net.minecraft.world.level.storage.loot.predicates.WeatherCheck;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.yanny.ali.test.TooltipTestSuite.UTILS;
import static org.junit.jupiter.api.Assertions.*;

public class ChanceEvaluatorTest {
    private static final NumberExpr.Var LOOTING = NumberExpr.level("minecraft:looting", 3);
    private static final NumberExpr.Var FORTUNE = NumberExpr.level("minecraft:fortune", 3);

    @Test
    public void multiplicityCountsEveryCandidate() {
        LootModel.Leaf tag = leaf(Prob.ALWAYS, 1, 3);
        LootModel.Leaf other = leaf(Prob.ALWAYS, 3, 1);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, tag, other));

        assertConstant(1.0 / 6, results.get(tag));
        assertConstant(0.5, results.get(other));
    }

    @Test
    public void fractionalWeights() {
        LootModel.Leaf small = leaf(Prob.ALWAYS, 0.5, 1);
        LootModel.Leaf large = leaf(Prob.ALWAYS, 1.5, 1);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, small, large));

        assertConstant(0.25, results.get(small));
        assertConstant(0.75, results.get(large));
    }

    @Test
    public void unknownChanceIsOpaque() {
        LootModel.Leaf unknown = leaf(Prob.chance(NumberExpr.opaque("test:score")), 1, 1);
        LootModel.Leaf other = leaf(Prob.ALWAYS, 1, 1);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, unknown, other));

        assertInstanceOf(NumberExpr.Opaque.class, results.get(unknown).value());
        assertInstanceOf(NumberExpr.Opaque.class, results.get(other).value());
    }

    @Test
    public void subTableGuardsClash() {
        Prob killed = killed();
        LootModel.Leaf clash = leaf(Prob.not(killed), 1, 1);
        LootModel.Leaf match = leaf(killed, 1, 1);
        LootModel.SubTable reference = new LootModel.SubTable(killed, NumberExpr.constant(1), table(pool(Prob.ALWAYS, clash, match)), null, (c, n) -> null);
        LootModel.Leaf sibling = leaf(Prob.ALWAYS, 1, 1);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, reference, sibling));

        assertConstant(0, results.get(clash));
        assertConstant(0.5, results.get(match));
        assertConstant(0.5, results.get(reference));
        assertBranches(results.get(sibling), List.of(0.5), 1);
        assertEquals(List.of(atomTooltip(killed)), results.get(sibling).conditions());
    }

    @Test
    public void requiredEventLeavesOtherEventsFalse() {
        Prob killed = killed();
        Prob explosion = explosion();
        LootModel.Leaf diamond = leaf(killed, 1, 1);
        LootModel.Leaf emerald = leaf(explosion, 1, 1);
        LootModel.Leaf stone = leaf(Prob.ALWAYS, 2, 1);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, diamond, emerald, stone));

        assertConstant(1.0 / 3, results.get(diamond));
        assertConstant(1.0 / 3, results.get(emerald));
        assertBranches(results.get(stone), List.of(0.5, 2.0 / 3, 2.0 / 3), 1);
        assertEquals(List.of(atomTooltip(killed), atomTooltip(explosion)), results.get(stone).conditions().subList(1, 3));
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
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, junk, treasure));

        assertBranches(results.get(bamboo), List.of(0.25), 0.5);
        assertEquals(List.of(atomTooltip(explosion)), results.get(bamboo).conditions());
    }

    @Test
    public void independentEventsStayUncombined() {
        Prob killed = killed();
        Prob explosion = explosion();
        LootModel.Leaf diamond = leaf(killed, 1, 1);
        LootModel.Leaf stone = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Leaf emerald = leaf(explosion, 1, 1);
        LootModel.Leaf dirt = leaf(Prob.ALWAYS, 1, 1);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, diamond, stone), pool(Prob.ALWAYS, emerald, dirt));

        assertBranches(results.get(stone), List.of(0.5), 1);
        assertBranches(results.get(dirt), List.of(0.5), 1);
    }

    @Test
    public void requirementsFollowFromEarlierAlternatives() {
        Prob layer = killed();
        Prob silk = explosion();
        LootModel.Leaf snowball = leaf(layer, 1, 1);
        LootModel.Composite withoutSilk = new LootModel.Composite(LootModel.Mode.FIRST, Prob.not(silk), List.of(snowball), (c) -> null);
        LootModel.Leaf snow = leaf(layer, 1, 1);
        LootModel.Composite alternatives = new LootModel.Composite(LootModel.Mode.FIRST, Prob.ALWAYS, List.of(withoutSilk, snow), (c) -> null);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, alternatives));

        assertConstant(1, results.get(snowball));
        assertConstant(1, results.get(snow));
    }

    @Test
    public void modifiedOriginalBranchesOnTheModifierEvent() {
        Prob killed = killed();
        LootModel.Leaf removed = leaf(killed, 3, 1);
        LootModel.Leaf stone = leaf(Prob.ALWAYS, 3, 1);
        LootModel.Composite modified = new LootModel.Composite(LootModel.Mode.MODIFIED, Prob.ALWAYS, List.of(removed, stone), (c) -> null);
        LootModel.Leaf apple = leaf(Prob.ALWAYS, 1, 1);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, modified, apple));

        assertBranches(results.get(stone), List.of(0.0), 0.75);
        assertEquals(List.of(atomTooltip(killed)), results.get(stone).conditions());
        assertConstant(0.75, results.get(removed));
        assertConstant(0.25, results.get(apple));
    }

    @Test
    public void unchangedBranchesAreDropped() {
        Prob killed = killed();
        LootModel.Leaf first = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Leaf second = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Composite group = new LootModel.Composite(LootModel.Mode.ALL, Prob.ALWAYS, List.of(first), (c) -> null);
        LootModel.Leaf guarded = leaf(killed, 0, 1);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, group, guarded, second));

        assertConstant(0.5, results.get(first));
        assertTrue(results.get(first).conditions().isEmpty());
    }

    @Test
    public void sequenceStopsAtFirstFailure() {
        LootModel.Leaf first = leaf(Prob.constant(0.5), 1, 1);
        LootModel.Leaf second = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Leaf third = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Composite sequence = new LootModel.Composite(LootModel.Mode.SEQUENCE, Prob.ALWAYS, List.of(first, second), (c) -> null);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, sequence, third));

        assertConstant(0.5 / 3, results.get(first));
        assertConstant(0.5 / 3, results.get(second));
        assertConstant(0.5 / 3 + 0.5, results.get(third));
    }

    @Test
    public void variablesNestInOrderOfAppearance() {
        LootModel.Leaf looting = leaf(Prob.chance(NumberExpr.mul(LOOTING, NumberExpr.constant(0.25))), 1, 1);
        LootModel.Leaf fortune = leaf(Prob.chance(NumberExpr.mul(FORTUNE, NumberExpr.constant(0.25))), 1, 1);
        LootModel.Leaf coin = leaf(Prob.constant(0.5), 1, 1);
        LootModel.Leaf plain = leaf(Prob.ALWAYS, 1, 1);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, looting, fortune, coin, plain));
        NumberExpr.Lookup outer = assertInstanceOf(NumberExpr.Lookup.class, results.get(plain).value());

        assertEquals(LOOTING, outer.index());
        assertEquals(FORTUNE, assertInstanceOf(NumberExpr.Lookup.class, outer.values().get(1)).index());
        assertEquals(FORTUNE, assertInstanceOf(NumberExpr.Lookup.class, outer.values().get(0)).index());
    }

    @Test
    public void ownChanceStaysFormula() {
        NumberExpr own = NumberExpr.add(NumberExpr.constant(0.025), NumberExpr.mul(LOOTING, NumberExpr.constant(0.01)));
        LootModel.Leaf skull = leaf(Prob.chance(own), 1, 1);
        LootModel.Leaf sibling = leaf(Prob.ALWAYS, 1, 1);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, skull, sibling));

        assertEquals(NumberExpr.mul(NumberExpr.constant(0.5), own), results.get(skull).value());
    }

    @Test
    public void earlierAlternativeStaysFormula() {
        NumberExpr bonus = NumberExpr.lookup(FORTUNE, List.of(NumberExpr.constant(0.1), NumberExpr.constant(0.25), NumberExpr.constant(1)), null);
        LootModel.Leaf flint = leaf(Prob.chance(bonus), 1, 1);
        LootModel.Leaf gravel = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Composite alternatives = new LootModel.Composite(LootModel.Mode.FIRST, Prob.ALWAYS, List.of(flint, gravel), (c) -> null);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, alternatives));

        assertEquals(bonus, results.get(flint).value());
        assertEquals(NumberExpr.sub(NumberExpr.constant(1), bonus), results.get(gravel).value());
    }

    @Test
    public void randomSiblingsStayFormula() {
        LootModel.Leaf looting = leaf(Prob.chance(NumberExpr.mul(LOOTING, NumberExpr.constant(0.25))), 1, 1);
        LootModel.Leaf fortune = leaf(Prob.chance(NumberExpr.mul(FORTUNE, NumberExpr.constant(0.25))), 1, 1);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, looting, fortune));
        NumberExpr formula = results.get(looting).value();

        assertInstanceOf(NumberExpr.Fn.class, formula);
        assertEquals(NumberExpr.constant(0.3125), formula.bind(LOOTING, 2).bind(FORTUNE, 3));
    }

    @Test
    public void weightRatioStaysFormula() {
        NumberExpr luck = NumberExpr.add(NumberExpr.constant(2), LOOTING);
        LootModel.Leaf target = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Leaf other = new LootModel.Leaf(Prob.ALWAYS, luck, 1, null, (c, e) -> null);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, target, other));

        assertEquals(NumberExpr.ratio(NumberExpr.constant(1), NumberExpr.add(NumberExpr.constant(1), luck)), results.get(target).value());
    }

    @Test
    public void conditionalFactorKeepsOnlyItsVariables() {
        NumberExpr own = NumberExpr.mul(LOOTING, NumberExpr.constant(0.25));
        LootModel.Leaf looting = leaf(Prob.chance(own), 1, 1);
        LootModel.Leaf fortune = leaf(Prob.chance(NumberExpr.mul(FORTUNE, NumberExpr.constant(0.25))), 1, 1);
        LootModel.Leaf first = leaf(Prob.constant(0.5), 1, 1);
        LootModel.Leaf second = leaf(Prob.constant(0.5), 1, 1);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, looting, fortune, first, second));
        NumberExpr.Fn product = assertInstanceOf(NumberExpr.Fn.class, results.get(looting).value());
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
        LootModel.Composite modified = new LootModel.Composite(LootModel.Mode.MODIFIED, Prob.ALWAYS, List.of(removed, unchanged), (c) -> null);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, sibling, modified));

        assertBranches(results.get(unchanged), List.of(0.0, 0.5, 0.0), 1);
        assertEquals(List.of(atomTooltip(killed), atomTooltip(explosion)), results.get(unchanged).conditions().subList(1, 3));
        assertBranches(results.get(removed), List.of(0.5), 1);
        assertEquals(List.of(atomTooltip(killed)), results.get(removed).conditions());
    }

    @Test
    public void unrelatedPoolsDoNotLimitCombinations() {
        LootModel.Leaf first = leaf(killed(), 1, 1);
        LootModel.Leaf second = leaf(raining(), 1, 1);
        LootModel.Leaf target = leaf(Prob.ALWAYS, 1, 1);
        LootModel.Pool unrelated = pool(Prob.ALWAYS, leaf(atom("test.p"), 1, 1), leaf(atom("test.q"), 1, 1), leaf(atom("test.r"), 1, 1), leaf(Prob.ALWAYS, 1, 1));
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, first, second, target), unrelated);

        assertBranches(results.get(target), List.of(1.0 / 3, 0.5, 0.5), 1);
    }

    @Test
    public void unknownSubTableKeepsItsLeavesUnknown() {
        LootModel.Leaf inner = leaf(Prob.ALWAYS, 1, 1);
        LootModel.SubTable reference = new LootModel.SubTable(Prob.ALWAYS, NumberExpr.constant(1), table(pool(Prob.ALWAYS, inner)), null, (c, n) -> null);
        LootModel.Leaf unknown = leaf(Prob.chance(NumberExpr.opaque("test:score")), 1, 1);
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, reference, unknown));

        assertInstanceOf(NumberExpr.Opaque.class, results.get(reference).value());
        assertInstanceOf(NumberExpr.Opaque.class, results.get(inner).value());
    }

    @Test
    public void largePoolWithEnchantedChancesStaysFast() {
        List<LootModel> entries = new ArrayList<>();

        for (int i = 0; i < 80; i++) {
            entries.add(leaf(Prob.chance(NumberExpr.add(NumberExpr.constant(0.05), NumberExpr.mul(LOOTING, NumberExpr.constant(0.01)))), 1 + i % 7, 1));
        }

        assertTimeout(Duration.ofSeconds(20), () -> ChanceEvaluator.evaluate(table(new LootModel.Pool(Prob.ALWAYS, entries, (c) -> null))));
    }

    @NotNull
    private static Map<LootModel, LootCount> evaluate(LootModel.Pool... pools) {
        return ChanceEvaluator.evaluate(table(pools));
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
    private static LootModel.Leaf leaf(Prob guard, double weight, int multiplicity) {
        return new LootModel.Leaf(guard, NumberExpr.constant(weight), multiplicity, null, (c, e) -> null);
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
}
