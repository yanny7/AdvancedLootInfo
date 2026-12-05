package com.yanny.ali.plugin.server;

import com.yanny.aci.api.NumberDistribution;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.api.NumberInterval;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.Prob;
import net.minecraft.core.Holder;
import net.minecraft.world.level.storage.loot.FloatRangePredicate;
import net.minecraft.world.level.storage.loot.IntRangePredicate;
import net.minecraft.world.level.storage.loot.predicates.*;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProvider;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class ConditionProbabilityUtils {
    @NotNull
    public static Prob getRandomChanceProbability(IServerUtils utils, LootItemRandomChanceCondition condition) {
        List<TooltipNode> conditions = new ArrayList<>();
        NumberExpr value = utils.convertContextFloat(utils, condition.chance(), conditions);

        if (conditions.isEmpty()) {
            return Prob.chance(value);
        }

        return Prob.atom(utils.getConditionTooltip(utils, condition).build());
    }

    @NotNull
    public static Prob getRandomChanceWithEnchantedBonusProbability(IServerUtils utils, LootItemRandomChanceWithEnchantedBonusCondition condition) {
        return Prob.chance(TooltipUtils.getEnchantedBonusChance(utils, condition));
    }

    @NotNull
    public static Prob getTableBonusProbability(IServerUtils ignoredUtils, BonusLevelTableCondition condition) {
        if (condition.values().isEmpty()) {
            return Prob.ALWAYS;
        }

        List<NumberExpr> values = new ArrayList<>();

        for (float value : condition.values()) {
            values.add(NumberExpr.constant(value));
        }

        return Prob.chance(NumberExpr.lookup(TooltipUtils.level(condition.enchantment()), values, null));
    }

    @NotNull
    public static Prob getIntValueCheckProbability(IServerUtils utils, IntValueCheck condition) {
        List<TooltipNode> conditions = new ArrayList<>();
        NumberExpr value = utils.convertContextInt(utils, condition.value(), conditions);

        return switch (condition.range()) {
            case IntRangePredicate.Point(Holder<ContextIntProvider> point) -> {
                NumberExpr exact = utils.convertContextInt(utils, point, conditions);

                yield getInRangeProbability(utils, condition, value, exact, exact, conditions);
            }
            case IntRangePredicate.Line line -> getInRangeProbability(utils, condition, value,
                    line.min.map((min) -> utils.convertContextInt(utils, min, conditions)).orElse(NumberExpr.constant(Double.NEGATIVE_INFINITY)),
                    line.max.map((max) -> utils.convertContextInt(utils, max, conditions)).orElse(NumberExpr.constant(Double.POSITIVE_INFINITY)), conditions);
        };
    }

    @NotNull
    public static Prob getFloatValueCheckProbability(IServerUtils utils, FloatValueCheck condition) {
        List<TooltipNode> conditions = new ArrayList<>();
        NumberExpr value = utils.convertContextFloat(utils, condition.value(), conditions);

        return switch (condition.range()) {
            case FloatRangePredicate.Point(Holder<ContextFloatProvider> point) -> {
                NumberExpr exact = utils.convertContextFloat(utils, point, conditions);

                yield getInRangeProbability(utils, condition, value, exact, exact, conditions);
            }
            case FloatRangePredicate.Line line -> getInRangeProbability(utils, condition, value,
                    line.min.map((min) -> utils.convertContextFloat(utils, min, conditions)).orElse(NumberExpr.constant(Double.NEGATIVE_INFINITY)),
                    line.max.map((max) -> utils.convertContextFloat(utils, max, conditions)).orElse(NumberExpr.constant(Double.POSITIVE_INFINITY)), conditions);
        };
    }

    @NotNull
    public static Prob getAnyOfProbability(IServerUtils utils, AnyOfCondition condition) {
        List<Prob> terms = condition.terms.stream().map((t) -> getProbability(utils, t)).toList();

        if (terms.stream().anyMatch(Prob::isRandom)) {
            return Prob.or(terms);
        }

        return Prob.atom(utils.getConditionTooltip(utils, condition).build());
    }

    @NotNull
    public static Prob getInvertedProbability(IServerUtils utils, InvertedLootItemCondition condition) {
        return Prob.not(getProbability(utils, condition.term()));
    }

    public static double getConstantProbability(Prob prob) {
        return switch (prob) {
            case Prob.Const(double value) -> value;
            case Prob.Atom ignored -> Double.NaN;
            case Prob.Not(Prob term) -> 1 - getConstantProbability(term);
            case Prob.And(List<Prob> terms) -> terms.stream().mapToDouble(ConditionProbabilityUtils::getConstantProbability).reduce(1, (a, b) -> a * b);
            case Prob.Or(List<Prob> terms) -> 1 - terms.stream().mapToDouble((t) -> 1 - getConstantProbability(t)).reduce(1, (a, b) -> a * b);
            case Prob.If(Prob test, Prob onTrue, Prob onFalse) -> {
                double p = getConstantProbability(test);

                yield p * getConstantProbability(onTrue) + (1 - p) * getConstantProbability(onFalse);
            }
            case Prob.Chance(NumberExpr value) -> {
                NumberDistribution distribution = value.distribution();

                yield distribution == null ? Double.NaN : distribution.clamp(0, 1).mean();
            }
            case Prob.InRange(NumberExpr value, NumberInterval range) -> {
                NumberDistribution distribution = value.distribution();

                yield distribution == null ? Double.NaN : distribution.probability(range);
            }
        };
    }

    @NotNull
    public static Set<NumberExpr.Var> getVariables(List<Prob> probs) {
        Set<NumberExpr.Var> variables = new LinkedHashSet<>();

        for (Prob prob : probs) {
            switch (prob) {
                case Prob.Const ignored -> {
                }
                case Prob.Atom ignored -> {
                }
                case Prob.Not(Prob term) -> variables.addAll(getVariables(List.of(term)));
                case Prob.And(List<Prob> terms) -> variables.addAll(getVariables(terms));
                case Prob.Or(List<Prob> terms) -> variables.addAll(getVariables(terms));
                case Prob.If(Prob test, Prob onTrue, Prob onFalse) -> variables.addAll(getVariables(List.of(test, onTrue, onFalse)));
                case Prob.Chance(NumberExpr value) -> variables.addAll(value.vars());
                case Prob.InRange(NumberExpr value, NumberInterval ignored) -> variables.addAll(value.vars());
            }
        }

        return variables;
    }

    @NotNull
    public static Prob bind(Prob prob, NumberExpr.Var variable, double value) {
        return switch (prob) {
            case Prob.Const ignored -> prob;
            case Prob.Atom ignored -> prob;
            case Prob.Not(Prob term) -> new Prob.Not(bind(term, variable, value));
            case Prob.And(List<Prob> terms) -> new Prob.And(terms.stream().map((t) -> bind(t, variable, value)).toList());
            case Prob.Or(List<Prob> terms) -> new Prob.Or(terms.stream().map((t) -> bind(t, variable, value)).toList());
            case Prob.If(Prob test, Prob onTrue, Prob onFalse) -> new Prob.If(bind(test, variable, value), bind(onTrue, variable, value), bind(onFalse, variable, value));
            case Prob.Chance(NumberExpr expr) -> new Prob.Chance(expr.bind(variable, value));
            case Prob.InRange(NumberExpr expr, NumberInterval range) -> new Prob.InRange(expr.bind(variable, value), range);
        };
    }

    @NotNull
    private static Prob getInRangeProbability(IServerUtils utils, LootItemCondition condition, NumberExpr value, NumberExpr min, NumberExpr max, List<TooltipNode> conditions) {
        if (conditions.isEmpty() && value.distribution() != null && min instanceof NumberExpr.Const(double lo) && max instanceof NumberExpr.Const(double hi)) {
            return new Prob.InRange(value, new NumberInterval(lo, hi, true, true));
        }

        return Prob.atom(utils.getConditionTooltip(utils, condition).build());
    }

    @NotNull
    private static Prob getProbability(IServerUtils utils, Holder<LootItemCondition> condition) {
        if (condition.isBound()) {
            return utils.getConditionProbability(utils, condition.value());
        }

        return Prob.atom(utils.getValueTooltip(utils, condition).build());
    }
}
