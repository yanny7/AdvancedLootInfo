package com.yanny.ali.plugin.server;

import com.yanny.aci.api.NumberExpr;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.Prob;
import net.minecraft.world.level.storage.loot.predicates.*;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ConditionProbabilityUtils {
    @NotNull
    public static Prob getRandomChanceProbability(IServerUtils utils, LootItemRandomChanceCondition condition) {
        return Prob.chance(TooltipUtils.applyRandomChance(utils, condition, NumberExpr.constant(1), new ArrayList<>()));
    }

    @NotNull
    public static Prob getRandomChanceWithLootingProbability(IServerUtils utils, LootItemRandomChanceWithLootingCondition condition) {
        return Prob.chance(TooltipUtils.applyRandomChanceWithLooting(utils, condition, NumberExpr.constant(1), new ArrayList<>()));
    }

    @NotNull
    public static Prob getTableBonusProbability(IServerUtils utils, BonusLevelTableCondition condition) {
        return Prob.chance(TooltipUtils.applyTableBonus(utils, condition, NumberExpr.constant(1), new ArrayList<>()));
    }

    @NotNull
    public static Prob getAlternativeProbability(IServerUtils utils, AlternativeLootItemCondition condition) {
        List<Prob> terms = Arrays.stream(condition.terms).map((t) -> utils.getConditionProbability(utils, t)).toList();

        if (terms.stream().anyMatch(Prob::isRandom)) {
            return Prob.or(terms);
        }

        return Prob.atom(utils.getConditionTooltip(utils, condition).build());
    }

    @NotNull
    public static Prob getInvertedProbability(IServerUtils utils, InvertedLootItemCondition condition) {
        return Prob.not(utils.getConditionProbability(utils, condition.term));
    }
}
