package com.yanny.ali.lootjs;

import com.almostreliable.lootjs.core.AbstractLootModification;
import com.almostreliable.lootjs.core.ILootAction;
import com.almostreliable.lootjs.core.ILootHandler;
import com.almostreliable.lootjs.core.LootEntry;
import com.almostreliable.lootjs.loot.action.*;
import com.mojang.datafixers.util.Either;
import com.yanny.aci.CommonLogUtils;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.ali.api.*;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.lootjs.mixin.MixinCompositeLootAction;
import com.yanny.ali.lootjs.mixin.MixinCompositeLootItemFunction;
import com.yanny.ali.lootjs.mixin.MixinModifyLootAction;
import com.yanny.ali.lootjs.mixin.MixinRemoveLootAction;
import com.yanny.ali.lootjs.mixin.MixinReplaceLootAction;
import com.yanny.ali.lootjs.modifier.ConditionalFunction;
import com.yanny.ali.lootjs.modifier.ModifiedItemFunction;
import com.yanny.ali.lootjs.node.*;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;

import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static com.yanny.ali.plugin.common.NodeUtils.getCount;

public abstract class LootModifier<T> implements ILootModifier<T> {
    protected static final Logger LOGGER = CommonLogUtils.getLogger(com.yanny.ali.Utils.MOD_ID);

    private final List<Modification> modifications = new ArrayList<>();

    public LootModifier(IServerUtils utils, AbstractLootModification byBlock) {
        List<ILootHandler> handlers = List.copyOf(((MixinCompositeLootAction) byBlock).getHandlers());
        List<LootItemCondition> conditions = new LinkedList<>();
        List<LootItemFunction> functions = new LinkedList<>();

        for (int i = 0; i < handlers.size(); i++) {
            ILootHandler handler = handlers.get(i);

            if (handler instanceof LootItemFunctionWrapperAction functionAction) {
                processFunction(utils, functionAction.getLootItemFunction(), new ArrayList<>(conditions));
                continue;
            }

            if (Utils.collectHandler(handler, conditions, functions)) {
                continue;
            }

            if (handler instanceof ILootAction lootAction) {
                processAction(utils, lootAction, new ArrayList<>(conditions), Utils.withLaterFunctions(functions, handlers, i));
            } else {
                LOGGER.warn("Unhandled handler: {} [{}]", handler, handler.getClass().getCanonicalName());
            }
        }
    }

    @NotNull
    @Override
    public List<Modification> getModifications() {
        return modifications;
    }

    private void processAction(IServerUtils utils, ILootAction action, List<LootItemCondition> conditions, List<LootItemFunction> functions) {
        Prob event = NodeUtils.getProbability(utils, conditions);

        if (action instanceof AddLootAction addLootAction) {
            modifications.add(new Modification.Add(event, AddLootNode.getModel(utils, addLootAction, functions, conditions)));
        } else if (action instanceof WeightedAddLootAction addLootAction) {
            modifications.add(new Modification.Add(event, WeightedAddLootNode.getModel(utils, addLootAction, functions, conditions)));
        } else if (action instanceof GroupedLootAction groupedLootAction) {
            modifications.add(new Modification.Add(event, GroupLootNode.getModel(utils, groupedLootAction, functions, conditions)));
        } else if (action instanceof RemoveLootAction removeLootAction) {
            modifications.add(new Modification.Remove(event, ((MixinRemoveLootAction) removeLootAction).getPredicate()));
        } else if (action instanceof ReplaceLootAction replaceLootAction) {
            MixinReplaceLootAction lootAction = (MixinReplaceLootAction) replaceLootAction;
            Modification.Factory factory = (c, chance) -> {
                if (!(c instanceof IItemNode node)) {
                    return c;
                }

                LootEntry entry = lootAction.getLootEntry();
                Either<ItemStack, TagKey<? extends ItemLike>> replacement = Utils.getEntryItem(entry);
                List<LootItemFunction> entryFunctions = Utils.resolveEntryFunctions(functions, entry);
                NumberExpr preservedCount = null;

                if (lootAction.getPreserveCount()) {
                    NumberExpr count = replacement != null ? NodeUtils.stackLimit(node.getCount(), NodeUtils.getCountLimit(replacement)) : node.getCount();

                    preservedCount = getCount(utils, replacement, count, entryFunctions).value();
                }

                List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), node.getConditions().stream()).toList();

                return Utils.getEntry(utils, entry, new LootChance(chance.chance(), chance.perRoll(), null, null), functions, allConditions, preservedCount);
            };

