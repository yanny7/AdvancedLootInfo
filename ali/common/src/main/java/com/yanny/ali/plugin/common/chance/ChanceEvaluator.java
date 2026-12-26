package com.yanny.ali.plugin.common.chance;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.Utils;
import com.yanny.ali.api.Guarded;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.language.Lang;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.Function;

public final class ChanceEvaluator {
    private static final double PRECISION = 1e12;
    private static final double TOLERANCE = 1e-9;
    private static final int MAX_COMBINED_ATOMS = 4;
    private static final String UNKNOWN = Utils.modLoc("unknown_chance").toString();
    private static final Map<PoolShape.Key, List<LootChance>> KNOWN_CHANCES = new HashMap<>();

    private final ModelAnalysis analysis;
    private final Map<Key, NumericRun> evaluated = new HashMap<>();
    private final Map<LootModel.Pool, Map<NumericRun.ShareKey, Map<LootModel.Candidate, Double>>> shareCache = new IdentityHashMap<>();
    private final Map<FormulaKey, NumberExpr> formulas = new HashMap<>();
    private final Map<Measure, List<NumberExpr.Var>> measured = new EnumMap<>(Measure.class);

    private ChanceEvaluator(LootModel.Pool pool, List<TooltipNode> atoms, List<NumberExpr.Var> variables) {
        analysis = new ModelAnalysis(pool, atoms, variables);
    }

    public static void clearCaches() {
        KNOWN_CHANCES.clear();
    }

    @NotNull
    public static Chances evaluate(LootModel.Table table) {
        List<PoolShape> shapes = table.pools().stream().map(PoolShape::new).toList();
        Set<TooltipNode> atoms = new LinkedHashSet<>();
        Set<NumberExpr.Var> variables = new LinkedHashSet<>();
        Map<LootModel.Candidate, LootChance> chances = new IdentityHashMap<>();

        for (PoolShape shape : shapes) {
            atoms.addAll(shape.atoms());
            shape.chanceVariables().stream().filter(ModelAnalysis::isStepped).forEach(variables::add);
        }

        for (PoolShape shape : shapes) {
            List<LootModel.Candidate> candidates = shape.candidates();
            List<LootChance> known = KNOWN_CHANCES.computeIfAbsent(shape.key(atoms, variables), (k) -> {
                ChanceEvaluator evaluator = new ChanceEvaluator(shape.pool(), k.atoms(), k.variables());

                return candidates.stream().map(evaluator::chance).toList();
            });

            for (int i = 0; i < known.size(); i++) {
                chances.put(candidates.get(i), known.get(i));
            }
        }

        return new Chances(chances);
    }

    @NotNull
    private LootChance chance(LootModel.Candidate target) {
        formulas.clear();
        measured.clear();

        TargetInfo info = analysis.info(target);
        int multiplicity = target instanceof LootModel.Leaf leaf ? leaf.multiplicity() : 1;
        Measure once = info.isSingleRoll() ? Measure.PER_ROLL : Measure.ONCE;
        LootCount perRoll = info.isTopSingleRoll() ? null : result(target, Measure.PER_ROLL, multiplicity);
        LootCount each = multiplicity > 1 ? result(target, once, 1) : null;
        LootCount chance = result(target, once, multiplicity);
        LootCount average = null;

        if (target instanceof LootModel.Leaf leaf && leaf.count() != null && !(info.isSingleRoll() && repeats(chance, leaf.count()))) {
            average = result(target, Measure.AVERAGE, multiplicity);
        }

        return new LootChance(chance, perRoll != null && chance.value().equals(perRoll.value()) ? null : perRoll, average, each, rolls(info));
    }

    @Nullable
    private static NumberExpr rolls(TargetInfo info) {
        if (info.isSingleRoll()) {
            return null;
        }

        return NumberExpr.mul(info.pools().stream().map((p) -> p.pool().rolls().value()).toArray(NumberExpr[]::new));
    }

