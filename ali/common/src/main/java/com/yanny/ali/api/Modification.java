package com.yanny.ali.api;

import com.yanny.ali.plugin.server.LootCount;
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

    record Replace(Prob event, Predicate<ItemStack> target, Factory factory) implements Modification {}

    interface Factory {
        @Nullable
        IDataNode create(IDataNode original, LootCount chance);
    }
}
