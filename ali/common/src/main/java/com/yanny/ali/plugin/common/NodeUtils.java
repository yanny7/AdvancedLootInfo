package com.yanny.ali.plugin.common;

import com.mojang.datafixers.util.Either;
import com.yanny.aci.CommonLogUtils;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.api.NumberFunctions;
import com.yanny.aci.api.NumberInterval;
import com.yanny.aci.manager.ManagedRegistry;
import com.yanny.aci.number.NumberEvaluator;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.Utils;
import com.yanny.ali.api.*;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.nodes.*;
import com.yanny.ali.plugin.server.EntryTooltipUtils;
import com.yanny.ali.plugin.server.MissingTooltipUtils;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.*;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

public class NodeUtils {
    private static final Logger LOGGER = CommonLogUtils.getLogger(Utils.MOD_ID);
    private static final Set<String> FAILED_MODIFICATIONS = new HashSet<>();
    private static final ThreadLocal<Set<Identifier>> EXPANDING_TABLES = ThreadLocal.withInitial(HashSet::new);

    @NotNull
    public static LootTableNode getLootTableNode(IServerUtils utils, List<Modification> modifications) {
        LootModel.Table empty = new LootModel.Table(List.of(), (children) -> new LootTableNode(children, TooltipUtils.getLootTableTooltip().build()));

        return getLootTableNode(utils, empty, modifications);
    }

    @NotNull
    public static LootTableNode getLootTableNode(IServerUtils utils, LootTable entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return getLootTableNode(utils, getTableModel(utils, entry, functions, conditions), List.of());
    }

    @NotNull
    public static LootTableNode getLootTableNode(IServerUtils utils, LootModel.Table model, List<Modification> modifications) {
        return (LootTableNode) ModelNodeBuilder.build(applyModifications(utils, model, modifications));
    }

    @NotNull
    public static LootModel.Table applyModifications(IServerUtils utils, LootModel.Table table, List<Modification> modifications) {
        if (modifications.isEmpty()) {
            return table;
        }

        List<LootModel.Pool> pools = new ArrayList<>(table.pools());
        List<LootModel.Pool> added = new ArrayList<>();

        for (Modification modification : modifications) {
            if (modification instanceof Modification.Add add) {
                LootModel.SubTable content = new LootModel.SubTable(add.event(), NumberExpr.constant(1), add.content(), null, (chance, node) -> node);

                added.add(new LootModel.Pool(Prob.ALWAYS, List.of(content), (children) -> children.getFirst()));
            } else {
                Predicate<ItemStack> target = guarded(modification, modification.target());

                pools.replaceAll((pool) -> new LootModel.Pool(pool.guard(), pool.rolls(), modifyEntries(utils, pool.entries(), modification, target), pool.factory()));
            }
        }

        pools.addAll(added);
        return new LootModel.Table(pools, table.factory());
    }

    @NotNull
    public static LootModel.Table getTableModel(IServerUtils utils, LootTable table, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = Stream.concat(unwrapFunctions(utils, table.modifier).stream(), functions.stream()).toList();
        List<LootModel.Pool> pools = table.pools.stream().map((p) -> getPoolModel(utils, p, allFunctions, conditions)).toList();

        return new LootModel.Table(pools, (children) -> new LootTableNode(children, TooltipUtils.getLootTableTooltip().build()));
    }

