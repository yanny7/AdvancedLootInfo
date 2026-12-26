package com.yanny.ali.api;

import com.yanny.aci.api.NumberExpr;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public record LootChance(LootCount chance, @Nullable LootCount perRoll, @Nullable LootCount average, @Nullable LootCount each, @Nullable NumberExpr rolls) {
    public LootChance(LootCount chance, @Nullable LootCount perRoll, @Nullable LootCount average, @Nullable LootCount each) {
        this(chance, perRoll, average, each, null);
    }

    @NotNull
    public static LootChance of(LootCount chance) {
        return new LootChance(chance, null, null, null);
    }
}