            modifications.add(new Modification.Replace(event, Utils.getEntryProbability(utils, lootAction.getLootEntry()), lootAction.getPredicate(), factory));
        } else if (action instanceof ModifyLootAction modifyLootAction) {
            MixinModifyLootAction lootAction = (MixinModifyLootAction) modifyLootAction;
            Modification.Factory factory = (c, chance) -> {
                if (!(c instanceof IItemNode node)) {
                    return c;
                }

                List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), node.getConditions().stream()).toList();
                List<LootItemFunction> allFunctions = new ArrayList<>(node.getFunctions());
                Either<ItemStack, TagKey<? extends ItemLike>> either = node.getItem();
                NumberExpr count = getCount(utils, either, node.getCount(), Utils.resolveFilteredFunctions(functions, either)).value();

                allFunctions.add(new ModifiedItemFunction());
                allFunctions.addAll(functions);
                return constructEither(utils, either, chance, count, allFunctions, allConditions);
            };

            modifications.add(new Modification.Replace(event, lootAction.getPredicate(), factory));
        } else {
            LOGGER.warn("Skipping unexpected loot action {}", action.getClass().getCanonicalName());
        }
    }

    private void processFunction(IServerUtils utils, LootItemFunction function, List<LootItemCondition> conditions) {
        List<LootItemFunction> functions;
        Predicate<ItemStack> predicate;

        if (function instanceof LootItemFunctionWrapperAction.CompositeLootItemFunction composite) {
            functions = ((MixinCompositeLootItemFunction) composite).getLootItemFunctions();
            predicate = ((MixinCompositeLootItemFunction) composite).getFilter();
        } else {
            functions = List.of(function);
            predicate = (itemStack) -> true;
        }

        if (functions.isEmpty()) {
            return;
        }

        Modification.Factory factory = (c, chance) -> {
            if (!(c instanceof ItemNode i) || i.getFunctions().stream().anyMatch((f) -> f == functions.get(0) || f instanceof ConditionalFunction conditional && conditional.function == functions.get(0))) {
                return c;
            }

            List<LootItemFunction> allFunctions = new ArrayList<>(i.getFunctions());
            List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), i.getConditions().stream()).toList();
            LootCount count;

            allFunctions.addAll(functions);

            if (i.getFunctions().isEmpty()) {
                count = getCount(utils, i.getItem(), i.getCount(), functions);
            } else {
                count = getCount(utils, i.getItem(), allFunctions);
            }

            TooltipBuilder tooltip = TooltipUtils.getTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, chance, count, allFunctions, allConditions);

            return new ItemNode(NodeUtils.toFloat(chance.chance().value()), count.value(), i.getItem(), tooltip.build(), allFunctions, allConditions);
        };

        modifications.add(new Modification.Replace(NodeUtils.getProbability(utils, conditions), predicate, factory));
    }

    private static IDataNode constructEither(IServerUtils utils, Either<ItemStack, TagKey<? extends ItemLike>> either, LootChance chance, NumberExpr preservedCount, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return either.map(
                (itemStack) -> new ItemStackNode(utils, itemStack, chance, true, functions, conditions, preservedCount),
                (tagKey) -> new ItemTagNode(utils, tagKey, chance, true, functions, conditions, preservedCount)
        );
    }
}
