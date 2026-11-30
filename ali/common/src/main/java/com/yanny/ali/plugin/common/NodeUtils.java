package com.yanny.ali.plugin.common;

import com.mojang.datafixers.util.Either;
import com.yanny.aci.CommonLogUtils;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.api.NumberFunction;
import com.yanny.aci.api.NumberFunctions;
import com.yanny.aci.api.NumberInterval;
import com.yanny.aci.manager.ManagedRegistry;
import com.yanny.aci.number.NumberEvaluator;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.Utils;
import com.yanny.ali.api.*;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.nodes.*;
import com.yanny.ali.plugin.server.EntryTooltipUtils;
import com.yanny.ali.plugin.server.LootCount;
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
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

public class NodeUtils {
    private static final Logger LOGGER = CommonLogUtils.getLogger(Utils.MOD_ID);
    private static final Set<String> FAILED_OPERATIONS = new HashSet<>();
    private static final NumberInterval NON_NEGATIVE = new NumberInterval(0, Double.POSITIVE_INFINITY, true, false);
    private static final ThreadLocal<Set<Identifier>> EXPANDING_TABLES = ThreadLocal.withInitial(HashSet::new);
    private static final int MAX_EXPANDED_WEIGHTED = 8;
    private static final Identifier CHANCE_WEIGHT = Utils.modLoc("chance_weight");

    static {
        NumberFunctions.register(NumberFunction.builder(CHANCE_WEIGHT).arity(2)
                .evaluate((a) -> a[0] * a[1])
                .expand((a) -> NumberExpr.mul(a.get(0), a.get(1)))
                .build());
    }

    @NotNull
    public static IDataNode getItemNode(IServerUtils utils, LootItem entry, NumberExpr rawChance, NumberExpr sumWeight, List<TooltipNode> chanceConditions, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return getItemNode(utils, entry, (f) -> Either.left(TooltipUtils.getItemStack(utils, entry.item.value().getDefaultInstance(), f)), rawChance, sumWeight, chanceConditions, functions, conditions);
    }

    @NotNull
    public static IDataNode getTagNode(IServerUtils utils, TagEntry entry, NumberExpr rawChance, NumberExpr sumWeight, List<TooltipNode> chanceConditions, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        Optional<TagKey<Item>> tag = entry.tag.unwrapKey();

        if (tag.isPresent() || entry.tag.size() == 1) {
            return getItemNode(utils, entry, (f) -> getTagEntryItem(utils, entry.tag, f), rawChance, sumWeight, chanceConditions, functions, conditions);
        }

        List<IDataNode> children = entry.tag.stream()
                .map((item) -> getItemNode(utils, entry, (f) -> Either.left(TooltipUtils.getItemStack(utils, item.value().getDefaultInstance(), f)), rawChance, sumWeight, chanceConditions, functions, conditions))
                .toList();

        return new GroupNode(children, TooltipUtils.getGroupTooltip().build());
    }

    @NotNull
    private static Either<ItemStack, TagKey<? extends ItemLike>> getTagEntryItem(IServerUtils utils, HolderSet<Item> items, List<LootItemFunction> functions) {
        return items.unwrapKey()
                .<Either<ItemStack, TagKey<? extends ItemLike>>>map(Either::right)
                .orElseGet(() -> Either.left(TooltipUtils.getItemStack(utils, items.get(0).value().getDefaultInstance(), functions)));
    }

    @NotNull
    public static IDataNode getItemNode(IServerUtils utils, UniformContainerBase entry, Function<List<LootItemFunction>, Either<ItemStack, TagKey<? extends ItemLike>>> itemGetter,
                                        NumberExpr rawChance, NumberExpr sumWeight, List<TooltipNode> chanceConditions, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemCondition> allConditions = getAllConditions(utils, entry, conditions);
        List<LootItemFunction> allFunctions = getAllFunctions(utils, entry, functions);
        LootCount chance = getChance(utils, entry, rawChance, sumWeight, chanceConditions);
        Either<ItemStack, TagKey<? extends ItemLike>> either = itemGetter.apply(allFunctions);
        LootCount count = getCount(utils, allFunctions);
        TooltipNode tooltip = TooltipUtils.getTooltip(utils, entry.quality, getChance(utils, allConditions, chance), count, getCountLimit(either), allFunctions, allConditions).build();

        if (either.left().isPresent() && either.left().get().isEmpty()) {
            return new EmptyNode(toFloat(chance.value()), tooltip);
        } else {
            return new ItemNode(toFloat(chance.value()), count.value(), either, tooltip, allFunctions, allConditions);
        }
    }

