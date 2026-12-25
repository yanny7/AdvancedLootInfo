package com.yanny.ali.lootjs;

import com.almostreliable.lootjs.core.entry.LootEntry;
import com.almostreliable.lootjs.loot.modifier.LootAction;
import com.almostreliable.lootjs.loot.modifier.LootModifier;
import com.almostreliable.lootjs.loot.modifier.handler.*;
import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.*;
import com.yanny.ali.lootjs.mixin.MixinDropExperienceAction;
import com.yanny.ali.lootjs.mixin.MixinExplodeAction;
import com.yanny.ali.lootjs.mixin.MixinLightningStrikeAction;
import com.yanny.ali.lootjs.modifier.CustomPlayerFunction;
import com.yanny.ali.lootjs.modifier.DropExperienceFunction;
import com.yanny.ali.lootjs.modifier.ExplodeFunction;
import com.yanny.ali.lootjs.modifier.LightningStrikeFunction;
import com.yanny.ali.lootjs.modifier.ModifiedItemFunction;
import com.yanny.ali.lootjs.modifier.PreserveComponentsFunction;
import com.yanny.ali.lootjs.node.ItemStackNode;
import com.yanny.ali.lootjs.node.ItemTagNode;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static com.yanny.ali.plugin.common.NodeUtils.getCount;

public abstract class AbstractLootModifier<T> implements ILootModifier<T> {
    protected static final Logger LOGGER = LogUtils.getLogger();

    private final List<Modification> modifications = new ArrayList<>();

    public AbstractLootModifier(IServerUtils utils, LootModifier modifier) {
        List<LootItemCondition> conditions = modifier.conditions();
        List<LootAction> actions = modifier.actions();
        List<LootItemFunction> functions = new ArrayList<>(modifier.functions());
        Prob event = NodeUtils.getProbability(utils, conditions);

        for (LootAction action : actions) {
            if (action instanceof CustomPlayerAction customPlayerAction) {
                functions.add(new CustomPlayerFunction(customPlayerAction));
            } else if (action instanceof DropExperienceAction dropExperienceAction) {
                functions.add(new DropExperienceFunction(((MixinDropExperienceAction) dropExperienceAction).getAmount()));
            } else if (action instanceof ExplodeAction explodeAction) {
                MixinExplodeAction explode = (MixinExplodeAction) explodeAction;

                functions.add(new ExplodeFunction(explode.getRadius(), explode.getMode(), explode.getFire()));
            } else if (action instanceof LightningStrikeAction lightningStrikeAction) {
                functions.add(new LightningStrikeFunction(((MixinLightningStrikeAction) lightningStrikeAction).getShouldDamageEntity()));
            }
        }

        for (LootAction action : actions) {
            switch (action) {
                case CustomPlayerAction ignoredAction -> {}
                case DropExperienceAction ignoredAction -> {}
                case ExplodeAction ignoredAction -> {}
                case LightningStrikeAction ignoredAction -> {}
                case AddLootAction addLootAction -> {
                    for (LootPoolEntryContainer entry : addLootAction.entries()) {
                        modifications.add(new Modification.Add(event, addedTable(utils.expandEntry(utils, entry, functions, conditions))));
                    }
                }
                case LootPoolAction lootPoolAction ->
                        modifications.add(new Modification.Add(event, new LootModel.Table(List.of(NodeUtils.getPoolModel(utils, lootPoolAction.pool(), functions, conditions)), List::getFirst)));
                case RemoveLootAction removeLootAction -> modifications.add(new Modification.Remove(event, removeLootAction.filter()::test));
                case ReplaceLootAction replaceLootAction -> {
                    LootEntry entry = replaceLootAction.lootEntry();
                    List<LootItemFunction> allFunctions = new ArrayList<>();

                    if (replaceLootAction.preserveComponentTypes().length > 0) {
                        allFunctions.add(new PreserveComponentsFunction(replaceLootAction.preserveComponentTypes()));
                    }

                    allFunctions.addAll(functions);

                    LootCount entryChance = Utils.getEntryChance(utils, entry);
                    Either<ItemStack, TagKey<? extends ItemLike>> replacement = Utils.getEntryItem(entry);
                    Modification.Factory factory = (c, chance) -> {
                        if (!(c instanceof IItemNode node)) {
                            return c;
                        }

                        NumberExpr preservedCount = replaceLootAction.preserveCount() ? preservedCount(utils, replacement, node.getCount(), functions) : null;
                        List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), node.getConditions().stream()).toList();

                        return Utils.getEntry(utils, entry, Utils.scaled(chance, entryChance), allFunctions, allConditions, preservedCount);
                    };

                    modifications.add(new Modification.Replace(event, replaceLootAction.filter()::test, factory));
                }
                case ModifyLootAction modifyLootAction -> {
                    Modification.Factory factory = (c, chance) -> {
                        if (!(c instanceof IItemNode node)) {
                            return c;
                        }

                        List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), node.getConditions().stream()).toList();
                        List<LootItemFunction> allFunctions = new ArrayList<>(node.getFunctions());
                        Either<ItemStack, TagKey<? extends ItemLike>> either = node.getItem();
                        NumberExpr count = getCount(utils, either, node.getCount(), functions).value();

                        allFunctions.add(new ModifiedItemFunction());
                        allFunctions.addAll(functions);
                        return constructEither(utils, either, chance, count, allFunctions, allConditions);
                    };