    private static boolean repeats(LootCount chance, LootCount count) {
        return isOne(count) || (isOne(chance) && Expectation.isFixed(count.value()));
    }

    private static boolean isOne(LootCount count) {
        return count.value().equals(NumberExpr.constant(1));
    }

    @NotNull
    private LootCount result(LootModel.Candidate target, Measure measure, int factor) {
        TargetInfo info = analysis.info(target);
        Literals literals = Literals.derive(info.path());
        Set<Integer> required = indexes(literals.required());
        Value otherwise = expr(target, required, measure, factor);
        List<TooltipNode> atoms = analysis.atoms();
        Set<TooltipNode> extra = extraAtoms(target, measure);
        List<Integer> relevant = new ArrayList<>();

        for (int i = 0; i < atoms.size(); i++) {
            TooltipNode atom = atoms.get(i);

            if (!required.contains(i) && !literals.forbidden().contains(atom) && (info.isRelevant(atom) || extra.contains(atom))) {
                relevant.add(i);
            }
        }

        Set<Integer> exclusive = measure == Measure.AVERAGE ? indexes(new HashSet<>(((LootModel.Leaf) target).count().conditions())) : Set.of();
        int largest = relevant.size() <= MAX_COMBINED_ATOMS ? relevant.size() : 1;
        List<Scenario> scenarios = new ArrayList<>();
        List<Value> values = new ArrayList<>(List.of(otherwise));

        for (int size = 1; size <= largest; size++) {
            for (Set<Integer> subset : subsets(relevant, size)) {
                if (subset.stream().filter(exclusive::contains).count() > 1) {
                    continue;
                }

                Set<Integer> scenario = new TreeSet<>(required);

                scenario.addAll(subset);

                Value value = expr(target, scenario, measure, factor);

                if (!value.expr().equals(decide(scenarios, subset, otherwise.expr()))) {
                    scenarios.add(new Scenario(subset, value.expr()));
                    values.add(value);
                }
            }
        }

        List<NumberExpr.Branch> branches = new ArrayList<>();
        List<TooltipNode> conditions = new ArrayList<>();

        for (Scenario scenario : ordered(scenarios)) {
            branches.add(new NumberExpr.Branch(conditions.size(), scenario.value()));
            conditions.add(condition(scenario.atoms()));
        }

        boolean tabulated = values.stream().anyMatch((v) -> v.table() && hasAnyVariable(v.expr())) && values.stream().noneMatch((v) -> !v.table() && hasAnyVariable(v.expr()));

        return new LootCount(NumberExpr.cond(branches, otherwise.expr()), conditions, tabulated);
    }

    @NotNull
    private Set<TooltipNode> extraAtoms(LootModel.Candidate target, Measure measure) {
        Set<TooltipNode> extra = new HashSet<>();

        if (measure != Measure.PER_ROLL) {
            extra.addAll(analysis.info(target).rollsAtoms());
        }

        if (measure == Measure.AVERAGE && target instanceof LootModel.Leaf leaf && leaf.count() != null) {
            extra.addAll(leaf.count().conditions());
        }

        return extra;
    }

    @NotNull
    private List<NumberExpr.Var> variables(LootModel.Candidate target, Measure measure) {
        List<NumberExpr.Var> used = analysis.rolledVariables(target);

        if (measure != Measure.AVERAGE || !(target instanceof LootModel.Leaf leaf) || leaf.count() == null) {
            return used;
        }

        Set<NumberExpr.Var> counted = leaf.count().value().vars();
        List<NumberExpr.Var> variables = new ArrayList<>();

        for (NumberExpr.Var variable : analysis.variables()) {
            if (used.contains(variable) || counted.contains(variable)) {
                variables.add(variable);
            }
        }

        for (NumberExpr.Var variable : counted) {
            if (ModelAnalysis.isStepped(variable) && !variables.contains(variable)) {
                variables.add(variable);
            }
        }

        return variables;
    }

