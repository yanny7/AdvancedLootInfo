package com.yanny.ali.plugin.server;

import com.yanny.aci.api.NumberExpr;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.Prob;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.storage.loot.predicates.*;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ConditionProbabilityUtils {
    @NotNull
    public static Prob getRandomChanceProbability(IServerUtils ignoredUtils, LootItemRandomChanceCondition condition) {
        return Prob.chance(NumberExpr.constant(condition.probability));
    }

    @NotNull
    public static Prob getRandomChanceWithLootingProbability(IServerUtils ignoredUtils, LootItemRandomChanceWithLootingCondition condition) {
        NumberExpr level = TooltipUtils.level(Enchantments.MOB_LOOTING);

        return Prob.chance(NumberExpr.add(NumberExpr.constant(condition.percent), NumberExpr.mul(level, NumberExpr.constant(condition.lootingMultiplier))));
    }

    @NotNull
    public static Prob getTableBonusProbability(IServerUtils ignoredUtils, BonusLevelTableCondition condition) {
        if (condition.values.length == 0) {
            return Prob.ALWAYS;
        }

        List<NumberExpr> values = new ArrayList<>();

        for (float value : condition.values) {
            values.add(NumberExpr.constant(value));
        }

        return Prob.chance(NumberExpr.lookup(TooltipUtils.level(condition.enchantment), values, null));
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
