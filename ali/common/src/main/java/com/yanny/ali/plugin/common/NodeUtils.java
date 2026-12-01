package com.yanny.ali.plugin.common;

import com.mojang.datafixers.util.Either;
import com.yanny.aci.CommonLogUtils;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.api.NumberInterval;
import com.yanny.aci.manager.ManagedRegistry;
import com.yanny.aci.number.NumberEvaluator;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.Utils;
import com.yanny.ali.api.*;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.nodes.*;
import com.yanny.ali.plugin.server.LootCount;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.*;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.slf4j.Logger;

import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

public class NodeUtils {
    private static final Logger LOGGER = CommonLogUtils.getLogger(Utils.MOD_ID);
    private static final Set<String> FAILED_OPERATIONS = new HashSet<>();
    private static final ThreadLocal<Set<ResourceLocation>> EXPANDING_TABLES = ThreadLocal.withInitial(HashSet::new);

    @NotNull
    public static LootTableNode getLootTableNode(IServerUtils utils, List<Modification> modifications, List<IOperation> operations) {
        LootModel.Table empty = new LootModel.Table(List.of(), (children) -> new LootTableNode(children, TooltipUtils.getLootTableTooltip().build()));

        return getLootTableNode(utils, empty, modifications, operations);
    }

    @NotNull
    public static LootTableNode getLootTableNode(List<IOperation> operations, IServerUtils utils, LootTable entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return getLootTableNode(utils, getTableModel(utils, entry, functions, conditions), List.of(), operations);
    }

