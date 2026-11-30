package com.yanny.ali.lootjs.mixin;

import com.almostreliable.lootjs.loot.action.LootItemFunctionWrapperAction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;
import java.util.function.Predicate;

@Mixin(LootItemFunctionWrapperAction.CompositeLootItemFunction.class)
public interface MixinCompositeLootItemFunction {
    @Accessor
    List<LootItemFunction> getLootItemFunctions();

    @Accessor
    Predicate<ItemStack> getFilter();
}
