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
import com.yanny.ali.lootjs.mixin.MixinCompositeLootAction;
import com.yanny.ali.lootjs.mixin.MixinCompositeLootItemFunction;
import com.yanny.ali.lootjs.mixin.MixinLootEntry;
import com.yanny.ali.lootjs.mixin.MixinModifyLootAction;
import com.yanny.ali.lootjs.mixin.MixinRemoveLootAction;
import com.yanny.ali.lootjs.mixin.MixinReplaceLootAction;
import com.yanny.ali.lootjs.modifier.ConditionalFunction;
import com.yanny.ali.lootjs.modifier.ModifiedItemFunction;
import com.yanny.ali.lootjs.node.*;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.common.nodes.ModifiedNode;
import com.yanny.ali.plugin.server.LootCount;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.PredicateManager;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.InvertedLootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;

import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static com.yanny.ali.plugin.common.NodeUtils.getChance;
import static com.yanny.ali.plugin.common.NodeUtils.getCount;
import static com.yanny.ali.plugin.common.NodeUtils.getCountLimit;

public abstract class LootModifier<T> implements ILootModifier<T> {
    protected static final Logger LOGGER = CommonLogUtils.getLogger(com.yanny.ali.Utils.MOD_ID);

    private final List<IOperation> operations = new ArrayList<>();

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
    public List<IOperation> getOperations() {
        return operations;
    }

    private void processAction(IServerUtils utils, ILootAction action, List<LootItemCondition> conditions, List<LootItemFunction> functions) {
        if (action instanceof AddLootAction addLootAction) {
            operations.add(new IOperation.AddOperation((itemStack) -> true, new AddLootNode(utils, addLootAction, functions, conditions)));
        } else if (action instanceof WeightedAddLootAction addLootAction) {
            operations.add(new IOperation.AddOperation((itemStack) -> true, new WeightedAddLootNode(utils, addLootAction, functions, conditions)));
        } else if (action instanceof GroupedLootAction groupedLootAction) {
            operations.add(new IOperation.AddOperation((itemStack) -> true, new GroupLootNode(utils, groupedLootAction, functions, conditions)));
        } else if (action instanceof RemoveLootAction removeLootAction) {
            Function<IDataNode, IDataNode> factory = (c) -> {
                if (c instanceof ItemStackNode || c instanceof ItemTagNode || c instanceof ModifiedNode) {
                    return c; // do not replace self!
                }
                if (conditions.isEmpty()) {
                    return null; // remove item
                }

                if (c instanceof ItemNode i) {
                    LootCount chance = getChance(utils, i.getConditions(), i.getChance());
                    LootCount count;

                    if (i.getFunctions().isEmpty()) {
                        count = LootCount.of(i.getCount());
                    } else {
                        count = getCount(utils, i.getFunctions());
                    }

                    List<LootItemCondition> allConditions = new LinkedList<>(i.getConditions());

                    allConditions.add(new InvertedLootItemCondition(new PredicateManager.CompositePredicate(conditions.toArray(LootItemCondition[]::new))));
                    TooltipBuilder tooltip = TooltipUtils.getTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, chance, count, getCountLimit(i.getItem()), i.getFunctions(), allConditions);
                    return new ItemNode(i.getChance(), i.getCount(), i.getItem(), tooltip.build(), i.getFunctions(), i.getConditions());
                }

                return c;
            };
            operations.add(new IOperation.RemoveOperation(((MixinRemoveLootAction) removeLootAction).getPredicate(), factory));
        } else if (action instanceof ReplaceLootAction replaceLootAction) {
            MixinReplaceLootAction lootAction = (MixinReplaceLootAction) replaceLootAction;
            Function<IDataNode, List<IDataNode>> factory = (c) -> {
                if (c instanceof ItemStackNode || c instanceof ItemTagNode || c instanceof ModifiedNode) {
                    return Collections.singletonList(c); // do not replace self!
                }

                List<IDataNode> nodes = new ArrayList<>();
                IItemNode node = (IItemNode) c;
                LootEntry entry = lootAction.getLootEntry();
                List<LootItemFunction> entryFunctions = Utils.resolveFilteredFunctions(functions, Either.left(((MixinLootEntry) entry).getItemStack()));
                NumberExpr preservedCount = lootAction.getPreserveCount() ? getCount(utils, node.getCount(), entryFunctions).value() : null;
                List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), node.getConditions().stream()).toList();