    @NotNull
    public static AlternativesNode getAlternativesNode(IServerUtils utils, AlternativesEntry entry, NumberExpr rawChance, NumberExpr sumWeight, List<TooltipNode> chanceConditions, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = getAllFunctions(utils, entry, functions);
        List<LootItemCondition> allConditions = getAllConditions(utils, entry, conditions);
        NumberExpr weight = utils.getEntryWeight(utils, entry, new ArrayList<>());
        List<IDataNode> children = new ArrayList<>();
        NumberExpr reached = rawChance;

        for (LootPoolEntryContainer c : entry.children) {
            List<TooltipNode> childConditions = new ArrayList<>(chanceConditions);
            NumberExpr childSum = replaceWeight(sumWeight, weight, utils.getEntryWeight(utils, c, childConditions));
            ConditionProbability probability = getConditionProbability(utils, c, childConditions);

            children.add(utils.getEntryFactory(utils, c).create(utils, c, reached, childSum, List.copyOf(childConditions), allFunctions, allConditions));

            if (probability.random()) {
                reached = NumberExpr.mul(reached, NumberExpr.sub(NumberExpr.constant(1), probability.value()));
            }
        }

        TooltipNode tooltip = TooltipUtils.getAlternativesTooltip().build();

        return new AlternativesNode(children, tooltip);
    }

    @NotNull
    public static DynamicNode getDynamicNode(IServerUtils utils, DynamicLoot entry, NumberExpr rawChance, NumberExpr sumWeight, List<TooltipNode> chanceConditions, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = getAllFunctions(utils, entry, functions);
        List<LootItemCondition> allConditions = getAllConditions(utils, entry, conditions);
        LootCount chance = getChance(utils, entry, rawChance, sumWeight, chanceConditions);
        TooltipNode tooltip = TooltipUtils.getDynamicTooltip(utils, entry.quality, chance, allFunctions, allConditions).build();

        return new DynamicNode(toFloat(chance.value()), tooltip);
    }

    @NotNull
    public static EmptyNode getEmptyNode(IServerUtils utils, EmptyLootItem entry, NumberExpr rawChance, NumberExpr sumWeight, List<TooltipNode> chanceConditions, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = getAllFunctions(utils, entry, functions);
        List<LootItemCondition> allConditions = getAllConditions(utils, entry, conditions);
        LootCount chance = getChance(utils, entry, rawChance, sumWeight, chanceConditions);
        TooltipNode tooltip = TooltipUtils.getEmptyTooltip(utils, entry.quality, getChance(utils, allConditions, chance), allFunctions, allConditions).build();

        return new EmptyNode(toFloat(chance.value()), tooltip);
    }

    @NotNull
    public static GroupNode getGroupNode(IServerUtils utils, EntryGroup entry, NumberExpr rawChance, NumberExpr sumWeight, List<TooltipNode> chanceConditions, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = getAllFunctions(utils, entry, functions);
        List<LootItemCondition> allConditions = getAllConditions(utils, entry, conditions);
        List<IDataNode> children = getChildren(utils, entry.children, rawChance, sumWeight, chanceConditions, allFunctions, allConditions);
        TooltipNode tooltip = TooltipUtils.getGroupTooltip().build();

        return new GroupNode(children, tooltip);
    }

    @NotNull
    public static SequenceNode getSequenceNode(IServerUtils utils, SequentialEntry entry, NumberExpr rawChance, NumberExpr sumWeight, List<TooltipNode> chanceConditions, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = getAllFunctions(utils, entry, functions);
        List<LootItemCondition> allConditions = getAllConditions(utils, entry, conditions);
        List<IDataNode> children = getChildren(utils, entry.children, rawChance, sumWeight, chanceConditions, allFunctions, allConditions);
        TooltipNode tooltip = TooltipUtils.getSequentialTooltip().build();

        return new SequenceNode(children, tooltip);
    }

