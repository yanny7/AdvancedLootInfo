package com.yanny.ali.lootjs;

import com.almostreliable.lootjs.core.ILootCondition;
import com.almostreliable.lootjs.core.ILootHandler;
import com.almostreliable.lootjs.core.LootEntry;
import com.almostreliable.lootjs.loot.action.CustomPlayerAction;
import com.almostreliable.lootjs.loot.action.DropExperienceAction;
import com.almostreliable.lootjs.loot.action.ExplodeAction;
import com.almostreliable.lootjs.loot.action.LightningStrikeAction;
import com.almostreliable.lootjs.loot.action.LootItemFunctionWrapperAction;
import com.almostreliable.lootjs.loot.condition.AndCondition;
import com.almostreliable.lootjs.loot.condition.LootItemConditionWrapper;
import com.almostreliable.lootjs.loot.condition.MainHandTableBonus;
import com.almostreliable.lootjs.loot.condition.NotCondition;
import com.almostreliable.lootjs.loot.condition.OrCondition;
import com.mojang.datafixers.util.Either;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import com.yanny.ali.lootjs.mixin.MixinAndCondition;
import com.yanny.ali.lootjs.mixin.MixinCompositeLootItemFunction;
import com.yanny.ali.lootjs.mixin.MixinDropExperienceAction;
import com.yanny.ali.lootjs.mixin.MixinExplodeAction;
import com.yanny.ali.lootjs.mixin.MixinLightningStrikeAction;
import com.yanny.ali.lootjs.mixin.MixinLootEntry;
import com.yanny.ali.lootjs.mixin.MixinLootItemConditionWrapper;
import com.yanny.ali.lootjs.mixin.MixinMainHandTableBonus;
import com.yanny.ali.lootjs.mixin.MixinNotCondition;
import com.yanny.ali.lootjs.mixin.MixinOrCondition;
import com.yanny.ali.lootjs.modifier.ConditionalFunction;
import com.yanny.ali.lootjs.modifier.CustomPlayerFunction;
import com.yanny.ali.lootjs.modifier.DropExperienceFunction;
import com.yanny.ali.lootjs.modifier.ExplodeFunction;
import com.yanny.ali.lootjs.modifier.LightningStrikeFunction;
import com.yanny.ali.lootjs.node.ItemStackNode;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.EmptyNode;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

