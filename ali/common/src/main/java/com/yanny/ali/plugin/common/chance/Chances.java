package com.yanny.ali.plugin.common.chance;

import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootModel;
import org.jetbrains.annotations.NotNull;

import java.util.Map;

public final class Chances {
    private final Map<LootModel.Candidate, LootChance> chances;

    Chances(Map<LootModel.Candidate, LootChance> chances) {
        this.chances = chances;
    }

    @NotNull
    public LootChance chance(LootModel.Candidate target) {
        return chances.get(target);
    }
}