    @NotNull
    public static LootModel.Pool getPoolModel(IServerUtils utils, LootPool pool, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = Stream.concat(unwrapFunctions(utils, pool.modifier).stream(), functions.stream()).toList();
        List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), unwrapConditions(utils, pool.condition).stream()).toList();
        List<LootModel> entries = pool.entries.stream().map((e) -> utils.expandEntry(utils, e, allFunctions, allConditions)).toList();
        List<TooltipNode> rollConditions = new ArrayList<>();
        LootCount rolls = new LootCount(TooltipUtils.rolls(utils, pool.rolls, pool.bonusRolls, rollConditions), rollConditions);

        return new LootModel.Pool(getProbability(utils, pool.condition), rolls, entries,
                (children) -> new LootPoolNode(children, TooltipUtils.getLootPoolTooltip(rolls).build()));
    }

    @NotNull
    public static IDataNode getEntryNode(IServerUtils utils, LootPoolEntryContainer entry) {
        LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, List.of(utils.expandEntry(utils, entry, List.of(), List.of())), (children) -> children.getFirst());

        return ModelNodeBuilder.build(new LootModel.Table(List.of(pool), (pools) -> pools.getFirst()));
    }

    @NotNull
    public static LootModel getItemModel(IServerUtils utils, LootItem entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return getItemModel(utils, entry, 1, (f) -> Either.left(TooltipUtils.getItemStack(utils, entry.item.value().getDefaultInstance(), f)), functions, conditions);
    }

    @NotNull
    public static LootModel getTagModel(IServerUtils utils, TagEntry entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        Optional<TagKey<Item>> tag = entry.tag.unwrapKey();

        if (tag.isPresent()) {
            return getItemModel(utils, entry, entry.expand ? entry.tag.size() : 1, (f) -> Either.right(tag.get()), functions, conditions);
        } else if (entry.tag.size() == 1) {
            return getItemModel(utils, entry, 1, (f) -> Either.left(TooltipUtils.getItemStack(utils, entry.tag.get(0).value().getDefaultInstance(), f)), functions, conditions);
        }

        List<LootItemFunction> allFunctions = getAllFunctions(utils, entry, functions);
        List<LootItemCondition> allConditions = getAllConditions(utils, entry, conditions);
        Prob guard = getProbability(utils, entry.condition);
        Function<List<IDataNode>, IDataNode> group = (children) -> new GroupNode(new ArrayList<>(children), TooltipUtils.getGroupTooltip().build());
        List<LootModel.Leaf> items = entry.tag.stream()
                .map((item) -> getItemLeaf(utils, entry, entry.expand ? Prob.ALWAYS : guard, 1, (f) -> Either.left(TooltipUtils.getItemStack(utils, item.value().getDefaultInstance(), f)), allFunctions, allConditions))
                .toList();

        if (entry.expand) {
            return new LootModel.Composite(LootModel.Mode.ALL, guard, List.copyOf(items), group);
        }

        NumberInterval limit = items.stream().map((item) -> getCountLimit(Objects.requireNonNull(item.item()))).filter(Objects::nonNull).max(Comparator.comparingDouble(NumberInterval::hi)).orElse(null);

        return new LootModel.Leaf(guard, getWeight(entry), 1, null, getLimitedCount(utils, limit, NumberExpr.constant(1), allFunctions),
                (chance) -> group.apply(items.stream().map((item) -> item.factory().create(chance)).filter(Objects::nonNull).toList()));
    }

    @NotNull
    public static LootModel getItemModel(IServerUtils utils, UniformContainerBase entry, int multiplicity, Function<List<LootItemFunction>, Either<ItemStack, TagKey<? extends ItemLike>>> itemGetter,
                                         List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return getItemLeaf(utils, entry, getProbability(utils, entry.condition), multiplicity, itemGetter, getAllFunctions(utils, entry, functions), getAllConditions(utils, entry, conditions));
    }

    @NotNull
    private static LootModel.Leaf getItemLeaf(IServerUtils utils, UniformContainerBase entry, Prob guard, int multiplicity, Function<List<LootItemFunction>, Either<ItemStack, TagKey<? extends ItemLike>>> itemGetter,
                                              List<LootItemFunction> allFunctions, List<LootItemCondition> allConditions) {
        Either<ItemStack, TagKey<? extends ItemLike>> either = itemGetter.apply(allFunctions);
        LootCount count = getCount(utils, either, allFunctions);
        boolean empty = either.left().isPresent() && either.left().get().isEmpty();

        return new LootModel.Leaf(guard, getWeight(entry), multiplicity, either, empty ? null : count, (chance) -> {
            TooltipNode tooltip = TooltipUtils.getTooltip(utils, entry.quality, chance, count, allFunctions, allConditions).build();

            if (empty) {
                return new EmptyNode(toFloat(chance.chance().value()), tooltip);
            }

            return new ItemNode(toFloat(chance.chance().value()), count.value(), either, tooltip, allFunctions, allConditions);
        });
    }

    @NotNull
    public static LootModel getDynamicModel(IServerUtils utils, DynamicLoot entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = getAllFunctions(utils, entry, functions);
        List<LootItemCondition> allConditions = getAllConditions(utils, entry, conditions);

        return new LootModel.Leaf(getProbability(utils, entry.condition), getWeight(entry), 1, null, null,
                (chance) -> new DynamicNode(toFloat(chance.chance().value()), TooltipUtils.getDynamicTooltip(utils, entry.quality, chance, allFunctions, allConditions).build()));
    }

    @NotNull
    public static LootModel getSlotModel(IServerUtils utils, SlotLoot entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = getAllFunctions(utils, entry, functions);
        List<LootItemCondition> allConditions = getAllConditions(utils, entry, conditions);

        return new LootModel.Leaf(getProbability(utils, entry.condition), getWeight(entry), 1, null, null,
                (chance) -> new SlotNode(toFloat(chance.chance().value()), EntryTooltipUtils.getSlotTooltip(utils, entry.slotSource.value(), entry.quality, chance, allFunctions, allConditions).build()));
    }

    @NotNull
    public static LootModel getEmptyModel(IServerUtils utils, EmptyLootItem entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return getEmptyLeaf(utils, entry, getAllFunctions(utils, entry, functions), getAllConditions(utils, entry, conditions));
    }

    @NotNull
    public static LootModel getGroupModel(IServerUtils utils, EntryGroup entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return getCompositeModel(utils, entry, LootModel.Mode.ALL, functions, conditions, (children) -> new GroupNode(children, TooltipUtils.getGroupTooltip().build()));
    }

    @NotNull
    public static LootModel getSequenceModel(IServerUtils utils, SequentialEntry entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return getCompositeModel(utils, entry, LootModel.Mode.SEQUENCE, functions, conditions, (children) -> new SequenceNode(children, TooltipUtils.getSequentialTooltip().build()));
    }

    @NotNull
    public static LootModel getAlternativesModel(IServerUtils utils, AlternativesEntry entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return getCompositeModel(utils, entry, LootModel.Mode.FIRST, functions, conditions, (children) -> new AlternativesNode(children, TooltipUtils.getAlternativesTooltip().build()));
    }

    @NotNull
    public static LootModel getReferenceModel(IServerUtils utils, NestedLootTable entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = getAllFunctions(utils, entry, functions);
        List<LootItemCondition> allConditions = getAllConditions(utils, entry, conditions);

        Prob guard = getProbability(utils, entry.condition);
        NumberExpr weight = getWeight(entry);
        LootModel.SubTableFactory factory = (chance, node) -> new ReferenceNode(List.of(node), toFloat(chance.chance().value()), TooltipUtils.getReferenceTooltip(entry, chance).build());

        if (entry.value.size() == 1) {
            return getReferenceModel(utils, entry.value.get(0), guard, weight, allFunctions, allConditions, factory);
        } else if (entry.expand) {
            List<LootModel> children = entry.value.stream().map((holder) -> getReferenceModel(utils, holder, Prob.ALWAYS, weight, allFunctions, allConditions, factory)).toList();

            return new LootModel.Composite(LootModel.Mode.ALL, guard, children, (nodes) -> new GroupNode(new ArrayList<>(nodes), TooltipUtils.getGroupTooltip().build()));
        }

        List<LootModel.Pool> pools = entry.value.stream()
                .map((holder) -> new LootModel.Pool(Prob.ALWAYS, List.of(getReferenceModel(utils, holder, Prob.ALWAYS, NumberExpr.constant(1), allFunctions, allConditions, (chance, node) -> node)), (children) -> children.getFirst()))
                .toList();
        LootModel.Table tables = new LootModel.Table(pools, (nodes) -> new GroupNode(new ArrayList<>(nodes), TooltipUtils.getGroupTooltip().build()));

        return new LootModel.SubTable(guard, weight, tables, null,
                (chance, node) -> new ReferenceNode(new ArrayList<>(((ListNode) node).nodes()), toFloat(chance.chance().value()), TooltipUtils.getReferenceTooltip(entry, chance).build()));
    }

    @NotNull
    private static LootModel getReferenceModel(IServerUtils utils, Holder<LootTable> holder, Prob guard, NumberExpr weight, List<LootItemFunction> functions,
                                               List<LootItemCondition> conditions, LootModel.SubTableFactory factory) {
        return holder.unwrapKey()
                .map((key) -> getReferenceModel(utils, key.identifier(), guard, weight, functions, conditions, factory))
                .orElseGet(() -> new LootModel.SubTable(guard, weight, getTableModel(utils, holder.value(), functions, conditions), null, factory));
    }

    @NotNull
    public static LootModel getReferenceModel(IServerUtils utils, Identifier table, Prob guard, NumberExpr weight, List<LootItemFunction> functions,
                                              List<LootItemCondition> conditions, LootModel.SubTableFactory factory) {
        return getReferencedTable(utils, table, functions, conditions).map(
                (model) -> new LootModel.SubTable(guard, weight, model, table, factory),
                (missing) -> new LootModel.Leaf(guard, weight, 1, null, null, (chance) -> factory.create(chance, missing))
        );
    }

    @NotNull
    private static List<LootModel> modifyEntries(IServerUtils utils, List<LootModel> entries, Modification modification, Predicate<ItemStack> target) {
        return entries.stream().map((e) -> modifyEntry(utils, e, modification, target)).toList();
    }

    @NotNull
    private static LootModel modifyEntry(IServerUtils utils, LootModel entry, Modification modification, Predicate<ItemStack> target) {
        if (entry instanceof LootModel.Leaf leaf) {
            return leaf.item() != null && matches(leaf.item(), target) ? modifyLeaf(utils, leaf, modification) : leaf;
        } else if (entry instanceof LootModel.Composite composite) {
            return new LootModel.Composite(composite.mode(), composite.guard(), modifyEntries(utils, composite.children(), modification, target), composite.factory());
        } else if (entry instanceof LootModel.Modified modified) {
            return new LootModel.Modified(modified.guard(), modified.event(), modified.effect(), modifyEntry(utils, modified.original(), modification, target), modified.factory());
        }

        LootModel.SubTable subTable = (LootModel.SubTable) entry;
        List<LootModel.Pool> pools = subTable.table().pools().stream()
                .map((pool) -> new LootModel.Pool(pool.guard(), pool.rolls(), modifyEntries(utils, pool.entries(), modification, target), pool.factory()))
                .toList();

        return new LootModel.SubTable(subTable.guard(), subTable.weight(), new LootModel.Table(pools, subTable.table().factory()), subTable.id(), subTable.factory());
    }

    @NotNull
    private static LootModel modifyLeaf(IServerUtils utils, LootModel.Leaf leaf, Modification modification) {
        LootModel.Leaf original = new LootModel.Leaf(Prob.ALWAYS, leaf.weight(), leaf.multiplicity(), leaf.item(), leaf.count(), leaf.factory());
        Prob guard = modification instanceof Modification.Replace replace ? Prob.and(List.of(replace.event(), replace.perStack())) : modification.event();
        boolean always = guard.equals(Prob.ALWAYS);
        LootModel.Leaf effect;

        if (modification instanceof Modification.Replace replace) {
            Modification.Factory factory = replace.factory();

            effect = new LootModel.Leaf(guard, leaf.weight(), leaf.multiplicity(), null, null, (chance) -> {
                IDataNode node = leaf.factory().create(chance);

                if (node == null) {
                    return null;
                }

                try {
                    return factory.create(node, chance);
                } catch (Throwable e) {
                    logFailedModification(factory, e);
                    return node;
                }
            });
        } else {
            effect = new LootModel.Leaf(guard, leaf.weight(), leaf.multiplicity(), null, null, (chance) -> null);
        }

        return new LootModel.Modified(leaf.guard(), modification.event(), effect, original, (modified, unchanged) -> {
            if (always || unchanged == null) {
                return modified;
            } else if (modified == null) {
                return unchanged;
            }

            return new ModifiedNode(utils, unchanged, modified);
        });
    }

    private static boolean matches(Either<ItemStack, TagKey<? extends ItemLike>> item, Predicate<ItemStack> target) {
        return item.map(target::test, (tag) -> {
            List<ItemStack> stacks = resolveItems(Either.right(tag));

            return !stacks.isEmpty() && stacks.stream().allMatch(target);
        });
    }

    @NotNull
    public static NumberExpr getWeight(UniformContainerBase entry) {
        if (entry.quality == 0) {
            return NumberExpr.constant(Math.max(0, entry.weight));
        }

        return TooltipUtils.luckBased(NumberExpr.constant(entry.weight), NumberExpr.constant(entry.quality));
    }

    @NotNull
    public static LootModel getMissingModel(IServerUtils utils, LootPoolEntryContainer entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        TooltipNode tooltip = MissingTooltipUtils.getMissingEntryTooltip(utils, entry).build();

        if (entry instanceof CompositeEntryBase composite) {
            return getCompositeModel(utils, composite, LootModel.Mode.ALL, functions, conditions, (children) -> new MissingNode(tooltip));
        }

        NumberExpr weight = entry instanceof UniformContainerBase singleton ? getWeight(singleton) : NumberExpr.constant(0);

        return new LootModel.Leaf(getProbability(utils, entry.condition), weight, 1, null, null, (chance) -> new MissingNode(tooltip));
    }

    @NotNull
    private static LootModel getEmptyLeaf(IServerUtils utils, UniformContainerBase entry, List<LootItemFunction> allFunctions, List<LootItemCondition> allConditions) {
        return new LootModel.Leaf(getProbability(utils, entry.condition), getWeight(entry), 1, null, null,
                (chance) -> new EmptyNode(toFloat(chance.chance().value()), TooltipUtils.getEmptyTooltip(utils, entry.quality, chance, allFunctions, allConditions).build()));
    }

    @NotNull
    private static LootModel getCompositeModel(IServerUtils utils, CompositeEntryBase entry, LootModel.Mode mode, List<LootItemFunction> functions, List<LootItemCondition> conditions,
                                               Function<List<IDataNode>, IDataNode> factory) {
        List<LootItemFunction> allFunctions = getAllFunctions(utils, entry, functions);
        List<LootItemCondition> allConditions = getAllConditions(utils, entry, conditions);
        List<LootModel> children = entry.children.stream().map((c) -> utils.expandEntry(utils, c, allFunctions, allConditions)).toList();

        return new LootModel.Composite(mode, getProbability(utils, entry.condition), children, factory);
    }

    @NotNull
    private static Either<LootModel.Table, IDataNode> getReferencedTable(IServerUtils utils, Identifier table, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        LootTable lootTable = utils.getReferencedLootTable(Either.left(table));

        if (lootTable == null) {
            return Either.right(getMissingReferenceNode(utils, table, Lang.Error.MISSING_REFERENCE));
        }

        Set<Identifier> expanding = EXPANDING_TABLES.get();

        if (!expanding.add(table)) {
            return Either.right(getMissingReferenceNode(utils, table, Lang.Error.RECURSIVE_REFERENCE));
        }

        boolean nested = expanding.size() > 1;

        try {
            if (nested) {
                return Either.left(getTableModel(utils, lootTable, functions, conditions));
            }

            return Either.left(ScanCache.subTable(table, functions, conditions, () -> getTableModel(utils, lootTable, functions, conditions)));
        } finally {
            expanding.remove(table);
        }
    }

    @NotNull
    private static IDataNode getMissingReferenceNode(IServerUtils utils, Identifier table, Lang.Error reason) {
        return new MissingReferenceNode(TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, table).build(Lang.Value.LOOT_TABLE)), reason).build());
    }

    public static float toFloat(NumberExpr chance) {
        NumberExpr value = chance.bind(TooltipUtils.luck(), 0);

        if (value instanceof NumberExpr.Const(double value1)) {
            return (float) value1;
        }

        NumberInterval bounds = NumberEvaluator.bounds(value);

        return bounds.isBounded() ? (float) ((bounds.lo() + bounds.hi()) / 2) : 0;
    }

    @Unmodifiable
    @NotNull
    public static List<LootItemCondition> getAllConditions(IServerUtils utils, LootPoolEntryContainer entry, List<LootItemCondition> conditions) {
        return Stream.concat(conditions.stream(), unwrapConditions(utils, entry.condition).stream()).toList();
    }

    @Unmodifiable
    @NotNull
    public static List<LootItemFunction> getAllFunctions(IServerUtils utils, LootPoolEntryContainer entry, List<LootItemFunction> functions) {
        return Stream.concat(unwrapFunctions(utils, entry.modifier).stream(), functions.stream()).toList();
    }

    @Unmodifiable
    @NotNull
    public static List<LootItemCondition> unwrapConditions(IServerUtils utils, Optional<Holder<LootItemCondition>> condition) {
        return condition.filter(Holder::isBound).map((c) -> List.copyOf(utils.unwrapCondition(utils, c.value()))).orElse(List.of());
    }

    @Unmodifiable
    @NotNull
    public static List<LootItemFunction> unwrapFunctions(IServerUtils utils, Optional<Holder<LootItemFunction>> modifier) {
        return modifier.filter(Holder::isBound).map((f) -> List.copyOf(utils.unwrapFunction(utils, f.value()))).orElse(List.of());
    }

    /** Condition types listed in {@code ignoredPredicateConditions} don't count as predicates. */
    public static boolean hasPredicates(IServerUtils utils, List<LootItemCondition> conditions) {
        List<Identifier> ignored = utils.getConfiguration().ignoredPredicateConditions;

        return conditions.stream()
                .flatMap((c) -> utils.unwrapCondition(utils, c).stream())
                .anyMatch((c) -> !ignored.contains(BuiltInRegistries.LOOT_CONDITION_TYPE.getKey(c.codec())));
    }

    @NotNull
    public static LootCount getCount(IServerUtils utils, List<LootItemFunction> functions) {
        return getCount(utils, null, NumberExpr.constant(1), functions);
    }

    @NotNull
    public static LootCount getCount(IServerUtils utils, NumberExpr baseCount, List<LootItemFunction> functions) {
        return getCount(utils, null, baseCount, functions);
    }

    @NotNull
    public static LootCount getCount(IServerUtils utils, @Nullable Either<ItemStack, TagKey<? extends ItemLike>> item, List<LootItemFunction> functions) {
        return getCount(utils, item, NumberExpr.constant(1), functions);
    }

    @NotNull
    public static LootCount getCount(IServerUtils utils, @Nullable Either<ItemStack, TagKey<? extends ItemLike>> item, NumberExpr baseCount, List<LootItemFunction> functions) {
        return getLimitedCount(utils, item != null ? getCountLimit(item) : null, baseCount, functions);
    }

    @NotNull
    private static LootCount getLimitedCount(IServerUtils utils, @Nullable NumberInterval limit, NumberExpr baseCount, List<LootItemFunction> functions) {
        List<TooltipNode> conditions = new ArrayList<>();
        NumberExpr count = baseCount;

        for (LootItemFunction function : functions) {
            count = utils.applyCountModifier(utils, function, count, conditions);
        }

        return new LootCount(count.transform((e) -> isStackLimit(e) ? stackLimit(((NumberExpr.Fn) e).args().get(0), limit) : e), conditions);
    }

    @Nullable
    public static NumberInterval getCountLimit(ItemStack item) {
        return item.isEmpty() ? null : NumberInterval.closed(0, item.getMaxStackSize());
    }

    @Nullable
    public static NumberInterval getCountLimit(Either<ItemStack, TagKey<? extends ItemLike>> item) {
        if (item.left().isPresent()) {
            return getCountLimit(item.left().get());
        }

        int maxStackSize = resolveItems(item).stream().mapToInt(ItemStack::getMaxStackSize).max().orElse(0);

        return maxStackSize > 0 ? NumberInterval.closed(0, maxStackSize) : null;
    }

    private static boolean isStackLimit(NumberExpr expr) {
        return expr instanceof NumberExpr.Fn fn && fn.id().equals(NumberFunctions.MIN) && fn.args().size() == 2 && fn.args().get(1).equals(TooltipUtils.maxStack());
    }

    @NotNull
    public static NumberExpr stackLimit(NumberExpr count, @Nullable NumberInterval limit) {
        if (limit == null || count.bounds().hi() <= limit.hi()) {
            return count;
        }

        return NumberExpr.min(count, NumberExpr.constant(limit.hi()));
    }

    @NotNull
    public static Prob getProbability(IServerUtils utils, Optional<Holder<LootItemCondition>> condition) {
        return getProbability(utils, condition.filter(Holder::isBound).map((c) -> List.of(c.value())).orElse(List.of()));
    }

    @NotNull
    public static Prob getProbability(IServerUtils utils, List<LootItemCondition> conditions) {
        return Prob.and(conditions.stream().map((c) -> utils.getConditionProbability(utils, c)).toList());
    }

    public static void clearFailedModifications() {
        FAILED_MODIFICATIONS.clear();
    }

    @NotNull
    private static Predicate<ItemStack> guarded(Object modification, Predicate<ItemStack> predicate) {
        return (stack) -> {
            try {
                return predicate.test(stack);
            } catch (Throwable e) {
                logFailedModification(modification, e);
                return false;
            }
        };
    }

    private static void logFailedModification(Object modification, Throwable e) {
        String name = ManagedRegistry.classKeyName(modification.getClass());

        if (FAILED_MODIFICATIONS.add(name)) {
            LOGGER.warn("Failed to apply loot modification {}, skipping it: {}", name, e.getMessage(), e);
        }
    }

    public static void replaceEmptyItems(IDataNode node) {
        if (node instanceof ListNode listNode) {
            listNode.nodes().replaceAll((n) -> {
                if (n instanceof IItemNode itemNode && itemNode.getItem().left().filter(ItemStack::isEmpty).isPresent()) {
                    return new EmptyNode(n.getChance(), n.getTooltip());
                }

                replaceEmptyItems(n);
                return n;
            });
        }
    }

    /**
     * The stacks an {@link IItemNode} stands for, resolved against the current registry - a tag becomes its members,
     * an empty stack becomes nothing. The returned list is mutable, so that {@link IItemNode#retainItems} can narrow
     * it in place.
     */
    @NotNull
    public static List<ItemStack> resolveItems(Either<ItemStack, TagKey<? extends ItemLike>> item) {
        return new ArrayList<>(item.map(
                (stack) -> stack.isEmpty() ? Collections.emptyList() : List.of(stack),
                NodeUtils::toItemStacks
        ));
    }

    @NotNull
    private static <T extends ItemLike> List<ItemStack> toItemStacks(TagKey<? extends ItemLike> tag) {
        Optional<? extends Holder.Reference<? extends Registry<?>>> registry = BuiltInRegistries.REGISTRY.get(tag.registry().identifier());

        if (registry.isPresent()) {
            //noinspection unchecked
            Holder.Reference<? extends Registry<T>> reference = (Holder.Reference<? extends Registry<T>>) registry.get();
            //noinspection unchecked
            return reference
                    .value()
                    .get((TagKey<T>) tag)
                    .map((holders) -> holders.stream().map((h) -> h.value().asItem()).distinct().map(Item::getDefaultInstance).filter((i) -> !i.isEmpty()).toList())
                    .orElse(Collections.emptyList());
        } else {
            return Collections.emptyList();
        }
    }
}