                    modifications.add(new Modification.Replace(event, modifyLootAction.predicate()::test, factory));
                }
                default -> LOGGER.warn("Skipping unexpected loot action {}", action.getClass().getCanonicalName());
            }
        }

        processFunctions(utils, modifier.functions(), conditions, event);
    }

    private void processFunctions(IServerUtils utils, List<LootItemFunction> functions, List<LootItemCondition> conditions, Prob event) {
        if (functions.isEmpty()) {
            return;
        }

        Modification.Factory factory = (c, chance) -> {
            if (!(c instanceof ItemNode i) || i.getFunctions().stream().anyMatch((f) -> f == functions.getFirst())) {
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

            TooltipNode tooltip = TooltipUtils.getTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, chance, count, allFunctions, allConditions).build();

            return new ItemNode(NodeUtils.toFloat(chance.chance().value()), count.value(), i.getItem(), tooltip, allFunctions, allConditions);
        };

        modifications.add(new Modification.Replace(event, (s) -> true, factory));
    }

    @NotNull
    @Override
    public List<Modification> getModifications() {
        return modifications;
    }

    @NotNull
    private static LootModel.Table addedTable(LootModel entry) {
        if (entry instanceof LootModel.Composite composite) {
            List<LootModel.Pool> pools = new ArrayList<>();
            List<Prob> preceding = new ArrayList<>();

            for (LootModel child : composite.children()) {
                List<Prob> guards = new ArrayList<>(preceding);

                guards.addFirst(composite.guard());
                pools.add(new LootModel.Pool(Prob.and(guards), List.of(added(child)), List::getFirst));

                switch (composite.mode()) {
                    case SEQUENCE -> preceding.add(passes(child));
                    case FIRST -> preceding.add(Prob.not(passes(child)));
                    case ALL -> {}
                }
            }

            return new LootModel.Table(pools, composite.factory());
        }

        return new LootModel.Table(List.of(new LootModel.Pool(Prob.ALWAYS, List.of(added(entry)), List::getFirst)), List::getFirst);
    }

    @NotNull
    private static LootModel added(LootModel entry) {
        return switch (entry) {
            case LootModel.Leaf leaf -> new LootModel.Leaf(leaf.guard(), NumberExpr.constant(1), 1, leaf.item(), leaf.count(), (chance) -> leaf.factory().create(eachAdded(leaf, chance)));
            case LootModel.SubTable subTable -> new LootModel.SubTable(subTable.guard(), NumberExpr.constant(1), subTable.table(), subTable.id(), subTable.factory());
            case LootModel.Composite composite -> new LootModel.SubTable(Prob.ALWAYS, NumberExpr.constant(1), addedTable(composite), null, (chance, node) -> node);
            case LootModel.Modified modified -> modified;
        };
    }

    @NotNull
    private static LootChance eachAdded(LootModel.Leaf leaf, LootChance chance) {
        return leaf.multiplicity() > 1 ? new LootChance(chance.chance(), chance.perRoll(), chance.average(), chance.chance(), chance.rolls()) : chance;
    }

    @NotNull
    private static NumberExpr preservedCount(IServerUtils utils, @Nullable Either<ItemStack, TagKey<? extends ItemLike>> replacement, NumberExpr count, List<LootItemFunction> functions) {
        NumberExpr preserved = getCount(utils, count, functions).value();

        return replacement != null ? NodeUtils.stackLimit(preserved, NodeUtils.getCountLimit(replacement)) : preserved;
    }

    @NotNull
    private static Prob passes(LootModel entry) {
        if (!(entry instanceof LootModel.Composite composite)) {
            return entry.guard();
        }

        List<Prob> children = composite.children().stream().map(AbstractLootModifier::passes).toList();

        return switch (composite.mode()) {
            case SEQUENCE -> Prob.and(Stream.concat(Stream.of(composite.guard()), children.stream()).toList());
            case FIRST -> Prob.and(List.of(composite.guard(), Prob.or(children)));
            case ALL -> composite.guard();
        };
    }

    private static IDataNode constructEither(IServerUtils utils, Either<ItemStack, TagKey<? extends ItemLike>> either, LootChance chance, NumberExpr preservedCount,
                                             List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return either.map(
                (itemStack) -> new ItemStackNode(utils, itemStack, chance, true, functions, conditions, preservedCount),
                (tagKey) -> new ItemTagNode(utils, tagKey, chance, true, functions, conditions, preservedCount)
        );
    }
}
