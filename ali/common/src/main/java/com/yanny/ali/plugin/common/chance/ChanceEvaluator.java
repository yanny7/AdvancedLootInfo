package com.yanny.ali.plugin.common.chance;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.Utils;
import com.yanny.ali.api.Guarded;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.language.Lang;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.function.ToDoubleFunction;

public final class ChanceEvaluator {
    private static final double PRECISION = 1e12;
    private static final double TOLERANCE = 1e-9;
    private static final int MAX_COMBINED_ATOMS = 4;
    private static final String UNKNOWN = Utils.modLoc("unknown_chance").toString();

    private final ModelAnalysis analysis;
    private final Map<Key, Map<LootModel, Double>> evaluated = new HashMap<>();

    private ChanceEvaluator(LootModel.Table table) {
        analysis = new ModelAnalysis(table);
    }

    @NotNull
    public static Chances evaluate(LootModel.Table table) {
        ChanceEvaluator evaluator = new ChanceEvaluator(table);
        Map<LootModel.Candidate, LootCount> chances = new IdentityHashMap<>();
        Map<LootModel.Leaf, LootCount> totals = new IdentityHashMap<>();

        for (LootModel.Candidate target : evaluator.analysis.targets()) {
            chances.put(target, evaluator.result(target, 1));

            if (target instanceof LootModel.Leaf leaf && leaf.multiplicity() > 1) {
                totals.put(leaf, evaluator.result(target, leaf.multiplicity()));
            }
        }

        return new Chances(chances, totals);
    }

    @NotNull
    private LootCount result(LootModel.Candidate target, int factor) {
        TargetInfo info = analysis.info(target);
        Literals literals = Literals.derive(info.path());
        Set<Integer> required = indexes(literals.required());
        NumberExpr otherwise = expr(target, required, factor);
        List<TooltipNode> atoms = analysis.atoms();
        List<Integer> relevant = new ArrayList<>();

        for (int i = 0; i < atoms.size(); i++) {
            TooltipNode atom = atoms.get(i);

            if (!required.contains(i) && !literals.forbidden().contains(atom) && info.isRelevant(atom)) {
                relevant.add(i);
            }
        }

        int largest = relevant.size() <= MAX_COMBINED_ATOMS ? relevant.size() : 1;
        List<Scenario> scenarios = new ArrayList<>();

        for (int size = 1; size <= largest; size++) {
            for (Set<Integer> subset : subsets(relevant, size)) {
                Set<Integer> scenario = new TreeSet<>(required);

                scenario.addAll(subset);

                NumberExpr value = expr(target, scenario, factor);

                if (!value.equals(decide(scenarios, subset, otherwise))) {
                    scenarios.add(new Scenario(subset, value));
                }
            }
        }

        List<NumberExpr.Branch> branches = new ArrayList<>();
        List<TooltipNode> conditions = new ArrayList<>();

        for (Scenario scenario : ordered(scenarios)) {
            branches.add(new NumberExpr.Branch(conditions.size(), scenario.value()));
            conditions.add(condition(scenario.atoms()));
        }

        return new LootCount(NumberExpr.cond(branches, otherwise), conditions);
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
    private NumberExpr expr(LootModel.Candidate target, Set<Integer> scenario, int factor) {
        NumberExpr formula = formula(target, scenario, factor);

        return formula != null ? formula : valueTable(factor, (values) -> evaluate(scenario, values).getOrDefault(target, 0.0));
    }

    @Nullable
    private NumberExpr formula(LootModel.Candidate target, Set<Integer> scenario, int factor) {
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

            if (hasVariables(formula) && matches(target, scenario, factor, formula, new double[analysis.variables().size()], 0)) {
                return formula;
            }
        }

        if (!hasVariables(own)) {
            return null;
        }

        NumberExpr conditional = valueTable(factor, (values) -> new NumericRun(analysis, scenario, values, forced).chain(target));

        if (conditional instanceof NumberExpr.Opaque) {
            return null;
        }

        NumberExpr formula = product(own, conditional);

        return matches(target, scenario, factor, formula, new double[analysis.variables().size()], 0) ? formula : null;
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

    private int firstVariable(NumberExpr expr) {
        return expr.vars().stream().mapToInt(analysis.variables()::indexOf).filter((i) -> i >= 0).min().orElse(Integer.MAX_VALUE);
    }

    private boolean matches(LootModel.Candidate target, Set<Integer> scenario, int factor, NumberExpr formula, double[] values, int index) {
        if (index == analysis.variables().size()) {
            double chance = Math.min(1, factor * evaluate(scenario, values).getOrDefault(target, 0.0));
            double value = new NumericRun(analysis, scenario, values, Map.of()).value(formula);

            return Math.abs(chance - value) <= TOLERANCE;
        }

        NumberExpr.Var variable = analysis.variables().get(index);

        for (int value = (int) variable.min(); value <= variable.max(); value++) {
            values[index] = value;

            if (!matches(target, scenario, factor, formula, values, index + 1)) {
                return false;
            }
        }

        values[index] = 0;
        return true;
    }

    @NotNull
    private NumberExpr valueTable(int factor, ToDoubleFunction<double[]> chance) {
        return valueTable(factor, chance, new double[analysis.variables().size()], 0);
    }

    @NotNull
    private NumberExpr valueTable(int factor, ToDoubleFunction<double[]> chance, double[] values, int index) {
        if (index == analysis.variables().size()) {
            double value = Math.min(1, factor * chance.applyAsDouble(values));

            if (Double.isNaN(value)) {
                return NumberExpr.opaque(UNKNOWN);
            }

            return NumberExpr.constant(Math.round(value * PRECISION) / PRECISION);
        }

        NumberExpr.Var variable = analysis.variables().get(index);
        List<NumberExpr> rows = new ArrayList<>();

        for (int value = (int) variable.min(); value <= variable.max(); value++) {
            values[index] = value;
            rows.add(valueTable(factor, chance, values, index + 1));
        }

        values[index] = 0;

        if (rows.stream().allMatch(rows.get(0)::equals)) {
            return rows.get(0);
        }

        NumberExpr position = variable.min() == 0 ? variable : NumberExpr.add(variable, NumberExpr.constant(-variable.min()));

        return NumberExpr.lookup(position, rows, null);
    }

    @NotNull
    private Map<LootModel, Double> evaluate(Set<Integer> scenario, double[] values) {
        Key key = new Key(scenario, Arrays.stream(values).boxed().toList());

        return evaluated.computeIfAbsent(key, (k) -> {
            Map<LootModel, Double> chances = new IdentityHashMap<>();

            new NumericRun(analysis, scenario, values, Map.of()).table(analysis.table(), 1, chances);
            return chances;
        });
    }

    private record Key(Set<Integer> scenario, List<Double> values) {
    }

    private record Scenario(Set<Integer> atoms, NumberExpr value) {
    }
}