    @NotNull
    public static ReferenceNode getReferenceNode(IServerUtils utils, NestedLootTable entry, NumberExpr rawChance, NumberExpr sumWeight, List<TooltipNode> chanceConditions, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = getAllFunctions(utils, entry, functions);
        List<LootItemCondition> allConditions = getAllConditions(utils, entry, conditions);
        LootCount chance = getChance(utils, entry, rawChance, sumWeight, chanceConditions);
        TooltipNode tooltip = TooltipUtils.getReferenceTooltip(entry, chance).build();
        List<IDataNode> children = entry.value.stream().flatMap((holder) -> getLootTableReference(holder).<List<IDataNode>>map(
                (key) -> getReferencedTable(utils, key,
                        (lootTable) -> getLootTableNode(Collections.emptyList(), utils, lootTable, chance.value(), chance.conditions(), allFunctions, allConditions)),
                (lootTable) -> Collections.singletonList(getLootTableNode(Collections.emptyList(), utils, lootTable, chance.value(), chance.conditions(), allFunctions, allConditions))).stream()).toList();

        return new ReferenceNode(children, toFloat(chance.value()), tooltip);
    }

    @NotNull
    public static ReferenceNode getReferenceNode(IServerUtils utils, Identifier table, List<LootItemCondition> conditions, TooltipNode tooltip) {
        List<IDataNode> children = getReferencedTable(utils, table,
                (lootTable) -> getLootTableNode(Collections.emptyList(), utils, lootTable, 1, Collections.emptyList(), conditions));

        return new ReferenceNode(children, 1, tooltip);
    }

