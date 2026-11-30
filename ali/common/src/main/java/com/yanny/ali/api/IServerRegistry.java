package com.yanny.ali.api;

import com.yanny.aci.api.ICoreServerRegistry;
import com.yanny.aci.api.NumberConverter;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.plugin.glm.IEntitySubPredicateResolver;
import com.yanny.ali.plugin.glm.ILootContextPreparer;
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.ali.plugin.glm.IPageResolver;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.advancements.critereon.EntitySubPredicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.providers.number.NumberProvider;
import org.apache.commons.lang3.function.TriFunction;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Supplier;

public interface IServerRegistry extends ICoreServerRegistry<IServerUtils> {
    <T extends LootPoolEntryContainer> void registerEntry(Class<T> type, EntryFactory<T> entryFactory);

    <T extends LootPoolEntryContainer> void registerEntryWeight(Class<T> type, NumberConverter<IServerUtils, T> weight);

    <T extends LootPoolEntryContainer> void registerEntryChildren(Class<T> type, BiFunction<IServerUtils, T, List<LootPoolEntryContainer>> children);

    <T extends LootPoolEntryContainer> void registerEntryExpander(Class<T> type, EntryExpander<T> expander);

    <T extends LootItemCondition> void registerConditionProbability(Class<T> type, BiFunction<IServerUtils, T, Prob> probability);

    <T extends LootPoolEntryContainer> void registerEntryTooltip(Class<T> type, BiFunction<IServerUtils, T, TooltipBuilder> getter);

    <T extends LootItemFunction> void registerFunctionTooltip(Class<T> type, BiFunction<IServerUtils, T, TooltipBuilder> getter);

    <T extends LootItemCondition> void registerConditionTooltip(Class<T> type, BiFunction<IServerUtils, T, TooltipBuilder> getter);

    <T extends Ingredient> void registerIngredientTooltip(Class<T> type, BiFunction<IServerUtils, T, TooltipBuilder> getter);

    void registerIngredientUnwrapper(Function<Ingredient, Object> unwrapper);

    <T extends NumberProvider> void registerNumberProvider(Class<T> type, NumberConverter<IServerUtils, T> converter);

    <T extends NumberProvider> void registerNumberProvider(Class<T> type, NumberConverter<IServerUtils, T> converter, NumberConverter<IServerUtils, T> intConverter);

    <T extends LootItemFunction> void registerCountModifier(Class<T> type, NumberModifier<T> modifier);

    <T extends LootItemCondition> void registerChanceModifier(Class<T> type, NumberModifier<T> modifier);

    <T extends LootItemFunction> void registerItemStackModifier(Class<T> type, TriFunction<IServerUtils, T, ItemStack, ItemStack> consumer);

    <T extends LootItemFunction> void registerFunctionUnwrapper(Class<T> type, BiFunction<IServerUtils, T, List<LootItemFunction>> unwrapper);

    <T extends LootItemCondition> void registerConditionUnwrapper(Class<T> type, BiFunction<IServerUtils, T, List<LootItemCondition>> unwrapper);

    <T> void registerPageResolver(Class<T> type, IPageResolver<T> resolver);

    <T extends EntitySubPredicate> void registerEntitySubPredicateResolver(Class<T> type, IEntitySubPredicateResolver<T> resolver);

    void registerLootContextPreparer(ILootContextPreparer preparer);

    void registerLootModifiers(Function<IServerUtils, List<ILootModifier<?>>> getter);

    void registerGlobalLootModifiers(Function<IServerUtils, List<IPageLootModifier>> getter);

    void registerEntityLootTable(EntityType<?> entityType, ResourceLocation lootTable);

    void registerLootTableReference(ResourceLocation lootTable);

    <T extends VillagerTrades.ItemListing> void registerItemListing(Class<T> type, TriFunction<IServerUtils, T, TooltipNode, IDataNode> supplier);

    void registerTrades(ResourceLocation traderId, EntityType<?> entityType, Supplier<Int2ObjectMap<VillagerTrades.ItemListing[]>> itemListings, IntFunction<TradeLevelInfo> levelInfo);

    void registerTradeOverride(BiFunction<IServerUtils, ResourceLocation, @Nullable Int2ObjectMap<TradeLevel>> override);

    @FunctionalInterface
    interface EntryExpander<T extends LootPoolEntryContainer> {
        LootModel expand(IServerUtils utils, T entry, List<LootItemFunction> functions, List<LootItemCondition> conditions);
    }

    @FunctionalInterface
    interface EntryFactory<T extends LootPoolEntryContainer> {
        IDataNode create(IServerUtils utils, T entry, NumberExpr chance, NumberExpr sumWeight, List<TooltipNode> chanceConditions, List<LootItemFunction> functions, List<LootItemCondition> conditions);
    }
}
