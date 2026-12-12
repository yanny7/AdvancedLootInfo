package com.yanny.alicompat.test;

import com.mojang.serialization.MapCodec;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.Prob;
import com.yanny.aci.api.NumberExpr;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.ClassAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IConditionProbability;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.ValidationContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public record TestCondition(float chance) implements LootItemCondition {
    @NotNull
    @Override
    public MapCodec<? extends LootItemCondition> codec() {
        return LootItemRandomChanceCondition.MAP_CODEC;
    }

    @Override
    public boolean test(LootContext context) {
        return false;
    }

    @Nullable
    @Override
    public Boolean constantValue(ConstantConditionEvaluationContext context) {
        return null;
    }

    @Override
    public void validate(ValidationContext context) {
    }

    public record Named(float chance) implements LootItemCondition {
        @NotNull
        @Override
        public MapCodec<? extends LootItemCondition> codec() {
            return LootItemRandomChanceCondition.MAP_CODEC;
        }

        @Override
        public boolean test(LootContext context) {
            return false;
        }

        @Nullable
        @Override
        public Boolean constantValue(ConstantConditionEvaluationContext context) {
            return null;
        }

        @Override
        public void validate(ValidationContext context) {
        }
    }

    public record Constructed(float chance) implements LootItemCondition {
        @NotNull
        @Override
        public MapCodec<? extends LootItemCondition> codec() {
            return LootItemRandomChanceCondition.MAP_CODEC;
        }

        @Override
        public boolean test(LootContext context) {
            return false;
        }

        @Nullable
        @Override
        public Boolean constantValue(ConstantConditionEvaluationContext context) {
            return null;
        }

        @Override
        public void validate(ValidationContext context) {
        }
    }

    public static class Accessor extends BaseAccessor<TestCondition> implements IConditionProbability {
        @FieldAccessor
        private float chance;

        public Accessor(TestCondition parent) {
            super(parent);
        }

        @Override
        public Prob getProbability(IServerUtils utils) {
            return Prob.chance(NumberExpr.constant(chance));
        }
    }

    @ClassAccessor("com.yanny.alicompat.test.TestCondition$Named")
    public static class NamedAccessor extends BaseAccessor<LootItemCondition> implements IConditionProbability {
        @FieldAccessor
        private float chance;

        public NamedAccessor(LootItemCondition parent) {
            super(parent);
        }

        @Override
        public Prob getProbability(IServerUtils utils) {
            return Prob.chance(NumberExpr.constant(chance));
        }
    }

    public static class ConstructedAccessor implements IConditionProbability {
        private final float chance;

        public ConstructedAccessor(Constructed condition) {
            chance = condition.chance();
        }

        @Override
        public Prob getProbability(IServerUtils utils) {
            return Prob.chance(NumberExpr.constant(chance));
        }
    }
}
