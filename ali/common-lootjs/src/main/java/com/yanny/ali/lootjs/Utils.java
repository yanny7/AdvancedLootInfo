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
import com.yanny.aci.CommonLogUtils;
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
import com.yanny.ali.lootjs.node.IngredientNode;
import com.yanny.ali.lootjs.node.ItemStackNode;
import com.yanny.ali.lootjs.node.ItemTagNode;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.EmptyNode;
import com.yanny.ali.plugin.common.nodes.MissingNode;
import com.yanny.ali.plugin.server.MissingTooltipUtils;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.entries.TagEntry;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

public class Utils {
    private static final Logger LOGGER = CommonLogUtils.getLogger(com.yanny.ali.Utils.MOD_ID);

    public static IDataNode getEntry(IServerUtils utils, LootEntry entry, LootChance chance, List<LootItemFunction> functions, List<LootItemCondition> conditions, @Nullable NumberExpr preservedCount) {
        MixinLootEntry mixinLootEntry = (MixinLootEntry) entry;
        List<LootItemFunction> allFunctions = resolveEntryFunctions(Stream.concat(mixinLootEntry.getPostModifications().stream(), functions.stream()).toList(), entry);
        List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), mixinLootEntry.getConditions().stream()).toList();
        LootEntry.Generator generator = mixinLootEntry.getGenerator();

        if (generator instanceof LootEntry.ItemGenerator itemGenerator) {
            if (itemGenerator.item().isEmpty()) {
                return getEmptyNode(utils, chance, allFunctions, allConditions);
            }

            return new ItemStackNode(utils, itemGenerator.item(), chance, allFunctions, allConditions, preservedCount);
        } else if (generator instanceof LootEntry.VanillaWrappedLootEntry lootEntry) {
            LootPoolEntryContainer entryContainer = lootEntry.entry();

            if (preservedCount != null) {
                if (entryContainer instanceof LootItem lootItem) {
                    return new ItemStackNode(utils, lootItem.item.getDefaultInstance(), chance,
                            NodeUtils.getAllFunctions(lootItem, allFunctions), NodeUtils.getAllConditions(lootItem, allConditions), preservedCount);
                } else if (entryContainer instanceof TagEntry tagEntry) {
                    return new ItemTagNode(utils, tagEntry.tag, chance,
                            NodeUtils.getAllFunctions(tagEntry, allFunctions), NodeUtils.getAllConditions(tagEntry, allConditions), preservedCount);
                }
            }

            if (utils.expandEntry(utils, entryContainer, allFunctions, allConditions) instanceof LootModel.Leaf leaf) {
                return leaf.factory().create(chance);
            }

            LOGGER.warn("Unexpected wrapped entry type {}", entryContainer.getClass().getCanonicalName());
            return getMissingNode(utils, entryContainer);
        } else if (generator instanceof LootEntry.RandomIngredientGenerator ingredientGenerator) {
            return getIngredientNode(utils, ingredientGenerator.ingredient(), chance, allFunctions, allConditions, preservedCount);
        } else {
            LOGGER.warn("Unexpected generator type {}", generator.getClass().getCanonicalName());
            return getMissingNode(utils, generator);
        }
    }

    @NotNull
    public static LootModel getEntryModel(IServerUtils utils, LootEntry entry, Prob guard, NumberExpr weight, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        MixinLootEntry mixinLootEntry = (MixinLootEntry) entry;

        if (mixinLootEntry.getGenerator() instanceof LootEntry.VanillaWrappedLootEntry lootEntry) {
            List<LootItemFunction> allFunctions = resolveEntryFunctions(Stream.concat(mixinLootEntry.getPostModifications().stream(), functions.stream()).toList(), entry);
            List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), mixinLootEntry.getConditions().stream()).toList();
            LootModel inner = utils.expandEntry(utils, lootEntry.entry(), allFunctions, allConditions);

            if (inner instanceof LootModel.Leaf leaf) {
                return new LootModel.Leaf(guard, perCandidate(weight, leaf.multiplicity()), leaf.multiplicity(), leaf.item(), leaf.count(), leaf.factory());
            }

            LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, List.of(unguarded(uniform(inner))), (children) -> children.get(0));

            return new LootModel.SubTable(guard, weight, new LootModel.Table(List.of(pool), (pools) -> pools.get(0)), null, (chance, node) -> node);
        }

        Either<ItemStack, TagKey<? extends ItemLike>> item = getEntryItem(entry);
        int multiplicity = getMultiplicity(entry);
        LootCount count = null;

        if (item != null && item.left().map(ItemStack::isEmpty).orElse(false)) {
            item = null;
        }

        if (item != null) {
            List<LootItemFunction> allFunctions = resolveFilteredFunctions(Stream.concat(mixinLootEntry.getPostModifications().stream(), functions.stream()).toList(), item);
            Either<ItemStack, TagKey<? extends ItemLike>> countItem = item;

            count = item.map((stack) -> NodeUtils.getCount(utils, countItem, NumberExpr.constant(stack.getCount()), allFunctions), (tag) -> NodeUtils.getCount(utils, countItem, allFunctions));
        }

        return new LootModel.Leaf(guard, perCandidate(weight, multiplicity), multiplicity, item, count, (chance) -> getEntry(utils, entry, chance, functions, conditions, null));
    }

    @NotNull
    public static Prob getEntryProbability(IServerUtils utils, LootEntry entry) {
        MixinLootEntry mixinLootEntry = (MixinLootEntry) entry;
        Prob own = NodeUtils.getProbability(utils, mixinLootEntry.getConditions());

        if (mixinLootEntry.getGenerator() instanceof LootEntry.VanillaWrappedLootEntry lootEntry) {
            return Prob.and(List.of(own, NodeUtils.getProbability(utils, Arrays.asList(lootEntry.entry().conditions))));
        }

        return own;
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
    public static List<LootItemFunction> resolveEntryFunctions(List<LootItemFunction> functions, LootEntry entry) {
        Either<ItemStack, TagKey<? extends ItemLike>> item = getEntryItem(entry);

        return item != null ? resolveFilteredFunctions(functions, item) : functions;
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

    @Nullable
    public static Either<ItemStack, TagKey<? extends ItemLike>> getEntryItem(LootEntry entry) {
        LootEntry.Generator generator = ((MixinLootEntry) entry).getGenerator();

        if (generator instanceof LootEntry.ItemGenerator itemGenerator) {
            return Either.left(itemGenerator.item());
        } else if (generator instanceof LootEntry.VanillaWrappedLootEntry lootEntry) {
            if (lootEntry.entry() instanceof LootItem lootItem) {
                return Either.left(lootItem.item.getDefaultInstance());
            } else if (lootEntry.entry() instanceof TagEntry tagEntry) {
                return Either.right(tagEntry.tag);
            }
        } else if (generator instanceof LootEntry.RandomIngredientGenerator ingredientGenerator) {
            Ingredient ingredient = ingredientGenerator.ingredient();
            TagKey<Item> tag = getTag(ingredient);
            ItemStack[] items = ingredient.getItems();

            if (tag != null) {
                return Either.right(tag);
            } else if (items.length == 1) {
                return Either.left(items[0]);
            }
        }

        return null;
    }

    @NotNull
    private static IDataNode getIngredientNode(IServerUtils utils, Ingredient ingredient, LootChance chance, List<LootItemFunction> functions, List<LootItemCondition> conditions,
                                               @Nullable NumberExpr preservedCount) {
        ItemStack[] items = ingredient.getItems();
        TagKey<Item> tag = getTag(ingredient);

        if (items.length == 0) {
            return getEmptyNode(utils, chance, functions, conditions);
        }

        LootChance split = chance;

        if (items.length > 1 && chance.each() == null) {
            LootCount each = new LootCount(NumberExpr.div(chance.chance().value(), NumberExpr.constant(items.length)), chance.chance().conditions());

            split = new LootChance(chance.chance(), chance.perRoll(), chance.average(), each, chance.rolls());
        }

        if (tag != null) {
            return new ItemTagNode(utils, tag, split, functions, conditions, preservedCount);
        } else if (items.length == 1) {
            return new ItemStackNode(utils, items[0], chance, functions, conditions, preservedCount);
        }

        LootChance optionChance = split;
        List<IDataNode> options = Arrays.stream(items).map((item) -> (IDataNode) new ItemStackNode(utils, item, optionChance, functions, conditions, preservedCount)).toList();

        return new IngredientNode(NodeUtils.toFloat(chance.chance().value()), options);
    }

    @Nullable
    private static TagKey<Item> getTag(Ingredient ingredient) {
        if (ingredient.values.length == 1 && ingredient.values[0] instanceof Ingredient.TagValue tagValue) {
            return tagValue.tag;
        }

        return null;
    }

    private static int getMultiplicity(LootEntry entry) {
        if (((MixinLootEntry) entry).getGenerator() instanceof LootEntry.RandomIngredientGenerator generator) {
            return Math.max(1, generator.ingredient().getItems().length);
        }

        return 1;
    }

    @NotNull
    private static NumberExpr perCandidate(NumberExpr weight, int multiplicity) {
        return multiplicity > 1 && weight instanceof NumberExpr.Const c ? NumberExpr.constant(c.value() / multiplicity) : weight;
    }

    @NotNull
    private static LootModel uniform(LootModel model) {
        if (model instanceof LootModel.Leaf leaf) {
            return new LootModel.Leaf(leaf.guard(), NumberExpr.constant(1), leaf.multiplicity(), leaf.item(), leaf.count(), leaf.factory());
        } else if (model instanceof LootModel.SubTable subTable) {
            return new LootModel.SubTable(subTable.guard(), NumberExpr.constant(1), subTable.table(), subTable.id(), subTable.factory());
        } else if (model instanceof LootModel.Composite composite) {
            return new LootModel.Composite(composite.mode(), composite.guard(), composite.children().stream().map(Utils::uniform).toList(), composite.factory());
        }

        return model;
    }

    private static LootModel unguarded(LootModel model) {
        if (model instanceof LootModel.Leaf leaf) {
            return new LootModel.Leaf(Prob.ALWAYS, leaf.weight(), leaf.multiplicity(), leaf.item(), leaf.count(), leaf.factory());
        } else if (model instanceof LootModel.Composite composite) {
            return new LootModel.Composite(composite.mode(), Prob.ALWAYS, composite.children(), composite.factory());
        } else if (model instanceof LootModel.SubTable subTable) {
            return new LootModel.SubTable(Prob.ALWAYS, subTable.weight(), subTable.table(), subTable.id(), subTable.factory());
        } else if (model instanceof LootModel.Modified modified) {
            return new LootModel.Modified(Prob.ALWAYS, modified.event(), modified.effect(), modified.original(), modified.factory());
        }

        return model;
    }

    @NotNull
    private static IDataNode getEmptyNode(IServerUtils utils, LootChance chance, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return new EmptyNode(NodeUtils.toFloat(chance.chance().value()), TooltipUtils.getEmptyTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, chance, functions, conditions).build());
    }

    @NotNull
    private static IDataNode getMissingNode(IServerUtils utils, Object value) {
        return new MissingNode(MissingTooltipUtils.getMissingValueTooltip(utils, value).build());
    }
}
