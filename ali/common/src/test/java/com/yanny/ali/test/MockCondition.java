package com.yanny.ali.test;

import net.minecraft.world.level.storage.loot.ValidationContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

interface MockCondition extends LootItemCondition {
    @Nullable
    @Override
    default Boolean constantValue(@NotNull ConstantConditionEvaluationContext context) {
        return null;
    }

    @Override
    default void validate(@NotNull ValidationContext context) {
    }
}
