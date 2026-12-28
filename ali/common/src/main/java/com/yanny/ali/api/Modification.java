package com.yanny.ali.api;

import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

public sealed interface Modification permits Modification.Add, Modification.Remove, Modification.Replace {
    @NotNull
    Prob event();

    @NotNull
    Predicate<ItemStack> target();

    record Add(Prob event, LootModel.Table content) implements Modification {
        @NotNull
        @Override
        public Predicate<ItemStack> target() {
            return (stack) -> true;
        }
    }

    record Remove(Prob event, Predicate<ItemStack> target) implements Modification {}

    record Replace(Prob event, Prob perStack, Predicate<ItemStack> target, Factory factory) implements Modification {
        public Replace(Prob event, Predicate<ItemStack> target, Factory factory) {
            this(event, Prob.ALWAYS, target, factory);
        }
    }

    interface Factory {
        @Nullable
        IDataNode create(IDataNode original, LootChance chance);
    }
}
