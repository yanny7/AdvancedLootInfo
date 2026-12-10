package com.yanny.ali.plugin.common.chance;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.Guarded;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

record TargetInfo(Prob path, Set<TooltipNode> owned, Set<TooltipNode> events, Set<TooltipNode> reachable, Set<TooltipNode> siblings, List<Step> steps) {
    @NotNull
    List<Guarded> chain() {
        return steps.stream().filter((s) -> !s.sibling()).map(Step::owner).toList();
    }

    @NotNull
    List<LootModel.Pool> pools() {
        return chain().stream().filter(LootModel.Pool.class::isInstance).map(LootModel.Pool.class::cast).toList();
    }

    boolean isSingleRoll() {
        return pools().stream().allMatch(TargetInfo::isSingleRoll);
    }

    boolean isTopSingleRoll() {
        return isSingleRoll(pools().get(0));
    }

    boolean isInnerSingleRoll() {
        List<LootModel.Pool> pools = pools();

        return pools.subList(1, pools.size()).stream().allMatch(TargetInfo::isSingleRoll);
    }

    @NotNull
    Set<TooltipNode> rollsAtoms() {
        Set<TooltipNode> found = new LinkedHashSet<>();

        pools().forEach((p) -> found.addAll(p.rolls().conditions()));
        return found;
    }

    private static boolean isSingleRoll(LootModel.Pool pool) {
        return pool.rolls().value().equals(NumberExpr.constant(1));
    }

    boolean isRelevant(TooltipNode atom) {
        if (!reachable.contains(atom)) {
            return false;
        }

        boolean modifiesTarget = events.contains(atom);
        boolean guardsTarget = owned.contains(atom);
        boolean unguardedTarget = owned.isEmpty();
        boolean outsidePool = !siblings.contains(atom);

        return modifiesTarget || guardsTarget || unguardedTarget || outsidePool;
    }
}