public class Utils {
    public static IDataNode getEntry(IServerUtils utils, LootEntry entry, LootChance chance, List<LootItemFunction> functions, List<LootItemCondition> conditions, @Nullable NumberExpr preservedCount) {
        MixinLootEntry mixinLootEntry = (MixinLootEntry) entry;
        ItemStack itemStack = mixinLootEntry.getItemStack();
        List<LootItemFunction> allFunctions = resolveFilteredFunctions(Stream.concat(mixinLootEntry.getPostModifications().stream(), functions.stream()).toList(), Either.left(itemStack));
        List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), mixinLootEntry.getConditions().stream()).toList();

        if (itemStack.isEmpty()) {
            return getEmptyNode(utils, chance, allFunctions, allConditions);
        }

        return new ItemStackNode(utils, itemStack, chance, allFunctions, allConditions, preservedCount);
    }

    @NotNull
    public static LootModel.Leaf getEntryLeaf(IServerUtils utils, LootEntry entry, Prob guard, NumberExpr weight, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        MixinLootEntry mixinLootEntry = (MixinLootEntry) entry;
        ItemStack itemStack = mixinLootEntry.getItemStack();
        Either<ItemStack, TagKey<? extends ItemLike>> item = itemStack.isEmpty() ? null : Either.left(itemStack);
        LootCount count = null;

        if (item != null) {
            List<LootItemFunction> allFunctions = resolveFilteredFunctions(Stream.concat(mixinLootEntry.getPostModifications().stream(), functions.stream()).toList(), item);

            count = NodeUtils.getCount(utils, item, NumberExpr.constant(itemStack.getCount()), allFunctions);
        }

        return new LootModel.Leaf(guard, weight, 1, item, count, (chance) -> getEntry(utils, entry, chance, functions, conditions, null));
    }

    @NotNull
    public static Prob getEntryProbability(IServerUtils utils, LootEntry entry) {
        return NodeUtils.getProbability(utils, ((MixinLootEntry) entry).getConditions());
    }

    @NotNull
    public static Prob getMainHandTableBonusProbability(IServerUtils ignoredUtils, MainHandTableBonus condition) {
        MixinMainHandTableBonus tableBonus = (MixinMainHandTableBonus) condition;
        List<NumberExpr> values = new ArrayList<>();

        if (tableBonus.getValues().length == 0) {
            return Prob.ALWAYS;
        }

        for (float value : tableBonus.getValues()) {
            values.add(NumberExpr.constant(value));
        }

        return Prob.chance(NumberExpr.lookup(TooltipUtils.level(tableBonus.getEnchantment()), values, null));
    }

    @NotNull
    public static Prob getLootItemConditionWrapperProbability(IServerUtils utils, LootItemConditionWrapper condition) {
        return utils.getConditionProbability(utils, ((MixinLootItemConditionWrapper) condition).getCondition());
    }

    @NotNull
    public static Prob getNotProbability(IServerUtils utils, NotCondition condition) {
        if (((MixinNotCondition) condition).getCondition() instanceof LootItemCondition term) {
            return Prob.not(utils.getConditionProbability(utils, term));
        }

        return Prob.atom(utils.getConditionTooltip(utils, condition).build());
    }

    @NotNull
    public static Prob getOrProbability(IServerUtils utils, OrCondition condition) {
        List<Prob> terms = new ArrayList<>();

        for (ILootCondition term : ((MixinOrCondition) condition).getConditions()) {
            if (!(term instanceof LootItemCondition lootItemCondition)) {
                return Prob.atom(utils.getConditionTooltip(utils, condition).build());
            }

            terms.add(utils.getConditionProbability(utils, lootItemCondition));
        }

        if (terms.stream().anyMatch(Prob::isRandom)) {
            return Prob.or(terms);
        }

        return Prob.atom(utils.getConditionTooltip(utils, condition).build());
    }

    public static boolean collectHandler(ILootHandler handler, List<LootItemCondition> conditions, List<LootItemFunction> functions) {
        if (handler instanceof LootItemCondition lootItemCondition) {
            conditions.add(lootItemCondition);
        } else if (handler instanceof LootItemFunctionWrapperAction) {
            return true;
        } else if (handler instanceof CustomPlayerAction customPlayerAction) {
            functions.add(new CustomPlayerFunction(customPlayerAction));
        } else if (handler instanceof DropExperienceAction action) {
            functions.add(new DropExperienceFunction(((MixinDropExperienceAction) action).getAmount()));
        } else if (handler instanceof ExplodeAction action) {
            MixinExplodeAction explode = (MixinExplodeAction) action;

            functions.add(new ExplodeFunction(explode.getRadius(), explode.getMode(), explode.getFire()));
        } else if (handler instanceof LightningStrikeAction action) {
            functions.add(new LightningStrikeFunction(((MixinLightningStrikeAction) action).getShouldDamageEntity()));
        } else {
            return false;
        }

        return true;
    }

    @NotNull
    public static NumberExpr applyConditionalFunction(IServerUtils utils, ConditionalFunction function, NumberExpr count, List<TooltipNode> conditions) {
        return utils.applyCountModifier(utils, function.function, count, conditions);
    }

    @Nullable
    public static List<LootItemCondition> unwrapAndCondition(IServerUtils ignoredUtils, AndCondition condition) {
        List<LootItemCondition> conditions = new ArrayList<>();

        for (ILootCondition term : ((MixinAndCondition) condition).getConditions()) {
            if (!(term instanceof LootItemCondition lootItemCondition)) {
                return null;
            }

            conditions.add(lootItemCondition);
        }

        return conditions;
    }

    @NotNull
    public static List<LootItemFunction> withLaterFunctions(List<LootItemFunction> functions, List<ILootHandler> handlers, int index) {
        List<LootItemFunction> result = new ArrayList<>(functions);
        List<LootItemCondition> conditions = new ArrayList<>();

        for (ILootHandler handler : handlers.subList(index + 1, handlers.size())) {
            if (handler instanceof LootItemCondition condition) {
                conditions.add(condition);
            } else if (handler instanceof LootItemFunctionWrapperAction lootFunctionAction) {
                LootItemFunction function = lootFunctionAction.getLootItemFunction();

                if (conditions.isEmpty()) {
                    result.add(function);
                } else {
                    result.add(new ConditionalFunction(function, conditions.toArray(LootItemCondition[]::new)));
                }
            }
        }

        return result;
    }

    @NotNull
    public static List<LootItemFunction> resolveFilteredFunctions(List<LootItemFunction> functions, Either<ItemStack, TagKey<? extends ItemLike>> item) {
        List<LootItemFunction> result = new ArrayList<>();

        for (LootItemFunction function : functions) {
            if (function instanceof LootItemFunctionWrapperAction.CompositeLootItemFunction composite) {
                if (matchesFilter(composite, item)) {
                    result.addAll(((MixinCompositeLootItemFunction) composite).getLootItemFunctions());
                }
            } else if (function instanceof ConditionalFunction conditional && conditional.function instanceof LootItemFunctionWrapperAction.CompositeLootItemFunction composite) {
                if (matchesFilter(composite, item)) {
                    for (LootItemFunction filtered : ((MixinCompositeLootItemFunction) composite).getLootItemFunctions()) {
                        result.add(new ConditionalFunction(filtered, conditional.conditions));
                    }
                }
            } else {
                result.add(function);
            }
        }

        return result;
    }

    private static boolean matchesFilter(LootItemFunctionWrapperAction.CompositeLootItemFunction composite, Either<ItemStack, TagKey<? extends ItemLike>> item) {
        List<ItemStack> stacks = NodeUtils.resolveItems(item);

        return !stacks.isEmpty() && stacks.stream().allMatch(((MixinCompositeLootItemFunction) composite).getFilter());
    }

    @NotNull
    private static IDataNode getEmptyNode(IServerUtils utils, LootChance chance, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return new EmptyNode(NodeUtils.toFloat(chance.chance().value()), TooltipUtils.getEmptyTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, chance, functions, conditions).build());
    }
}
