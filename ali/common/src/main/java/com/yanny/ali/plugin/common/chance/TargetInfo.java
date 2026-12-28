package com.yanny.ali.plugin.common.chance;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

record TargetInfo(Prob path, Set<TooltipNode> owned, Set<TooltipNode> events, Set<TooltipNode> reachable, Set<TooltipNode> siblings, List<Step> steps,
                  List<PathPool> pools, List<LootModel.Modified> modifications) {
    boolean isSingleRoll() {
        return pools.stream().allMatch(PathPool::isSingleRoll);
    }

    boolean isTopSingleRoll() {
        return pools.get(0).isSingleRoll();
    }

    boolean isInnerSingleRoll() {
        return pools.subList(1, pools.size()).stream().allMatch(PathPool::isSingleRoll);
    }

    @NotNull
    Set<TooltipNode> rollsAtoms() {
        Set<TooltipNode> found = new LinkedHashSet<>();

        pools.forEach((p) -> found.addAll(p.pool().rolls().conditions()));
        return found;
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

    record PathPool(LootModel.Pool pool, LootModel.Candidate wanted) {
        boolean isSingleRoll() {
            return pool.rolls().value().equals(NumberExpr.constant(1));
        }
    }
}
