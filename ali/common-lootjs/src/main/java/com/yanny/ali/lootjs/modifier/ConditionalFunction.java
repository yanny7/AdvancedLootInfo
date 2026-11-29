package com.yanny.ali.lootjs.modifier;

import com.yanny.ali.plugin.server.LootFunctionTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.functions.LootItemConditionalFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.functions.LootItemFunctionType;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

public class ConditionalFunction extends LootItemConditionalFunction {
    public final LootItemFunction function;
    public final LootItemCondition[] conditions;

    public ConditionalFunction(LootItemFunction function, LootItemCondition[] conditions) {
        super(conditions);
        this.function = function;
        this.conditions = conditions;
    }

    @NotNull
    @Override
    protected ItemStack run(@NotNull ItemStack itemStack, @NotNull LootContext lootContext) {
        return itemStack;
    }

    @NotNull
    @Override
    public LootItemFunctionType getType() {
        return LootFunctionTypes.UNUSED;
    }
}