    @NotNull
    public static LootTableNode getLootTableNode(IServerUtils utils, LootModel.Table model, List<Modification> modifications, List<IOperation> operations) {
        LootTableNode node = (LootTableNode) ChanceEvaluator.build(applyModifications(utils, model, modifications));

        processOperations(operations, node);
        return node;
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

                added.add(new LootModel.Pool(Prob.ALWAYS, List.of(content), (children) -> children.get(0)));
            } else {
                Predicate<ItemStack> target = guarded(modification, modification.target());

                pools.replaceAll((pool) -> new LootModel.Pool(pool.guard(), modifyEntries(utils, pool.entries(), modification, target), pool.factory()));
            }
        }

        pools.addAll(added);
        return new LootModel.Table(pools, table.factory());
    }

    @NotNull
    public static LootModel.Table getTableModel(IServerUtils utils, LootTable table, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = Stream.concat(Arrays.stream(table.functions), functions.stream()).toList();
        List<LootModel.Pool> pools = utils.getLootPools(table).stream().map((p) -> getPoolModel(utils, p, allFunctions, conditions)).toList();

        return new LootModel.Table(pools, (children) -> new LootTableNode(children, TooltipUtils.getLootTableTooltip().build()));
    }

    @NotNull
    public static LootModel.Pool getPoolModel(IServerUtils utils, LootPool pool, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = Stream.concat(Arrays.stream(pool.functions), functions.stream()).toList();
        List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), Arrays.stream(pool.conditions)).toList();
        List<LootModel> entries = Arrays.stream(pool.entries).map((e) -> utils.expandEntry(utils, e, allFunctions, allConditions)).toList();

        return new LootModel.Pool(getProbability(utils, Arrays.asList(pool.conditions)), entries, (children) -> {
            List<TooltipNode> rollConditions = new ArrayList<>();
            NumberExpr rolls = TooltipUtils.rolls(utils, pool.rolls, pool.bonusRolls, rollConditions);

            return new LootPoolNode(children, TooltipUtils.getLootPoolTooltip(new LootCount(rolls, rollConditions)).build());
        });
    }

    @NotNull
    public static IDataNode getEntryNode(IServerUtils utils, LootPoolEntryContainer entry) {
        LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, List.of(utils.expandEntry(utils, entry, List.of(), List.of())), (children) -> children.get(0));

        return ChanceEvaluator.build(new LootModel.Table(List.of(pool), (pools) -> pools.get(0)));
    }

    @NotNull
    public static ReferenceNode getReferenceNode(IServerUtils utils, ResourceLocation table, List<LootItemCondition> conditions, TooltipNode tooltip) {
        IDataNode child = getReferencedTable(utils, table, List.of(), conditions).map(ChanceEvaluator::build, (missing) -> missing);

        return new ReferenceNode(List.of(child), 1, tooltip);
    }

    @NotNull
    public static LootModel getItemModel(IServerUtils utils, LootItem entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return getItemModel(utils, entry, 1, (f) -> Either.left(TooltipUtils.getItemStack(utils, entry.item.getDefaultInstance(), f)), functions, conditions);
    }

    @NotNull
    public static LootModel getTagModel(IServerUtils utils, TagEntry entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        int multiplicity = entry.expand ? Registry.ITEM.getTag(entry.tag).map(HolderSet.Named::size).orElse(0) : 1;

        return getItemModel(utils, entry, multiplicity, (f) -> Either.right(entry.tag), functions, conditions);
    }

    @NotNull
    public static LootModel getItemModel(IServerUtils utils, LootPoolSingletonContainer entry, int multiplicity, Function<List<LootItemFunction>, Either<ItemStack, TagKey<? extends ItemLike>>> itemGetter,
                                         List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemCondition> allConditions = getAllConditions(entry, conditions);
        List<LootItemFunction> allFunctions = getAllFunctions(entry, functions);

        Either<ItemStack, TagKey<? extends ItemLike>> either = itemGetter.apply(allFunctions);

        return new LootModel.Leaf(getProbability(utils, Arrays.asList(entry.conditions)), getWeight(entry), multiplicity, either, (chance, each) -> {
            LootCount count = getCount(utils, allFunctions);
            TooltipNode tooltip = TooltipUtils.getTooltip(utils, entry.quality, chance, multiplicity > 1 ? each : null, count, getCountLimit(either), allFunctions, allConditions).build();

            if (either.left().isPresent() && either.left().get().isEmpty()) {
                return new EmptyNode(toFloat(chance.value()), tooltip);
            }

            return new ItemNode(toFloat(chance.value()), count.value(), either, tooltip, allFunctions, allConditions);
        });
    }

    @NotNull
    public static LootModel getDynamicModel(IServerUtils utils, DynamicLoot entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = getAllFunctions(entry, functions);
        List<LootItemCondition> allConditions = getAllConditions(entry, conditions);

        return new LootModel.Leaf(getProbability(utils, Arrays.asList(entry.conditions)), getWeight(entry), 1, null,
                (chance, each) -> new DynamicNode(toFloat(chance.value()), TooltipUtils.getDynamicTooltip(utils, entry.quality, chance, allFunctions, allConditions).build()));
    }

    @NotNull
    public static LootModel getEmptyModel(IServerUtils utils, EmptyLootItem entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return getEmptyLeaf(utils, entry, getAllFunctions(entry, functions), getAllConditions(entry, conditions));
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
    public static LootModel getReferenceModel(IServerUtils utils, LootTableReference entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = getAllFunctions(entry, functions);
        List<LootItemCondition> allConditions = getAllConditions(entry, conditions);

        if (BuiltInLootTables.EMPTY.equals(entry.name)) {
            return getEmptyLeaf(utils, entry, allFunctions, allConditions);
        }

        Prob guard = getProbability(utils, Arrays.asList(entry.conditions));
        NumberExpr weight = getWeight(entry);

        return getReferencedTable(utils, entry.name, allFunctions, allConditions).map(
                (table) -> new LootModel.SubTable(guard, weight, table, entry.name,
                        (chance, node) -> new ReferenceNode(List.of(node), toFloat(chance.value()), TooltipUtils.getReferenceTooltip(entry, chance).build())),
                (missing) -> new LootModel.Leaf(guard, weight, 1, null,
                        (chance, each) -> new ReferenceNode(List.of(missing), toFloat(chance.value()), TooltipUtils.getReferenceTooltip(entry, chance).build()))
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
        }

        LootModel.SubTable subTable = (LootModel.SubTable) entry;
        List<LootModel.Pool> pools = subTable.table().pools().stream()
                .map((pool) -> new LootModel.Pool(pool.guard(), modifyEntries(utils, pool.entries(), modification, target), pool.factory()))
                .toList();

        return new LootModel.SubTable(subTable.guard(), subTable.weight(), new LootModel.Table(pools, subTable.table().factory()), subTable.id(), subTable.factory());
    }

    @NotNull
    private static LootModel modifyLeaf(IServerUtils utils, LootModel.Leaf leaf, Modification modification) {
        LootModel.Leaf original = new LootModel.Leaf(Prob.ALWAYS, leaf.weight(), leaf.multiplicity(), leaf.item(), leaf.factory());
        boolean always = modification.event().equals(Prob.ALWAYS);
        LootModel.Leaf effect;

        if (modification instanceof Modification.Replace replace) {
            Modification.Factory factory = replace.factory();

            effect = new LootModel.Leaf(modification.event(), leaf.weight(), leaf.multiplicity(), null, (chance, each) -> {
                IDataNode node = leaf.factory().apply(chance, each);

                if (node == null) {
                    return null;
                }

                try {
                    return factory.create(node, chance);
                } catch (Throwable e) {
                    logFailedOperation(factory, e);
                    return node;
                }
            });
        } else {
            effect = new LootModel.Leaf(modification.event(), leaf.weight(), leaf.multiplicity(), null, (chance, each) -> null);
        }

        return new LootModel.Composite(LootModel.Mode.MODIFIED, leaf.guard(), List.of(effect, original), (children) -> {
            IDataNode modified = children.get(0);
            IDataNode unchanged = children.get(1);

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
    public static NumberExpr getWeight(LootPoolSingletonContainer entry) {
        return TooltipUtils.luckBased(NumberExpr.constant(entry.weight), NumberExpr.constant(entry.quality));
    }

    @NotNull
    private static LootModel getEmptyLeaf(IServerUtils utils, LootPoolSingletonContainer entry, List<LootItemFunction> allFunctions, List<LootItemCondition> allConditions) {
        return new LootModel.Leaf(getProbability(utils, Arrays.asList(entry.conditions)), getWeight(entry), 1, null,
                (chance, each) -> new EmptyNode(toFloat(chance.value()), TooltipUtils.getEmptyTooltip(utils, entry.quality, chance, allFunctions, allConditions).build()));
    }

    @NotNull
    private static LootModel getCompositeModel(IServerUtils utils, CompositeEntryBase entry, LootModel.Mode mode, List<LootItemFunction> functions, List<LootItemCondition> conditions,
                                               Function<List<IDataNode>, IDataNode> factory) {
        List<LootItemCondition> allConditions = getAllConditions(entry, conditions);
        List<LootModel> children = Arrays.stream(entry.children).map((c) -> utils.expandEntry(utils, c, functions, allConditions)).toList();

        return new LootModel.Composite(mode, getProbability(utils, Arrays.asList(entry.conditions)), children, factory);
    }

    @NotNull
    private static Either<LootModel.Table, IDataNode> getReferencedTable(IServerUtils utils, ResourceLocation table, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        LootTable lootTable = utils.getLootTable(table);

        if (lootTable == null) {
            return Either.right(new MissingNode(utils.getValueTooltip(utils, table).build(Lang.Value.LOOT_TABLE)));
        }

        Set<ResourceLocation> expanding = EXPANDING_TABLES.get();

        if (!expanding.add(table)) {
            TooltipNode tooltip = TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, table).build(Lang.Value.LOOT_TABLE)), Lang.Error.RECURSIVE_REFERENCE).build();

            return Either.right(new MissingNode(tooltip));
        }

        try {
            return Either.left(getTableModel(utils, lootTable, functions, conditions));
        } finally {
            expanding.remove(table);
        }
    }

    public static float toFloat(NumberExpr chance) {
        NumberExpr value = chance.bind(TooltipUtils.luck(), 0);

        if (value instanceof NumberExpr.Const c) {
            return (float) c.value();
        }

        NumberInterval bounds = NumberEvaluator.bounds(value);

        return bounds.isBounded() ? (float) ((bounds.lo() + bounds.hi()) / 2) : 0;
    }

    @Unmodifiable
    @NotNull
    public static List<LootItemCondition> getAllConditions(LootPoolEntryContainer entry, List<LootItemCondition> conditions) {
        return Stream.concat(conditions.stream(), Arrays.stream(entry.conditions)).toList();
    }

    @Unmodifiable
    @NotNull
    public static List<LootItemFunction> getAllFunctions(LootPoolSingletonContainer entry, List<LootItemFunction> functions) {
        return Stream.concat(Arrays.stream(entry.functions), functions.stream()).toList();
    }

    /** Condition types listed in {@code ignoredPredicateConditions} don't count as predicates. */
    public static boolean hasPredicates(IServerUtils utils, List<LootItemCondition> conditions) {
        List<ResourceLocation> ignored = utils.getConfiguration().ignoredPredicateConditions;

        return conditions.stream()
                .flatMap((c) -> utils.unwrapCondition(utils, c).stream())
                .anyMatch((c) -> !ignored.contains(Registry.LOOT_CONDITION_TYPE.getKey(c.getType())));
    }

    @NotNull
    public static LootCount getChance(IServerUtils utils, List<LootItemCondition> conditions, float rawChance) {
        return getChance(utils, conditions, LootCount.of(NumberExpr.constant(rawChance)));
    }

    @NotNull
    public static LootCount getChance(IServerUtils utils, List<LootItemCondition> conditions, LootCount rawChance) {
        List<TooltipNode> chanceConditions = new ArrayList<>(rawChance.conditions());
        NumberExpr chance = NumberExpr.constant(1);

        for (LootItemCondition condition : conditions) {
            chance = utils.applyChanceModifier(utils, condition, chance, chanceConditions);
        }

        if (rawChance.value() instanceof NumberExpr.Cond cond) {
            NumberExpr modifier = chance;
            List<NumberExpr.Branch> branches = cond.branches().stream().map((b) -> new NumberExpr.Branch(b.condition(), NumberExpr.mul(b.value(), modifier))).toList();

            return new LootCount(NumberExpr.cond(branches, NumberExpr.mul(cond.otherwise(), modifier)), chanceConditions);
        }

        return new LootCount(NumberExpr.mul(rawChance.value(), chance), chanceConditions);
    }

    @NotNull
    public static LootCount getCount(IServerUtils utils, List<LootItemFunction> functions) {
        return getCount(utils, NumberExpr.constant(1), functions);
    }

    @NotNull
    public static LootCount getCount(IServerUtils utils, NumberExpr baseCount, List<LootItemFunction> functions) {
        List<TooltipNode> conditions = new ArrayList<>();
        NumberExpr count = baseCount;

        for (LootItemFunction function : functions) {
            count = utils.applyCountModifier(utils, function, count, conditions);
        }

        return new LootCount(count, conditions);
    }

    @Nullable
    public static NumberInterval getCountLimit(ItemStack item) {
        return item.isEmpty() ? null : NumberInterval.closed(0, item.getMaxStackSize());
    }

    @Nullable
    public static NumberInterval getCountLimit(Either<ItemStack, TagKey<? extends ItemLike>> item) {
        int maxStackSize = resolveItems(item).stream().mapToInt(ItemStack::getMaxStackSize).max().orElse(0);

        return maxStackSize > 0 ? NumberInterval.closed(0, maxStackSize) : null;
    }

    @NotNull
    public static Prob getProbability(IServerUtils utils, List<LootItemCondition> conditions) {
        return Prob.and(conditions.stream().map((c) -> utils.getConditionProbability(utils, c)).toList());
    }

    public static void processOperations(List<IOperation> operations, LootTableNode node) {
        for (IOperation operation : operations) {
            if (operation instanceof IOperation.AddOperation addOperation) {
                node.addChildren(addOperation.node());
            } else if (operation instanceof IOperation.RemoveOperation removeOperation) {
                Function<IDataNode, IDataNode> factory = removeOperation.factory();

                removeItem(node, guarded(factory, factory, (n) -> n), guarded(factory, removeOperation.predicate()));
            } else if (operation instanceof IOperation.ReplaceOperation replaceOperation) {
                Function<IDataNode, List<IDataNode>> factory = replaceOperation.factory();

                replaceItem(node, guarded(factory, factory, List::of), guarded(factory, replaceOperation.predicate()));
            }
        }
    }

    public static void clearFailedOperations() {
        FAILED_OPERATIONS.clear();
    }

    @NotNull
    private static Predicate<ItemStack> guarded(Object operation, Predicate<ItemStack> predicate) {
        return (stack) -> {
            try {
                return predicate.test(stack);
            } catch (Throwable e) {
                logFailedOperation(operation, e);
                return false;
            }
        };
    }

    @NotNull
    private static <R> Function<IDataNode, R> guarded(Object operation, Function<IDataNode, R> factory, Function<IDataNode, R> unchanged) {
        return (node) -> {
            try {
                return factory.apply(node);
            } catch (Throwable e) {
                logFailedOperation(operation, e);
                return unchanged.apply(node);
            }
        };
    }

    private static void logFailedOperation(Object operation, Throwable e) {
        String name = ManagedRegistry.classKeyName(operation.getClass());

        if (FAILED_OPERATIONS.add(name)) {
            LOGGER.warn("Failed to apply loot modifier operation {}, skipping it: {}", name, e.getMessage(), e);
        }
    }

    private static void removeItem(IDataNode node, Function<IDataNode, IDataNode> factory, Predicate<ItemStack> predicate) {
        if (node instanceof ListNode listNode) {
            var iterator = listNode.nodes().listIterator();

            while (iterator.hasNext()) {
                IDataNode n = iterator.next();

                if (n instanceof IItemNode itemNode && predicateEither(itemNode, predicate)) {
                    IDataNode replacement = factory.apply(n);

                    if (replacement == null) {
                        iterator.remove();
                    } else {
                        iterator.set(replacement);
                    }
                } else if (n instanceof ListNode) {
                    removeItem(n, factory, predicate);
                }
            }

            removeEmptyNodes(node);
        }
    }

    private static boolean replaceItem(IDataNode node, Function<IDataNode, List<IDataNode>> factory, Predicate<ItemStack> predicate) {
        if (node instanceof ListNode listNode) {
            List<IDataNode> nodes = new ArrayList<>();
            var iterator = listNode.nodes().listIterator();
            boolean removed = false;

            while (iterator.hasNext()) {
                IDataNode n = iterator.next();

                if (n instanceof IItemNode itemNode && predicateEither(itemNode, predicate)) {
                    List<IDataNode> result = factory.apply(n);

                    if (result == null || result.isEmpty()) {
                        iterator.remove();
                        removed = true;
                    } else {
                        iterator.set(result.get(0));
                        nodes.addAll(result.subList(1, result.size()));
                    }
                } else if (n instanceof ListNode && replaceItem(n, factory, predicate)) {
                    removed = true;
                }
            }

            nodes.forEach(listNode::addChildren);

            if (removed) {
                removeEmptyNodes(node);
            }

            return removed;
        }

        return false;
    }

    private static boolean hasContent(IDataNode node) {
        if (node instanceof ListNode listNode) {
            return listNode.nodes().stream().anyMatch(NodeUtils::hasContent);
        } else {
            return !(node instanceof EmptyNode);
        }
    }

    private static void removeEmptyNodes(IDataNode node) {
        if (node instanceof ListNode listNode) {
            listNode.nodes().removeIf((n) -> n instanceof ListNode && !hasContent(n));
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
        //noinspection unchecked
        Registry<T> registry = (Registry<T>) Registry.REGISTRY.get(tag.registry().location());

        if (registry != null) {
            //noinspection unchecked
            return registry
                    .getTag((TagKey<T>) tag)
                    .map((holders) -> holders.stream().map((h) -> h.value().asItem()).distinct().map(Item::getDefaultInstance).filter((i) -> !i.isEmpty()).toList())
                    .orElse(Collections.emptyList());
        } else {
            return Collections.emptyList();
        }
    }

    private static <T extends ItemLike> boolean predicateEither(IItemNode itemNode, Predicate<ItemStack> predicate) {
        return itemNode.getItem().map(
                predicate::test,
                (tagKey) -> {
                    //noinspection unchecked
                    Registry<T> registry = (Registry<T>)Registry.REGISTRY.get(tagKey.registry().location());

                    if (registry != null) {
                        //noinspection unchecked
                        List<ItemStack> stacks = registry
                                .getTag((TagKey<T>) tagKey)
                                .map((holders) -> holders.stream().map(Holder::value).map((i) -> i.asItem().getDefaultInstance()).toList())
                                .orElse(List.of());

                        return !stacks.isEmpty() && stacks.stream().allMatch(predicate);
                    } else {
                        return false;
                    }
                });
    }

}
