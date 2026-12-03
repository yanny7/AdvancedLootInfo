package com.yanny.ali.plugin.common.chance;

import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.Guarded;
import com.yanny.ali.api.Prob;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Set;

record TargetInfo(Prob path, Set<TooltipNode> owned, Set<TooltipNode> events, Set<TooltipNode> reachable, Set<TooltipNode> siblings, List<Step> steps) {
    @NotNull
    List<Guarded> chain() {
        return steps.stream().filter((s) -> !s.sibling()).map(Step::owner).toList();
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