    @NotNull
    private static NumberExpr decide(List<Scenario> scenarios, Set<Integer> subset, NumberExpr otherwise) {
        for (Scenario scenario : ordered(scenarios)) {
            if (subset.containsAll(scenario.atoms())) {
                return scenario.value();
            }
        }

        return otherwise;
    }

    @NotNull
    private static List<Scenario> ordered(List<Scenario> scenarios) {
        return scenarios.stream().sorted(Comparator.comparingInt((Scenario s) -> s.atoms().size()).reversed()).toList();
    }

    @NotNull
    private static List<Set<Integer>> subsets(List<Integer> items, int size) {
        List<Set<Integer>> result = new ArrayList<>();

        subsets(items, size, 0, new TreeSet<>(), result);
        return result;
    }

    private static void subsets(List<Integer> items, int size, int start, TreeSet<Integer> current, List<Set<Integer>> result) {
        if (current.size() == size) {
            result.add(new TreeSet<>(current));
            return;
        }

        for (int i = start; i < items.size(); i++) {
            current.add(items.get(i));
            subsets(items, size, i + 1, current, result);
            current.remove(items.get(i));
        }
    }

    @NotNull
    private TooltipNode condition(Set<Integer> scenario) {
        List<TooltipNode> atoms = analysis.atoms();

        if (scenario.size() == 1) {
            return atoms.get(scenario.iterator().next());
        }

        return TooltipBuilder.array((b) -> scenario.forEach((i) -> b.add(atoms.get(i))), Lang.Conditions.ALL_OF).build();
    }

    @NotNull
    private Set<Integer> indexes(Set<TooltipNode> conditions) {
        Set<Integer> indexes = new TreeSet<>();

        for (TooltipNode condition : conditions) {
            indexes.add(analysis.atoms().indexOf(condition));
        }

        return indexes;
    }

    @NotNull
    private Value expr(LootModel.Candidate target, Set<Integer> scenario, Measure measure, int factor) {
        if (measure == Measure.PER_ROLL) {
            NumberExpr formula = formula(target, scenario, factor);

            if (formula != null) {
                return new Value(formula, false);
            }
        }

        List<NumberExpr.Var> variables = measured.computeIfAbsent(measure, (m) -> variables(target, m));
        NumberExpr table = valueTable(variables, measure != Measure.AVERAGE, (values) -> value(target, scenario, measure, factor, variables, values));

        if (measure == Measure.AVERAGE && hasAnyVariable(table)) {
            NumberExpr formula = average((LootModel.Leaf) target, scenario, factor);

            if (formula != null && agrees(formula, table, variables, 0)) {
                return new Value(formula, false);
            }
        }

        return new Value(table, true);
    }

    @Nullable
    private NumberExpr average(LootModel.Leaf target, Set<Integer> scenario, int factor) {
        TargetInfo info = analysis.info(target);

        if (!info.isInnerSingleRoll()) {
            return null;
        }

        NumericRun run = evaluate(scenario, List.of(), new double[0]);
        NumberExpr count = run.resolve(target.count(), List.of(), new double[0]);
        NumberExpr meanCount = Expectation.mean(count);
        NumberExpr meanRolls = Expectation.mean(run.resolve(info.pools().get(0).pool().rolls(), List.of(), new double[0]));

        if (meanCount == null || meanRolls == null) {
            return null;
        }

        NumberExpr roll = formula(target, scenario, factor);

        if (roll == null) {
            List<NumberExpr.Var> variables = analysis.chanceVariables(target);

            roll = valueTable(variables, true, (values) -> {
                double chance = evaluate(scenario, variables, values).fold(target, factor, false).roll();

                return new double[]{chance, chance};
            });

            if (hasVariables(roll)) {
                return null;
            }
        }

        return NumberExpr.mul(meanRolls, roll, meanCount);
    }

