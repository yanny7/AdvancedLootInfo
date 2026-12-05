package com.yanny.ali.plugin.server;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.api.NumberInterval;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.Prob;
import net.minecraft.world.level.storage.loot.IntRange;
import net.minecraft.world.level.storage.loot.predicates.*;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class ConditionProbabilityUtils {
    @NotNull
    public static Prob getRandomChanceProbability(IServerUtils utils, LootItemRandomChanceCondition condition) {
        List<TooltipNode> conditions = new ArrayList<>();
        NumberExpr value = utils.convertNumber(utils, condition.chance(), conditions);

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
    public static Prob getValueCheckProbability(IServerUtils utils, ValueCheckCondition condition) {
        List<TooltipNode> conditions = new ArrayList<>();
        IntRange range = condition.range();
        NumberExpr value = utils.convertIntNumber(utils, condition.provider(), conditions);
        NumberExpr min = range.min != null ? utils.convertIntNumber(utils, range.min, conditions) : NumberExpr.constant(Double.NEGATIVE_INFINITY);
        NumberExpr max = range.max != null ? utils.convertIntNumber(utils, range.max, conditions) : NumberExpr.constant(Double.POSITIVE_INFINITY);

        if (conditions.isEmpty() && value.distribution() != null && min instanceof NumberExpr.Const(double lo) && max instanceof NumberExpr.Const(double hi)) {
            return new Prob.InRange(value, new NumberInterval(lo, hi, true, true));
        }

        return Prob.atom(utils.getConditionTooltip(utils, condition).build());
    }

    @NotNull
    public static Prob getAnyOfProbability(IServerUtils utils, AnyOfCondition condition) {
        List<Prob> terms = condition.terms.stream().map((t) -> utils.getConditionProbability(utils, t)).toList();

        if (terms.stream().anyMatch(Prob::isRandom)) {
            return Prob.or(terms);
        }

        return Prob.atom(utils.getConditionTooltip(utils, condition).build());
    }

    @NotNull
    public static Prob getInvertedProbability(IServerUtils utils, InvertedLootItemCondition condition) {
        return Prob.not(utils.getConditionProbability(utils, condition.term()));
    }
}
