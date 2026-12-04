package com.yanny.ali.plugin.common.chance;

import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

public final class Chances {
    private final Map<LootModel.Candidate, LootCount> chances;
    private final Map<LootModel.Leaf, LootCount> totals;

    Chances(Map<LootModel.Candidate, LootCount> chances, Map<LootModel.Leaf, LootCount> totals) {
        this.chances = chances;
        this.totals = totals;
    }

    @NotNull
    public LootCount chance(LootModel.Candidate target) {
        return chances.get(target);
    }

    @NotNull
    public LootCount total(LootModel.Leaf leaf) {
        return totals.getOrDefault(leaf, chances.get(leaf));
    }
}