    private static boolean agrees(NumberExpr formula, NumberExpr table, List<NumberExpr.Var> variables, int index) {
        if (index == variables.size()) {
            return formula instanceof NumberExpr.Const f && table instanceof NumberExpr.Const t && Math.abs(f.value() - t.value()) <= TOLERANCE;
        }

        NumberExpr.Var variable = variables.get(index);

        for (int value = (int) variable.min(); value <= variable.max(); value++) {
            if (!agrees(formula.bind(variable, value), table.bind(variable, value), variables, index + 1)) {
                return false;
            }
        }

        return true;
    }

    private double[] value(LootModel.Candidate target, Set<Integer> scenario, Measure measure, int factor, List<NumberExpr.Var> variables, double[] values) {
        NumericRun run = evaluate(scenario, variables, values);
        NumericRun.Fold low = run.fold(target, factor, false);
        NumericRun.Fold high = run.fold(target, factor, true);

        return switch (measure) {
            case PER_ROLL -> new double[]{low.roll(), high.roll()};
            case ONCE -> new double[]{low.once(), high.once()};
            case AVERAGE -> {
                LootModel.Leaf leaf = (LootModel.Leaf) target;
                NumericRun.Shape shape = NumericRun.Shape.of(run.resolve(leaf.count(), variables, values));

                yield new double[]{low.expected() * shape.mean(false), high.expected() * shape.mean(true)};
            }
        };
    }

    @Nullable
    private NumberExpr formula(LootModel.Candidate target, Set<Integer> scenario, int factor) {
        FormulaKey key = new FormulaKey(scenario, factor);

        if (!formulas.containsKey(key)) {
            formulas.put(key, derive(target, scenario, factor));
        }

        return formulas.get(key);
    }

    @Nullable
    private NumberExpr derive(LootModel.Candidate target, Set<Integer> scenario, int factor) {
        List<NumberExpr.Var> variables = analysis.chanceVariables(target);

        if (variables.isEmpty() || !analysis.info(target).isInnerSingleRoll()) {
            return null;
        }

        NumberExpr own = NumberExpr.constant(1);
        Map<Guarded, Double> forced = new IdentityHashMap<>();
        SymbolicRun symbolic = new SymbolicRun(analysis, scenario, forced);

        for (Step step : analysis.info(target).steps()) {
            if (step.sibling() && step.owner() instanceof LootModel.Composite) {
                return null;
            }

            NumberExpr chance = symbolic.probability(step.owner().guard());

            if (chance == null) {
                return null;
            }

            own = NumberExpr.mul(own, step.passes() ? chance : NumberExpr.sub(NumberExpr.constant(1), chance));
            forced.put(step.owner(), step.passes() ? 1.0 : 0.0);
        }

        NumberExpr picked = symbolic.conditional(target);

        if (picked != null) {
            NumberExpr formula = product(own, factor == 1 ? picked : NumberExpr.mul(NumberExpr.constant(factor), picked));

            if (hasVariables(formula) && matches(target, scenario, factor, formula, variables, new double[variables.size()], 0)) {
                return formula;
            }
        }

        if (!hasVariables(own)) {
            return null;
        }

        NumberExpr conditional = valueTable(variables, true, (values) -> {
            double chance = factor * NumericRun.forced(analysis, scenario, allValues(variables, values), forced).conditional(target);

            return new double[]{chance, chance};
        });

        if (conditional instanceof NumberExpr.Opaque) {
            return null;
        }

        NumberExpr formula = product(own, conditional);

        return matches(target, scenario, factor, formula, variables, new double[variables.size()], 0) ? formula : null;
    }

    @NotNull
    private NumberExpr product(NumberExpr own, NumberExpr conditional) {
        if (conditional.equals(NumberExpr.constant(0))) {
            return conditional;
        } else if (!(conditional instanceof NumberExpr.Const) && firstVariable(own) < firstVariable(conditional)) {
            return NumberExpr.mul(own, conditional);
        }

        return NumberExpr.mul(conditional, own);
    }

