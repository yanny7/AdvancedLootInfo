package com.yanny.ali.api;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public record LootChance(LootCount chance, @Nullable LootCount perRoll, @Nullable LootCount average, @Nullable LootCount each) {
    @NotNull
    public static LootChance of(LootCount chance) {
        return new LootChance(chance, null, null, null);
    }
}
