package com.yanny.ali.test;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import com.yanny.ali.plugin.common.ChanceEvaluator;
import com.yanny.ali.plugin.server.LootCount;
import net.minecraft.world.level.storage.loot.predicates.ExplosionCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemKilledByPlayerCondition;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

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
        LootModel.SubTable reference = new LootModel.SubTable(killed, NumberExpr.constant(1), table(pool(Prob.ALWAYS, clash, match)), (c, n) -> null);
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
        assertBranches(results.get(stone), List.of(2.0 / 3, 2.0 / 3), 1);
        assertEquals(List.of(atomTooltip(killed), atomTooltip(explosion)), results.get(stone).conditions());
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
        Map<LootModel, LootCount> results = evaluate(pool(Prob.ALWAYS, looting, fortune));
        NumberExpr.Lookup outer = assertInstanceOf(NumberExpr.Lookup.class, results.get(looting).value());

        assertEquals(LOOTING, outer.index());
        assertEquals(FORTUNE, assertInstanceOf(NumberExpr.Lookup.class, outer.values().get(1)).index());
        assertEquals(NumberExpr.constant(0), outer.values().get(0));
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
        return new LootModel.Leaf(guard, NumberExpr.constant(weight), multiplicity, (c) -> null);
    }

    @NotNull
    private static Prob killed() {
        return UTILS.getConditionProbability(UTILS, LootItemKilledByPlayerCondition.killedByPlayer().build());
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