    @Unmodifiable
    @NotNull
    private static List<IDataNode> getReferencedTable(IServerUtils utils, Identifier table, Function<LootTable, IDataNode> factory) {
        LootTable lootTable = utils.getLootTable(Either.left(table));

        if (lootTable == null) {
            return Collections.singletonList(new MissingNode(utils.getValueTooltip(utils, table).build(Lang.Value.LOOT_TABLE)));
        }

        Set<Identifier> expanding = EXPANDING_TABLES.get();

        if (!expanding.add(table)) {
            TooltipNode tooltip = TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, table).build(Lang.Value.LOOT_TABLE)), Lang.Error.RECURSIVE_REFERENCE).build();

            return Collections.singletonList(new MissingNode(tooltip));
        }

        try {
            return Collections.singletonList(factory.apply(lootTable));
        } finally {
            expanding.remove(table);
        }
    }

    @NotNull
    public static SlotNode getSlotNode(IServerUtils utils, SlotLoot entry, NumberExpr rawChance, NumberExpr sumWeight, List<TooltipNode> chanceConditions, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = getAllFunctions(utils, entry, functions);
        List<LootItemCondition> allConditions = getAllConditions(utils, entry, conditions);
        LootCount chance = getChance(utils, entry, rawChance, sumWeight, chanceConditions);
        TooltipNode tooltip = EntryTooltipUtils.getSlotTooltip(utils, entry.slotSource.value(), entry.quality, getChance(utils, allConditions, chance), allFunctions, allConditions).build();

        return new SlotNode(toFloat(chance.value()), tooltip);
    }

    @NotNull
    public static LootPoolNode getLootPoolNode(IServerUtils utils, LootPool entry, NumberExpr rawChance, List<TooltipNode> chanceConditions, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = Stream.concat(unwrapFunctions(utils, entry.modifier).stream(), functions.stream()).toList();
        List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), unwrapConditions(utils, entry.condition).stream()).toList();
        List<TooltipNode> poolConditions = new ArrayList<>(chanceConditions);
        List<NumberExpr> sumWeights = getEntrySumWeights(utils, entry.entries, poolConditions);
        List<TooltipNode> rollConditions = new ArrayList<>();
        NumberExpr rolls = TooltipUtils.rolls(utils, entry.rolls, entry.bonusRolls, rollConditions);
        TooltipNode tooltip = TooltipUtils.getLootPoolTooltip(new LootCount(rolls, rollConditions)).build();
        List<TooltipNode> shared = List.copyOf(poolConditions);
        List<IDataNode> children = new ArrayList<>();

        for (int i = 0; i < entry.entries.size(); i++) {
            LootPoolEntryContainer child = entry.entries.get(i);

            children.add(utils.getEntryFactory(utils, child).create(utils, child, rawChance, sumWeights.get(i), shared, allFunctions, allConditions));
        }

        return new LootPoolNode(children, tooltip);
    }

    @NotNull
    public static LootTableNode getLootTableNode(List<IOperation> operations) {
        TooltipNode tooltip = TooltipUtils.getLootTableTooltip().build();
        List<IDataNode> children = new ArrayList<>();
        LootTableNode node = new LootTableNode(children, tooltip);

        processOperations(operations, node);
        return node;
    }

    @NotNull
    public static LootTableNode getLootTableNode(List<IOperation> operations, IServerUtils utils, LootTable entry, float rawChance, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return getLootTableNode(operations, utils, entry, NumberExpr.constant(rawChance), List.of(), functions, conditions);
    }

    @NotNull
    public static LootTableNode getLootTableNode(List<IOperation> operations, IServerUtils utils, LootTable entry, NumberExpr rawChance, List<TooltipNode> chanceConditions,
                                                 List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = Stream.concat(unwrapFunctions(utils, entry.modifier).stream(), functions.stream()).toList();
        TooltipNode tooltip = TooltipUtils.getLootTableTooltip().build();
        List<IDataNode> children = entry.pools.stream().map((lootPool) -> (IDataNode) getLootPoolNode(utils, lootPool, rawChance, chanceConditions, allFunctions, conditions)).toList();
        LootTableNode node = new LootTableNode(children, tooltip);

        processOperations(operations, node);
        return node;
    }

    @NotNull
    public static LootCount getChance(IServerUtils utils, LootPoolEntryContainer entry, NumberExpr rawChance, NumberExpr sumWeight, List<TooltipNode> chanceConditions) {
        List<TooltipNode> conditions = new ArrayList<>(chanceConditions);
        List<TooltipNode> weightConditions = new ArrayList<>();
        NumberExpr weight = utils.getEntryWeight(utils, entry, weightConditions);
        NumberExpr found = findWeight(sumWeight, weight);

        if (found != null) {
            weight = found;
        } else {
            weight = weight.shiftConditions(conditions.size());
            conditions.addAll(weightConditions);
        }

        if (sumWeight instanceof NumberExpr.Const(double value) && value == 0) {
            return new LootCount(NumberExpr.constant(0), List.of());
        }

        return withUsedConditions(expectWeighted(liftCondition(NumberExpr.mul(rawChance, NumberExpr.div(weight, sumWeight)))), conditions);
    }

    @NotNull
    private static NumberExpr chanceWeight(NumberExpr probability, NumberExpr weight) {
        if (probability instanceof NumberExpr.Const c) {
            return TooltipUtils.weighted(c.value(), weight, NumberExpr.constant(0));
        }

        return NumberExpr.fn(CHANCE_WEIGHT, probability, weight);
    }

    @NotNull
    private static NumberExpr expectWeighted(NumberExpr expr) {
        if (expr instanceof NumberExpr.Cond cond) {
            return NumberExpr.cond(cond.branches().stream().map((b) -> new NumberExpr.Branch(b.condition(), expectWeighted(b.value()))).toList(), expectWeighted(cond.otherwise()));
        }

        List<NumberExpr> found = new ArrayList<>();

        expr.transform((e) -> {
            if (e instanceof NumberExpr.Weighted || e instanceof NumberExpr.Fn f && f.id().equals(CHANCE_WEIGHT)) {
                found.add(e);
            }
            return e;
        });

        if (found.isEmpty() || found.size() > MAX_EXPANDED_WEIGHTED) {
            return expr;
        }

        NumberExpr target = found.get(0);
        NumberExpr result = NumberExpr.constant(0);

        if (target instanceof NumberExpr.Weighted weighted) {
            double total = weighted.totalWeight();

            for (NumberExpr.WeightedEntry entry : weighted.entries()) {
                result = NumberExpr.add(result, NumberExpr.mul(NumberExpr.constant(entry.weight() / total), expectWeighted(substituteFirst(expr, weighted, entry.value()))));
            }
        } else {
            NumberExpr probability = ((NumberExpr.Fn) target).args().get(0);
            NumberExpr weight = ((NumberExpr.Fn) target).args().get(1);
            NumberExpr passed = NumberExpr.mul(probability, expectWeighted(substituteFirst(expr, target, weight)));
            NumberExpr failed = NumberExpr.mul(NumberExpr.sub(NumberExpr.constant(1), probability), expectWeighted(substituteFirst(expr, target, NumberExpr.constant(0))));

            result = NumberExpr.add(passed, failed);
        }

        return result;
    }

    @NotNull
    private static NumberExpr substituteFirst(NumberExpr expr, NumberExpr target, NumberExpr replacement) {
        boolean[] replaced = {false};

        return expr.transform((e) -> {
            if (!replaced[0] && e.equals(target)) {
                replaced[0] = true;
                return replacement;
            }
            return e;
        });
    }

    @NotNull
    private static NumberExpr liftCondition(NumberExpr expr) {
        if (expr instanceof NumberExpr.Cond) {
            return expr;
        }

        NumberExpr.Cond[] found = {null};

        expr.transform((e) -> {
            if (found[0] == null && e instanceof NumberExpr.Cond c) {
                found[0] = c;
            }
            return e;
        });

        if (found[0] == null) {
            return expr;
        }

        NumberExpr.Cond cond = found[0];
        List<NumberExpr.Branch> branches = cond.branches().stream().map((b) -> new NumberExpr.Branch(b.condition(), substitute(expr, cond, b.value()))).toList();

        return NumberExpr.cond(branches, substitute(expr, cond, cond.otherwise()));
    }

    @NotNull
    private static NumberExpr substitute(NumberExpr expr, NumberExpr target, NumberExpr replacement) {
        return expr.transform((e) -> e.equals(target) ? replacement : e);
    }

    @NotNull
    private static LootCount withUsedConditions(NumberExpr value, List<TooltipNode> conditions) {
        if (!(value instanceof NumberExpr.Cond(List<NumberExpr.Branch> branches1, NumberExpr otherwise))) {
            return new LootCount(value.transform(NodeUtils::dropConditions), List.of());
        }

        List<TooltipNode> used = new ArrayList<>();
        List<NumberExpr.Branch> branches = new ArrayList<>();

        for (NumberExpr.Branch branch : branches1) {
            int index = -1;

            if (branch.condition() >= 0) {
                index = used.size();
                used.add(conditions.get(branch.condition()));
            }

            branches.add(new NumberExpr.Branch(index, branch.value().transform(NodeUtils::dropConditions)));
        }

        return new LootCount(NumberExpr.cond(branches, otherwise.transform(NodeUtils::dropConditions)), used);
    }

    @NotNull
    private static NumberExpr dropConditions(NumberExpr expr) {
        if (expr instanceof NumberExpr.Cond(List<NumberExpr.Branch> branches, NumberExpr otherwise)) {
            return NumberExpr.cond(branches.stream().map((b) -> new NumberExpr.Branch(-1, b.value())).toList(), otherwise);
        }

        return expr;
    }

    @NotNull
    private static NumberExpr replaceWeight(NumberExpr sumWeight, NumberExpr weight, NumberExpr replacement) {
        if (weight.equals(replacement)) {
            return sumWeight;
        }

        NumberExpr found = findWeight(sumWeight, weight);

        if (found == null) {
            return NumberExpr.add(NumberExpr.sub(sumWeight, weight), replacement);
        }

        boolean[] replaced = {false};

        return sumWeight.transform((e) -> {
            if (!replaced[0] && e.equals(found)) {
                replaced[0] = true;
                return replacement;
            }
            return e;
        });
    }

    @Nullable
    private static NumberExpr findWeight(NumberExpr sumWeight, NumberExpr weight) {
        if (weight instanceof NumberExpr.Const) {
            return null;
        }

        int base = firstCondition(weight);
        NumberExpr[] found = {null};

        sumWeight.transform((e) -> {
            if (found[0] == null && e.getClass() == weight.getClass() && weight.shiftConditions(firstCondition(e) - base).equals(e)) {
                found[0] = e;
            }
            return e;
        });
        return found[0];
    }

    private static int firstCondition(NumberExpr expr) {
        int[] first = {-1};

        expr.transform((e) -> {
            if (first[0] < 0 && e instanceof NumberExpr.Cond c) {
                c.branches().stream().mapToInt(NumberExpr.Branch::condition).filter((i) -> i >= 0).findFirst().ifPresent((i) -> first[0] = i);
            }
            return e;
        });
        return first[0];
    }

    public static float toFloat(NumberExpr chance) {
        NumberExpr value = chance.bind(TooltipUtils.luck(), 0);

        if (value instanceof NumberExpr.Const(double value1)) {
            return (float) value1;
        }

        NumberInterval bounds = NumberEvaluator.bounds(value);

        return bounds.isBounded() ? (float) ((bounds.lo() + bounds.hi()) / 2) : 0;
    }

    @NotNull
    public static NumberExpr getSingletonWeight(IServerUtils ignoredUtils, UniformContainerBase entry, List<TooltipNode> ignoredConditions) {
        return TooltipUtils.luckBased(NumberExpr.constant(entry.weight), NumberExpr.constant(entry.quality));
    }

    @NotNull
    public static NumberExpr getCompositeWeight(IServerUtils utils, CompositeEntryBase entry, List<TooltipNode> conditions) {
        return getTotalWeight(utils, entry.children, conditions);
    }

    @NotNull
    public static NumberExpr getAlternativesWeight(IServerUtils utils, AlternativesEntry entry, List<TooltipNode> conditions) {
        int reachable = 0;

        while (reachable < entry.children.size() && entry.children.get(reachable).condition.isPresent()) {
            reachable++;
        }

        NumberExpr weight = NumberExpr.constant(0);

        if (reachable < entry.children.size()) {
            weight = utils.getEntryWeight(utils, entry.children.get(reachable), conditions);
        }

        for (int i = reachable - 1; i >= 0; i--) {
            LootPoolEntryContainer child = entry.children.get(i);
            NumberExpr childWeight = utils.getEntryWeight(utils, child, conditions);

            if (!childWeight.equals(weight)) {
                weight = TooltipUtils.conditional(utils, weight, childWeight, child.condition.get(), conditions);
            }
        }

        return weight;
    }

    @NotNull
    public static List<LootPoolEntryContainer> getCompositeChildren(IServerUtils ignoredUtils, CompositeEntryBase entry) {
        return entry.children;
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

    @NotNull
    private static Either<Identifier, LootTable> getLootTableReference(Holder<LootTable> holder) {
        return holder.unwrapKey().<Either<Identifier, LootTable>>map((key) -> Either.left(key.identifier())).orElseGet(() -> Either.right(holder.value()));
    }

    @Unmodifiable
    @NotNull
    public static List<IDataNode> getChildren(IServerUtils utils, List<LootPoolEntryContainer> children, NumberExpr chance, NumberExpr sumWeight, List<TooltipNode> chanceConditions,
                                              List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<TooltipNode> shared = List.copyOf(chanceConditions);

        return children.stream().map((c) -> utils.getEntryFactory(utils, c).create(utils, c, chance, sumWeight, shared, functions, conditions)).toList();
    }

    /** Condition types listed in {@code ignoredPredicateConditions} don't count as predicates. */
    public static boolean hasPredicates(IServerUtils utils, List<LootItemCondition> conditions) {
        List<Identifier> ignored = utils.getConfiguration().ignoredPredicateConditions;

        return conditions.stream()
                .flatMap((c) -> utils.unwrapCondition(utils, c).stream())
                .anyMatch((c) -> !ignored.contains(BuiltInRegistries.LOOT_CONDITION_TYPE.getKey(c.codec())));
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
        return item.isEmpty() ? null : NON_NEGATIVE;
    }

    @Nullable
    public static NumberInterval getCountLimit(Either<ItemStack, TagKey<? extends ItemLike>> item) {
        return resolveItems(item).isEmpty() ? null : NON_NEGATIVE;
    }

    @NotNull
    public static List<NumberExpr> getEntrySumWeights(IServerUtils utils, List<LootPoolEntryContainer> entries, List<TooltipNode> conditions) {
        List<NumberExpr> weights = new ArrayList<>();
        List<NumberExpr> terms = new ArrayList<>();
        List<NumberExpr.Branch> branches = new ArrayList<>();

        for (LootPoolEntryContainer entry : entries) {
            weights.add(utils.getEntryWeight(utils, entry, conditions));
        }

        for (int i = 0; i < entries.size(); i++) {
            ConditionProbability probability = getConditionProbability(utils, entries.get(i), conditions);
            NumberExpr term = chanceWeight(probability.value(), weights.get(i));

            if (probability.random()) {
                terms.add(term);
                branches.add(null);
            } else {
                terms.add(null);
                branches.add(new NumberExpr.Branch(TooltipUtils.addConditionTooltip(utils, entries.get(i).condition.filter(Holder::isBound).map((c) -> List.of(c.value())).orElse(List.of()), conditions), term));
            }
        }

        List<NumberExpr> sums = new ArrayList<>();

        for (int i = 0; i < entries.size(); i++) {
            NumberExpr sum = NumberExpr.constant(0);
            List<NumberExpr.Branch> siblingBranches = new ArrayList<>();

            for (int j = 0; j < entries.size(); j++) {
                if (j == i) {
                    sum = NumberExpr.add(sum, weights.get(j));
                } else if (terms.get(j) != null) {
                    sum = NumberExpr.add(sum, terms.get(j));
                } else if (terms.get(i) != null) {
                    siblingBranches.add(branches.get(j));
                }
            }

            if (!siblingBranches.isEmpty()) {
                sum = NumberExpr.add(sum, NumberExpr.cond(siblingBranches, NumberExpr.constant(0)));
            }

            sums.add(sum);
        }

        return sums;
    }

    @NotNull
    private static ConditionProbability getConditionProbability(IServerUtils utils, LootPoolEntryContainer entry, List<TooltipNode> conditions) {
        NumberExpr probability = NumberExpr.constant(1);
        boolean random = true;

        for (LootItemCondition leaf : unwrapConditions(utils, entry.condition)) {
            NumberExpr modified = utils.applyChanceModifier(utils, leaf, probability, conditions);

            if (modified.equals(probability) && !(leaf instanceof LootItemRandomChanceCondition)) {
                random = false;
            }

            probability = modified;
        }

        return new ConditionProbability(probability, random);
    }

    @NotNull
    public static NumberExpr getTotalWeight(IServerUtils utils, List<LootPoolEntryContainer> entries, List<TooltipNode> conditions) {
        NumberExpr sum = NumberExpr.constant(0);

        for (LootPoolEntryContainer entry : entries) {
            sum = NumberExpr.add(sum, utils.getEntryWeight(utils, entry, conditions));
        }

        return sum;
    }

    public static void processOperations(List<IOperation> operations, LootTableNode node) {
        for (IOperation operation : operations) {
            if (operation instanceof IOperation.AddOperation addOperation) {
                node.addChildren(addOperation.node());
            } else if (operation instanceof IOperation.RemoveOperation(Predicate<ItemStack> predicate, Function<IDataNode, IDataNode> factory)) {
                removeItem(node, guarded(factory, factory, (n) -> n), guarded(factory, predicate));
            } else if (operation instanceof IOperation.ReplaceOperation(Predicate<ItemStack> predicate, Function<IDataNode, List<IDataNode>> factory)) {
                replaceItem(node, guarded(factory, factory, List::of), guarded(factory, predicate));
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
                        iterator.set(result.getFirst());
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

    private static <T extends ItemLike> boolean predicateEither(IItemNode itemNode, Predicate<ItemStack> predicate) {
        return itemNode.getItem().map(
                predicate::test,
                (tagKey) -> {
                    Optional<? extends Holder.Reference<? extends Registry<?>>> registry = BuiltInRegistries.REGISTRY.get(tagKey.registry().identifier());

                    if (registry.isPresent()) {
                        //noinspection unchecked
                        Holder.Reference<? extends Registry<T>> reference = (Holder.Reference<? extends Registry<T>>) registry.get();
                        //noinspection unchecked
                        List<ItemStack> stacks = reference
                                .value()
                                .get((TagKey<T>) tagKey)
                                .map((holders) -> holders.stream().map(Holder::value))
                                .orElse(Stream.of())
                                .map((i) -> i.asItem().getDefaultInstance())
                                .toList();
                        return !stacks.isEmpty() && stacks.stream().allMatch(predicate);
                    } else {
                        return false;
                    }
                });
    }

    private record ConditionProbability(NumberExpr value, boolean random) {}
}
