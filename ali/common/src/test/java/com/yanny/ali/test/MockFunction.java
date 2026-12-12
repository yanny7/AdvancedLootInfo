package com.yanny.ali.test;

import net.minecraft.world.level.storage.loot.ValidationContext;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import org.jetbrains.annotations.NotNull;

interface MockFunction extends LootItemFunction {
    @Override
    default void validate(@NotNull ValidationContext context) {
    }
}