                if (!conditions.isEmpty()) {
                    nodes.add(new ModifiedNode(utils, c, Utils.getEntry(utils, entry, node.getChance(), entry.getWeight(), functions, allConditions, preservedCount)));
                } else {
                    nodes.add(Utils.getEntry(utils, entry, node.getChance(), entry.getWeight(), functions, allConditions, preservedCount));
                }

                return nodes;
            };

            operations.add(new IOperation.ReplaceOperation(lootAction.getPredicate(), factory));
        } else if (action instanceof ModifyLootAction modifyLootAction) {
            MixinModifyLootAction lootAction = (MixinModifyLootAction) modifyLootAction;
            Function<IDataNode, List<IDataNode>> factory = (c) -> {
                if (c instanceof ItemStackNode || c instanceof ItemTagNode || c instanceof ModifiedNode) {
                    return Collections.singletonList(c); // do not modify self!
                }

                List<IDataNode> nodes = new ArrayList<>();
                IItemNode node = (IItemNode) c;
                List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), node.getConditions().stream()).toList();
                List<LootItemFunction> allFunctions = new ArrayList<>(node.getFunctions());
                Either<ItemStack, TagKey<? extends ItemLike>> either = node.getItem();
                NumberExpr count = getCount(utils, node.getCount(), Utils.resolveFilteredFunctions(functions, either)).value();

                allFunctions.add(new ModifiedItemFunction());
                allFunctions.addAll(functions);

                if (!conditions.isEmpty()) {
                    nodes.add(new ModifiedNode(utils, c, constructEither(utils, either, node.getChance(), count, allFunctions, allConditions)));
                } else {
                    nodes.add(constructEither(utils, either, node.getChance(), count, allFunctions, allConditions));
                }

                return nodes;
            };

            operations.add(new IOperation.ReplaceOperation(lootAction.getPredicate(), factory));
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

        Function<IDataNode, List<IDataNode>> factory = (c) -> {
            if (!(c instanceof ItemNode i) || i.getFunctions().stream().anyMatch((f) -> f == functions.get(0) || f instanceof ConditionalFunction conditional && conditional.function == functions.get(0))) {
                return Collections.singletonList(c);
            }

            List<LootItemFunction> allFunctions = new ArrayList<>(i.getFunctions());
            List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), i.getConditions().stream()).toList();
            LootCount chance = getChance(utils, allConditions, i.getChance());
            LootCount count;

            allFunctions.addAll(functions);

            if (i.getFunctions().isEmpty()) {
                count = getCount(utils, i.getCount(), functions);
            } else {
                count = getCount(utils, allFunctions);
            }

            TooltipBuilder tooltip = TooltipUtils.getTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, chance, count, getCountLimit(i.getItem()), allFunctions, allConditions);
            ItemNode node = new ItemNode(i.getChance(), count.value(), i.getItem(), tooltip.build(), allFunctions, allConditions);

            if (conditions.isEmpty()) {
                return Collections.singletonList(node);
            }

            return Collections.singletonList(new ModifiedNode(utils, c, node));
        };

        operations.add(new IOperation.ReplaceOperation(predicate, factory));
    }

    private static IDataNode constructEither(IServerUtils utils, Either<ItemStack, TagKey<? extends ItemLike>> either, float chance, NumberExpr preservedCount, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return either.map(
                (itemStack) -> new ItemStackNode(utils, itemStack, chance, true, functions, conditions, preservedCount),
                (tagKey) -> new ItemTagNode(utils, tagKey, chance, true, functions, conditions, preservedCount)
        );
    }
}