    private boolean hasVariables(NumberExpr expr) {
        return expr.vars().stream().anyMatch(analysis.variables()::contains);
    }

    private static boolean hasAnyVariable(NumberExpr expr) {
        return expr.vars().stream().anyMatch(ModelAnalysis::isStepped);
    }

    private int firstVariable(NumberExpr expr) {
        return expr.vars().stream().mapToInt(analysis.variables()::indexOf).filter((i) -> i >= 0).min().orElse(Integer.MAX_VALUE);
    }

    private boolean matches(LootModel.Candidate target, Set<Integer> scenario, int factor, NumberExpr formula, List<NumberExpr.Var> variables, double[] values, int index) {
        if (index == variables.size()) {
            NumericRun run = evaluate(scenario, variables, values);

            return Math.abs(run.fold(target, factor, false).roll() - run.value(formula)) <= TOLERANCE;
        }

        NumberExpr.Var variable = variables.get(index);

        for (int value = (int) variable.min(); value <= variable.max(); value++) {
            values[index] = value;

            if (!matches(target, scenario, factor, formula, variables, values, index + 1)) {
                return false;
            }
        }

        values[index] = 0;
        return true;
    }

    @NotNull
    private NumberExpr valueTable(List<NumberExpr.Var> variables, boolean probability, Function<double[], double[]> cell) {
        return valueTable(variables, probability, cell, new double[variables.size()], 0);
    }

    @NotNull
    private NumberExpr valueTable(List<NumberExpr.Var> variables, boolean probability, Function<double[], double[]> cell, double[] values, int index) {
        if (index == variables.size()) {
            double[] range = cell.apply(values);
            double low = probability ? Math.min(1, range[0]) : range[0];
            double high = probability ? Math.min(1, range[1]) : range[1];

            if (Double.isNaN(low) || Double.isNaN(high)) {
                return NumberExpr.opaque(UNKNOWN);
            }

            low = Math.round(low * PRECISION) / PRECISION;
            high = Math.round(high * PRECISION) / PRECISION;
            return low == high ? NumberExpr.constant(low) : NumberExpr.range(low, high);
        }

        NumberExpr.Var variable = variables.get(index);
        List<NumberExpr> rows = new ArrayList<>();

        for (int value = (int) variable.min(); value <= variable.max(); value++) {
            values[index] = value;
            rows.add(valueTable(variables, probability, cell, values, index + 1));
        }

        values[index] = 0;

        if (rows.stream().allMatch(rows.get(0)::equals)) {
            return rows.get(0);
        }

        NumberExpr position = variable.min() == 0 ? variable : NumberExpr.add(variable, NumberExpr.constant(-variable.min()));

        return NumberExpr.lookup(position, rows, null);
    }

    @NotNull
    private NumericRun evaluate(Set<Integer> scenario, List<NumberExpr.Var> variables, double[] values) {
        double[] allValues = allValues(variables, values);
        Key key = new Key(scenario, Arrays.stream(allValues).boxed().toList());

        return evaluated.computeIfAbsent(key, (k) -> NumericRun.cached(analysis, scenario, allValues, shareCache));
    }

    private double[] allValues(List<NumberExpr.Var> variables, double[] values) {
        double[] result = new double[analysis.variables().size()];

        for (int i = 0; i < variables.size(); i++) {
            int index = analysis.variables().indexOf(variables.get(i));

            if (index >= 0) {
                result[index] = values[i];
            }
        }

        return result;
    }

    private record Key(Set<Integer> scenario, List<Double> values) {
    }

    private record Scenario(Set<Integer> atoms, NumberExpr value) {
    }

    private record Value(NumberExpr expr, boolean table) {
    }

    private record FormulaKey(Set<Integer> scenario, int factor) {
    }

    private enum Measure {
        PER_ROLL,
        ONCE,
        AVERAGE
    }
}
