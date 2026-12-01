package com.yanny.ali.plugin.common;

import com.yanny.aci.api.NumberDistribution;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.Utils;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.server.LootCount;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

public final class ChanceEvaluator {
    private static final double PRECISION = 1e12;
    private static final double TOLERANCE = 1e-9;
    private static final int MAX_COMBINED_ATOMS = 4;
    private static final int MAX_FORMULA_STATES = 4;
    private static final String UNKNOWN = Utils.modLoc("unknown_chance").toString();
    private static final Map<State, Double> NOTHING = Map.of(new State(true, false, 0), 1.0);

    private final List<TooltipNode> atoms = new ArrayList<>();
    private final List<NumberExpr.Var> variables = new ArrayList<>();
    private final Map<LootModel, Prob> paths = new IdentityHashMap<>();
    private final Map<LootModel, Set<TooltipNode>> owned = new IdentityHashMap<>();
    private final Map<LootModel, Set<TooltipNode>> events = new IdentityHashMap<>();
    private final Map<LootModel, Set<TooltipNode>> reachable = new IdentityHashMap<>();
    private final Map<LootModel, Set<TooltipNode>> siblings = new IdentityHashMap<>();
    private final Map<LootModel, List<Step>> steps = new IdentityHashMap<>();
    private final Map<Key, Map<LootModel, Double>> evaluated = new HashMap<>();
    private final Map<LootModel, LootCount> results = new IdentityHashMap<>();
    private final Map<LootModel, LootCount> totals = new IdentityHashMap<>();
    private final LootModel.Table table;

    private ChanceEvaluator(LootModel.Table table) {
        this.table = table;
        collectTable(table, List.of(), List.of(), List.of(), Set.of());

        for (LootModel target : paths.keySet()) {
            results.put(target, result(target, 1));

            if (target instanceof LootModel.Leaf leaf && leaf.multiplicity() > 1) {
                totals.put(target, result(target, leaf.multiplicity()));
            }
        }
    }

    @NotNull
    public static IDataNode build(LootModel.Table table) {
        ChanceEvaluator evaluator = new ChanceEvaluator(table);

        return evaluator.buildTable(table);
    }

    @NotNull
    public static Map<LootModel, LootCount> evaluate(LootModel.Table table) {
        return Collections.unmodifiableMap(new ChanceEvaluator(table).results);
    }

    private void collectTable(LootModel.Table table, List<Prob> path, List<Object> chain, List<Step> preceding, Set<TooltipNode> outer) {
        for (LootModel.Pool pool : table.pools()) {
            collectProb(pool.guard());

            List<Prob> poolPath = append(path, pool.guard());
            List<Object> poolChain = append(chain, pool);

            Set<TooltipNode> poolAtoms = new LinkedHashSet<>();
            Set<TooltipNode> reach = new LinkedHashSet<>(outer);

            pool.entries().forEach((e) -> poolAtoms(e, poolAtoms));
            reach.addAll(poolAtoms);

            for (LootModel entry : pool.entries()) {
                collectEntry(entry, poolPath, poolChain, preceding, poolAtoms, reach, List.of(), false);
            }
        }
    }

    private void collectEntry(LootModel entry, List<Prob> path, List<Object> chain, List<Step> preceding, Set<TooltipNode> poolAtoms, Set<TooltipNode> reach,
                              List<Prob> modifiers, boolean effect) {
        collectProb(entry.guard());

        List<Prob> entryPath = append(path, entry.guard());
        List<Object> entryChain = append(chain, entry);

        if (entry instanceof LootModel.Leaf || entry instanceof LootModel.SubTable) {
            Set<TooltipNode> targetReach = new LinkedHashSet<>(reach);

            atomsIn(Prob.and(entryPath), targetReach);
            collectVariables(entry instanceof LootModel.Leaf leaf ? leaf.weight() : ((LootModel.SubTable) entry).weight());
            paths.put(entry, Prob.and(entryPath));
            owned.put(entry, atomsIn(guards(effect ? chain : entryChain)));
            events.put(entry, atomsIn(effect ? append(modifiers, entry.guard()) : modifiers));
            reachable.put(entry, targetReach);
            steps.put(entry, steps(entryChain, preceding));
            siblings.put(entry, poolAtoms);

            if (entry instanceof LootModel.SubTable subTable) {
                collectTable(subTable.table(), entryPath, entryChain, preceding, targetReach);
            }
        } else if (entry instanceof LootModel.Composite composite) {
            List<LootModel> children = composite.children();

            for (int i = 0; i < children.size(); i++) {
                List<Prob> childPath = new ArrayList<>(entryPath);
                List<Step> childPreceding = new ArrayList<>(preceding);
                List<Prob> childModifiers = new ArrayList<>(modifiers);

                for (int j = 0; j < i; j++) {
                    if (composite.mode() == LootModel.Mode.FIRST) {
                        childPath.add(Prob.not(passes(children.get(j))));
                        childPreceding.add(new Step(children.get(j), false, true));
                    } else if (composite.mode() == LootModel.Mode.MODIFIED) {
                        childModifiers.add(passes(children.get(j)));
                        childPreceding.add(new Step(children.get(j), false, true));
                    } else if (composite.mode() == LootModel.Mode.SEQUENCE) {
                        childPath.add(passes(children.get(j)));
                        childPreceding.add(new Step(children.get(j), true, true));
                    }
                }

                collectEntry(children.get(i), childPath, entryChain, childPreceding, poolAtoms, reach, childModifiers,
                        composite.mode() == LootModel.Mode.MODIFIED && i == 0);
            }
        }
    }

    private void collectProb(Prob prob) {
        if (prob instanceof Prob.Atom atom) {
            if (!atoms.contains(atom.condition())) {
                atoms.add(atom.condition());
            }
        } else if (prob instanceof Prob.Not not) {
            collectProb(not.term());
        } else if (prob instanceof Prob.And and) {
            and.terms().forEach(this::collectProb);
        } else if (prob instanceof Prob.Or or) {
            or.terms().forEach(this::collectProb);
        } else if (prob instanceof Prob.If ifProb) {
            collectProb(ifProb.test());
            collectProb(ifProb.onTrue());
            collectProb(ifProb.onFalse());
        } else if (prob instanceof Prob.Chance chance) {
            collectVariables(chance.value());
        } else if (prob instanceof Prob.InRange inRange) {
            collectVariables(inRange.value());
        }
    }

    private void collectVariables(NumberExpr expr) {
        for (NumberExpr.Var variable : expr.vars()) {
            if (isStepped(variable) && !variables.contains(variable)) {
                variables.add(variable);
            }
        }
    }

    private static void poolAtoms(LootModel entry, Set<TooltipNode> found) {
        atomsIn(entry.guard(), found);

        if (entry instanceof LootModel.Composite composite) {
            composite.children().forEach((c) -> poolAtoms(c, found));
        }
    }

    private static boolean isFirst(LootModel.Mode mode) {
        return mode == LootModel.Mode.FIRST || mode == LootModel.Mode.MODIFIED;
    }

    @NotNull
    private static List<Prob> guards(List<Object> chain) {
        return chain.stream().map(ChanceEvaluator::guard).toList();
    }

    @NotNull
    private static Prob guard(Object owner) {
        return owner instanceof LootModel.Pool pool ? pool.guard() : ((LootModel) owner).guard();
    }

    @NotNull
    private static List<Step> steps(List<Object> chain, List<Step> preceding) {
        List<Step> result = new ArrayList<>(preceding);

        chain.forEach((o) -> result.add(new Step(o, true, false)));
        return result;
    }

    @NotNull
    private static Set<TooltipNode> atomsIn(List<Prob> probs) {
        Set<TooltipNode> found = new LinkedHashSet<>();

        probs.forEach((p) -> atomsIn(p, found));
        return found;
    }

    private static void atomsIn(Prob prob, Set<TooltipNode> found) {
        if (prob instanceof Prob.Atom atom) {
            found.add(atom.condition());
        } else if (prob instanceof Prob.Not not) {
            atomsIn(not.term(), found);
        } else if (prob instanceof Prob.And and) {
            and.terms().forEach((t) -> atomsIn(t, found));
        } else if (prob instanceof Prob.Or or) {
            or.terms().forEach((t) -> atomsIn(t, found));
        } else if (prob instanceof Prob.If ifProb) {
            atomsIn(ifProb.test(), found);
            atomsIn(ifProb.onTrue(), found);
            atomsIn(ifProb.onFalse(), found);
        }
    }

    @NotNull
    private static Prob passes(LootModel entry) {
        if (entry instanceof LootModel.Composite composite) {
            List<Prob> children = composite.children().stream().map(ChanceEvaluator::passes).toList();

            if (composite.mode() == LootModel.Mode.SEQUENCE) {
                List<Prob> terms = new ArrayList<>(children);

                terms.add(0, composite.guard());
                return Prob.and(terms);
            } else if (isFirst(composite.mode())) {
                return Prob.and(List.of(composite.guard(), Prob.or(children)));
            }
        }

        return entry.guard();
    }

    @NotNull
    private LootCount result(LootModel target, int factor) {
        Literals literals = derive(paths.get(target));
        Set<Integer> required = indexes(literals.required());
        NumberExpr otherwise = expr(target, required, factor);
        Set<TooltipNode> own = owned.get(target);
        List<Integer> relevant = new ArrayList<>();

        for (int i = 0; i < atoms.size(); i++) {
            TooltipNode atom = atoms.get(i);

            if (!required.contains(i) && !literals.forbidden().contains(atom) && reachable.get(target).contains(atom)
                    && (events.get(target).contains(atom) || own.isEmpty() || own.contains(atom) || !siblings.get(target).contains(atom))) {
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
        if (scenario.size() == 1) {
            return atoms.get(scenario.iterator().next());
        }

        return TooltipBuilder.array((b) -> scenario.forEach((i) -> b.add(atoms.get(i))), Lang.Conditions.ALL_OF).build();
    }

    @NotNull
    private Set<Integer> indexes(Set<TooltipNode> conditions) {
        Set<Integer> indexes = new TreeSet<>();

        for (TooltipNode condition : conditions) {
            indexes.add(atoms.indexOf(condition));
        }

        return indexes;
    }

    @NotNull
    private NumberExpr expr(LootModel target, Set<Integer> scenario, int factor) {
        NumberExpr formula = formula(target, scenario, factor);

        return formula != null ? formula : expr(target, scenario, factor, null, new double[variables.size()], 0);
    }

    @Nullable
    private NumberExpr formula(LootModel target, Set<Integer> scenario, int factor) {
        NumberExpr own = NumberExpr.constant(1);
        Map<Object, Double> forced = new IdentityHashMap<>();

        for (Step step : steps.get(target)) {
            if (step.sibling() && step.owner() instanceof LootModel.Composite composite && composite.mode() != LootModel.Mode.MODIFIED) {
                return null;
            }

            NumberExpr chance = symbolic(guard(step.owner()), scenario);

            if (chance == null) {
                return null;
            }

            own = NumberExpr.mul(own, step.passes() ? chance : NumberExpr.sub(NumberExpr.constant(1), chance));
            forced.put(step.owner(), step.passes() ? 1.0 : 0.0);
        }

        NumberExpr picked = new Symbolic(scenario, forced).conditional(target);

        if (picked != null) {
            NumberExpr formula = product(own, factor == 1 ? picked : NumberExpr.mul(NumberExpr.constant(factor), picked));

            if (hasVariables(formula) && matches(target, scenario, factor, formula, new double[variables.size()], 0)) {
                return formula;
            }
        }

        if (!hasVariables(own)) {
            return null;
        }

        NumberExpr conditional = expr(target, scenario, factor, forced, new double[variables.size()], 0);

        if (conditional instanceof NumberExpr.Opaque) {
            return null;
        }

        NumberExpr formula = product(own, conditional);

        return matches(target, scenario, factor, formula, new double[variables.size()], 0) ? formula : null;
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
        return expr.vars().stream().anyMatch(variables::contains);
    }

    private int firstVariable(NumberExpr expr) {
        return expr.vars().stream().mapToInt(variables::indexOf).filter((i) -> i >= 0).min().orElse(Integer.MAX_VALUE);
    }

    private boolean matches(LootModel target, Set<Integer> scenario, int factor, NumberExpr formula, double[] values, int index) {
        if (index == variables.size()) {
            double chance = Math.min(1, factor * evaluate(scenario, values).getOrDefault(target, 0.0));
            double value = Run.value(new Run(scenario, values, Map.of()).bind(formula));

            return Math.abs(chance - value) <= TOLERANCE;
        }

        NumberExpr.Var variable = variables.get(index);

        for (int value = (int) variable.min(); value <= variable.max(); value++) {
            values[index] = value;

            if (!matches(target, scenario, factor, formula, values, index + 1)) {
                return false;
            }
        }

        values[index] = 0;
        return true;
    }

    @Nullable
    private NumberExpr symbolic(Prob prob, Set<Integer> scenario) {
        if (prob instanceof Prob.Const c) {
            return NumberExpr.constant(c.value());
        } else if (prob instanceof Prob.Atom atom) {
            return NumberExpr.constant(scenario.contains(atoms.indexOf(atom.condition())) ? 1 : 0);
        } else if (prob instanceof Prob.Not not) {
            NumberExpr term = symbolic(not.term(), scenario);

            return term == null ? null : NumberExpr.sub(NumberExpr.constant(1), term);
        } else if (prob instanceof Prob.And and) {
            NumberExpr product = NumberExpr.constant(1);

            for (Prob term : and.terms()) {
                NumberExpr chance = symbolic(term, scenario);

                if (chance == null) {
                    return null;
                }

                product = NumberExpr.mul(product, chance);
            }

            return product;
        } else if (prob instanceof Prob.Or or) {
            NumberExpr none = NumberExpr.constant(1);

            for (Prob term : or.terms()) {
                NumberExpr chance = symbolic(term, scenario);

                if (chance == null) {
                    return null;
                }

                none = NumberExpr.mul(none, NumberExpr.sub(NumberExpr.constant(1), chance));
            }

            return NumberExpr.sub(NumberExpr.constant(1), none);
        } else if (prob instanceof Prob.Chance chance) {
            return chance.value();
        }

        return null;
    }

    @NotNull
    private NumberExpr expr(LootModel target, Set<Integer> scenario, int factor, @Nullable Map<Object, Double> forced, double[] values, int index) {
        if (index == variables.size()) {
            double chance = Math.min(1, factor * chance(target, scenario, forced, values));

            if (Double.isNaN(chance)) {
                return NumberExpr.opaque(UNKNOWN);
            }

            return NumberExpr.constant(Math.round(chance * PRECISION) / PRECISION);
        }

        NumberExpr.Var variable = variables.get(index);
        List<NumberExpr> rows = new ArrayList<>();

        for (int value = (int) variable.min(); value <= variable.max(); value++) {
            values[index] = value;
            rows.add(expr(target, scenario, factor, forced, values, index + 1));
        }

        values[index] = 0;

        if (rows.stream().allMatch(rows.get(0)::equals)) {
            return rows.get(0);
        }

        NumberExpr position = variable.min() == 0 ? variable : NumberExpr.add(variable, NumberExpr.constant(-variable.min()));

        return NumberExpr.lookup(position, rows, null);
    }

    private double chance(LootModel target, Set<Integer> scenario, @Nullable Map<Object, Double> forced, double[] values) {
        if (forced == null) {
            return evaluate(scenario, values).getOrDefault(target, 0.0);
        }

        return new Run(scenario, values, forced).chain(target);
    }

    @NotNull
    private Map<LootModel, Double> evaluate(Set<Integer> scenario, double[] values) {
        Key key = new Key(scenario, Arrays.stream(values).boxed().toList());

        return evaluated.computeIfAbsent(key, (k) -> {
            Map<LootModel, Double> chances = new IdentityHashMap<>();

            new Run(scenario, values, Map.of()).table(table, 1, chances);
            return chances;
        });
    }

    @NotNull
    private IDataNode buildTable(LootModel.Table table) {
        List<IDataNode> pools = new ArrayList<>();

        for (LootModel.Pool pool : table.pools()) {
            List<IDataNode> children = buildEntries(pool.entries());

            if (!children.isEmpty() || pool.entries().isEmpty()) {
                pools.add(pool.factory().apply(children));
            }
        }

        return table.factory().apply(pools);
    }

    @Nullable
    private IDataNode buildEntry(LootModel entry) {
        if (entry instanceof LootModel.Leaf leaf) {
            return leaf.factory().apply(totals.getOrDefault(leaf, results.get(leaf)), results.get(leaf));
        } else if (entry instanceof LootModel.SubTable subTable) {
            return subTable.factory().apply(results.get(subTable), buildTable(subTable.table()));
        }

        LootModel.Composite composite = (LootModel.Composite) entry;

        if (composite.mode() == LootModel.Mode.MODIFIED) {
            List<IDataNode> children = new ArrayList<>();

            composite.children().forEach((c) -> children.add(buildEntry(c)));
            return composite.factory().apply(children);
        }

        List<IDataNode> children = buildEntries(composite.children());

        return children.isEmpty() && !composite.children().isEmpty() ? null : composite.factory().apply(children);
    }

    @NotNull
    private List<IDataNode> buildEntries(List<LootModel> entries) {
        List<IDataNode> nodes = new ArrayList<>();

        for (LootModel entry : entries) {
            IDataNode node = buildEntry(entry);

            if (node != null) {
                nodes.add(node);
            }
        }

        return nodes;
    }

    @NotNull
    private List<Object> chainOf(LootModel target) {
        return steps.get(target).stream().filter((s) -> !s.sibling()).map(Step::owner).toList();
    }

    @NotNull
    private static LootModel marked(List<Object> chain, int pool, LootModel target) {
        for (int j = pool + 1; j < chain.size(); j++) {
            if (chain.get(j) instanceof LootModel.SubTable subTable) {
                return subTable;
            }
        }

        return target;
    }

    @NotNull
    private static Literals derive(Prob path) {
        Set<TooltipNode> required = new LinkedHashSet<>();
        Set<TooltipNode> forbidden = new LinkedHashSet<>();

        while (true) {
            Literals literals = literals(assign(path, required, forbidden), true);

            if (required.containsAll(literals.required()) && forbidden.containsAll(literals.forbidden())) {
                return new Literals(required, forbidden);
            }

            required.addAll(literals.required());
            forbidden.addAll(literals.forbidden());

            if (required.stream().anyMatch(forbidden::contains)) {
                return new Literals(required, forbidden);
            }
        }
    }

    @NotNull
    private static Prob assign(Prob prob, Set<TooltipNode> required, Set<TooltipNode> forbidden) {
        if (prob instanceof Prob.Atom atom) {
            if (required.contains(atom.condition())) {
                return Prob.ALWAYS;
            }

            return forbidden.contains(atom.condition()) ? Prob.NEVER : prob;
        } else if (prob instanceof Prob.Not not) {
            return Prob.not(assign(not.term(), required, forbidden));
        } else if (prob instanceof Prob.And and) {
            return Prob.and(and.terms().stream().map((t) -> assign(t, required, forbidden)).toList());
        } else if (prob instanceof Prob.Or or) {
            return Prob.or(or.terms().stream().map((t) -> assign(t, required, forbidden)).toList());
        }

        return prob;
    }

    @NotNull
    private static Literals literals(Prob prob, boolean positive) {
        if (prob instanceof Prob.Atom atom) {
            return positive ? new Literals(Set.of(atom.condition()), Set.of()) : new Literals(Set.of(), Set.of(atom.condition()));
        } else if (prob instanceof Prob.Not not) {
            return literals(not.term(), !positive);
        } else if (prob instanceof Prob.And and) {
            return positive ? union(and.terms(), true) : intersection(and.terms(), false);
        } else if (prob instanceof Prob.Or or) {
            return positive ? intersection(or.terms(), true) : union(or.terms(), false);
        }

        return new Literals(Set.of(), Set.of());
    }

    @NotNull
    private static Literals union(List<Prob> terms, boolean positive) {
        Set<TooltipNode> required = new LinkedHashSet<>();
        Set<TooltipNode> forbidden = new LinkedHashSet<>();

        for (Prob term : terms) {
            Literals literals = literals(term, positive);

            required.addAll(literals.required());
            forbidden.addAll(literals.forbidden());
        }

        return new Literals(required, forbidden);
    }

    @NotNull
    private static Literals intersection(List<Prob> terms, boolean positive) {
        Set<TooltipNode> required = null;
        Set<TooltipNode> forbidden = null;

        for (Prob term : terms) {
            Literals literals = literals(term, positive);

            if (required == null) {
                required = new LinkedHashSet<>(literals.required());
                forbidden = new LinkedHashSet<>(literals.forbidden());
            } else {
                required.retainAll(literals.required());
                forbidden.retainAll(literals.forbidden());
            }
        }

        return required == null ? new Literals(Set.of(), Set.of()) : new Literals(required, forbidden);
    }

    private static boolean isStepped(NumberExpr.Var variable) {
        return Double.isFinite(variable.min()) && Double.isFinite(variable.max()) && variable.min() <= 0 && variable.max() >= 0
                && variable.min() == Math.floor(variable.min()) && variable.max() == Math.floor(variable.max());
    }

    @NotNull
    private static <T> List<T> append(List<T> list, T value) {
        List<T> result = new ArrayList<>(list);

        result.add(value);
        return result;
    }

    private final class Run {
        private final Set<Integer> scenario;
        private final double[] values;
        private final Map<Object, Double> forced;
        private final Map<Prob, Double> probabilities = new IdentityHashMap<>();
        private final Map<LootModel, Double> weights = new IdentityHashMap<>();

        private Run(Set<Integer> scenario, double[] values, Map<Object, Double> forced) {
            this.scenario = scenario;
            this.values = values;
            this.forced = forced;
        }

        private void table(LootModel.Table table, double factor, Map<LootModel, Double> chances) {
            for (LootModel.Pool pool : table.pools()) {
                double guard = forced.containsKey(pool) ? forced.get(pool) : probability(pool.guard());

                if (guard == 0) {
                    continue;
                }

                List<LootModel> entries = pool.entries();
                List<Map<State, Double>> unmarked = entries.stream().map((e) -> offers(e, null)).toList();
                List<Map<State, Double>> before = new ArrayList<>(entries.size() + 1);
                List<Map<State, Double>> after = new ArrayList<>(Collections.nCopies(entries.size() + 1, NOTHING));

                before.add(NOTHING);

                for (int i = 0; i < entries.size(); i++) {
                    before.add(combine(before.get(i), unmarked.get(i)));
                }

                for (int i = entries.size() - 1; i >= 0; i--) {
                    after.set(i, combine(unmarked.get(i), after.get(i + 1)));
                }

                for (int i = 0; i < entries.size(); i++) {
                    List<LootModel> targets = new ArrayList<>();

                    targets(entries.get(i), targets);

                    for (LootModel target : targets) {
                        Map<State, Double> states = combine(before.get(i), offers(entries.get(i), target));
                        double chance = factor * guard * share(states, after.get(i + 1), weight(target));

                        chances.put(target, chance);

                        if (target instanceof LootModel.SubTable subTable && chance != 0) {
                            table(subTable.table(), chance, chances);
                        }
                    }
                }
            }
        }

        private double chain(LootModel target) {
            List<Object> chain = chainOf(target);
            double result = 1;

            for (int i = 0; i < chain.size(); i++) {
                if (chain.get(i) instanceof LootModel.Pool pool) {
                    double guard = forced.containsKey(pool) ? forced.get(pool) : probability(pool.guard());

                    if (guard == 0) {
                        return 0;
                    }

                    result *= guard * pick(pool.entries(), marked(chain, i, target));
                }
            }

            return result;
        }

        private void targets(LootModel entry, List<LootModel> targets) {
            if (entry instanceof LootModel.Composite composite) {
                composite.children().forEach((c) -> targets(c, targets));
            } else {
                targets.add(entry);
            }
        }

        private double pick(List<LootModel> entries, LootModel target) {
            Map<State, Double> states = NOTHING;

            for (LootModel entry : entries) {
                states = combine(states, offers(entry, target));
            }

            return share(states, NOTHING, weight(target));
        }

        private static double share(Map<State, Double> states, Map<State, Double> rest, double weight) {
            double chance = 0;

            for (Map.Entry<State, Double> state : states.entrySet()) {
                if (state.getKey().marked()) {
                    for (Map.Entry<State, Double> other : rest.entrySet()) {
                        double total = weight + state.getKey().sum() + other.getKey().sum();

                        if (Double.isNaN(total)) {
                            return Double.NaN;
                        }
                        if (total > 0) {
                            chance += state.getValue() * other.getValue() * weight / total;
                        }
                    }
                }
            }

            return chance;
        }

        @NotNull
        private Map<State, Double> offers(LootModel entry, @Nullable LootModel target) {
            double guard = forced.containsKey(entry) ? forced.get(entry) : probability(entry.guard());
            Map<State, Double> result = new HashMap<>();

            if (guard < 1) {
                result.put(new State(false, false, 0), 1 - guard);
            }

            if (guard == 0) {
                return result;
            }

            Map<State, Double> passed;

            if (entry instanceof LootModel.Leaf leaf) {
                passed = candidate(entry == target, weight(leaf), leaf.multiplicity());
            } else if (entry instanceof LootModel.SubTable) {
                passed = candidate(entry == target, weight(entry), 1);
            } else {
                passed = composite((LootModel.Composite) entry, target);
            }

            passed.forEach((s, p) -> result.merge(s, guard * p, Double::sum));
            return result;
        }

        @NotNull
        private Map<State, Double> candidate(boolean marked, double weight, int multiplicity) {
            double others = marked ? (multiplicity - 1) * weight : multiplicity * weight;

            return Map.of(new State(true, marked, others), 1.0);
        }

        @NotNull
        private Map<State, Double> composite(LootModel.Composite composite, LootModel target) {
            Map<State, Double> states = Map.of(new State(!isFirst(composite.mode()), false, 0), 1.0);

            for (LootModel child : composite.children()) {
                Map<State, Double> offers = offers(child, target);

                if (composite.mode() == LootModel.Mode.ALL) {
                    states = combine(states, offers);
                } else {
                    states = fold(states, offers, composite.mode() == LootModel.Mode.SEQUENCE);
                }
            }

            return states;
        }

        @NotNull
        private static Map<State, Double> fold(Map<State, Double> states, Map<State, Double> offers, boolean continueWhilePassed) {
            Map<State, Double> result = new HashMap<>();

            for (Map.Entry<State, Double> state : states.entrySet()) {
                if (state.getKey().passed() != continueWhilePassed) {
                    result.merge(state.getKey(), state.getValue(), Double::sum);
                    continue;
                }

                for (Map.Entry<State, Double> offer : offers.entrySet()) {
                    State s = state.getKey();
                    State o = offer.getKey();

                    result.merge(new State(o.passed(), s.marked() || o.marked(), s.sum() + o.sum()), state.getValue() * offer.getValue(), Double::sum);
                }
            }

            return result;
        }

        @NotNull
        private static Map<State, Double> combine(Map<State, Double> states, Map<State, Double> offers) {
            Map<State, Double> result = new HashMap<>();

            for (Map.Entry<State, Double> state : states.entrySet()) {
                for (Map.Entry<State, Double> offer : offers.entrySet()) {
                    State s = state.getKey();
                    State o = offer.getKey();

                    result.merge(new State(s.passed(), s.marked() || o.marked(), s.sum() + o.sum()), state.getValue() * offer.getValue(), Double::sum);
                }
            }

            return result;
        }

        private double weight(LootModel entry) {
            Double known = weights.get(entry);

            if (known == null) {
                known = computeWeight(entry);
                weights.put(entry, known);
            }

            return known;
        }

        private double computeWeight(LootModel entry) {
            NumberExpr weight = NumberExpr.constant(0);

            if (entry instanceof LootModel.Leaf leaf) {
                weight = leaf.weight();
            } else if (entry instanceof LootModel.SubTable subTable) {
                weight = subTable.weight();
            }

            return weight instanceof NumberExpr.Const c ? c.value() : value(bind(weight));
        }

        private double probability(Prob prob) {
            if (prob instanceof Prob.Const c) {
                return c.value();
            }

            Double known = probabilities.get(prob);

            if (known == null) {
                known = computeProbability(prob);
                probabilities.put(prob, known);
            }

            return known;
        }

        private double computeProbability(Prob prob) {
            if (prob instanceof Prob.Const c) {
                return c.value();
            } else if (prob instanceof Prob.Atom atom) {
                return scenario.contains(atoms.indexOf(atom.condition())) ? 1 : 0;
            } else if (prob instanceof Prob.Not not) {
                return 1 - probability(not.term());
            } else if (prob instanceof Prob.And and) {
                return and.terms().stream().mapToDouble(this::probability).reduce(1, (a, b) -> a * b);
            } else if (prob instanceof Prob.Or or) {
                return 1 - or.terms().stream().mapToDouble((t) -> 1 - probability(t)).reduce(1, (a, b) -> a * b);
            } else if (prob instanceof Prob.If ifProb) {
                double test = probability(ifProb.test());

                return test * probability(ifProb.onTrue()) + (1 - test) * probability(ifProb.onFalse());
            } else if (prob instanceof Prob.Chance chance) {
                NumberDistribution distribution = bind(chance.value()).distribution();

                return distribution == null ? Double.NaN : distribution.clamp(0, 1).mean();
            } else if (prob instanceof Prob.InRange inRange) {
                NumberDistribution distribution = bind(inRange.value()).distribution();

                return distribution == null ? Double.NaN : distribution.probability(inRange.range());
            }

            return Double.NaN;
        }

        @NotNull
        private NumberExpr bind(NumberExpr expr) {
            NumberExpr bound = expr;

            for (int i = 0; i < variables.size(); i++) {
                bound = bound.bind(variables.get(i), values[i]);
            }

            return bound;
        }

        private static double value(NumberExpr expr) {
            if (expr instanceof NumberExpr.Const c) {
                return c.value();
            }

            NumberDistribution distribution = expr.distribution();

            return distribution != null && distribution.single().isPresent() ? distribution.single().getAsDouble() : Double.NaN;
        }
    }

    private record State(boolean passed, boolean marked, double sum) {
    }

    private record Key(Set<Integer> scenario, List<Double> values) {
    }

    private final class Symbolic {
        private final Set<Integer> scenario;
        private final Map<Object, Double> forced;

        private Symbolic(Set<Integer> scenario, Map<Object, Double> forced) {
            this.scenario = scenario;
            this.forced = forced;
        }

        @Nullable
        private NumberExpr conditional(LootModel target) {
            List<Object> chain = chainOf(target);
            NumberExpr result = NumberExpr.constant(1);

            for (int i = 0; i < chain.size(); i++) {
                if (chain.get(i) instanceof LootModel.Pool pool) {
                    NumberExpr pick = pick(pool.entries(), marked(chain, i, target));

                    if (pick == null) {
                        return null;
                    }

                    result = NumberExpr.mul(result, pick);
                }
            }

            return result;
        }

        @Nullable
        private NumberExpr pick(List<LootModel> entries, LootModel target) {
            List<SymbolicState> states = List.of(new SymbolicState(NumberExpr.constant(1), true, false, List.of()));

            for (LootModel entry : entries) {
                List<SymbolicState> offers = offers(entry, target);

                if (offers == null) {
                    return null;
                }

                states = combine(states, offers);

                if (states.size() > MAX_FORMULA_STATES) {
                    return null;
                }
            }

            NumberExpr weight = target instanceof LootModel.Leaf leaf ? leaf.weight() : ((LootModel.SubTable) target).weight();
            List<NumberExpr> terms = new ArrayList<>();

            for (SymbolicState state : states) {
                if (!state.marked()) {
                    continue;
                }

                if (state.others().isEmpty()) {
                    terms.add(state.probability());
                } else {
                    List<NumberExpr> total = new ArrayList<>();

                    total.add(weight);
                    total.addAll(state.others());
                    terms.add(NumberExpr.mul(state.probability(), NumberExpr.ratio(weight, NumberExpr.add(total.toArray(NumberExpr[]::new)))));
                }
            }

            if (terms.isEmpty()) {
                return NumberExpr.constant(0);
            }

            return terms.size() == 1 ? terms.get(0) : NumberExpr.add(terms.toArray(NumberExpr[]::new));
        }

        @Nullable
        private List<SymbolicState> offers(LootModel entry, LootModel target) {
            NumberExpr guard = forced.containsKey(entry) ? NumberExpr.constant(forced.get(entry)) : symbolic(entry.guard(), scenario);

            if (guard == null) {
                return null;
            }
            if (guard.equals(NumberExpr.constant(0))) {
                return List.of(new SymbolicState(NumberExpr.constant(1), false, false, List.of()));
            }

            List<SymbolicState> passed;

            if (entry instanceof LootModel.Leaf leaf) {
                passed = List.of(candidate(entry == target, leaf.weight(), leaf.multiplicity()));
            } else if (entry instanceof LootModel.SubTable subTable) {
                passed = List.of(candidate(entry == target, subTable.weight(), 1));
            } else {
                passed = composite((LootModel.Composite) entry, target);
            }

            if (passed == null || guard.equals(NumberExpr.constant(1))) {
                return passed;
            }

            List<SymbolicState> result = new ArrayList<>();

            result.add(new SymbolicState(NumberExpr.sub(NumberExpr.constant(1), guard), false, false, List.of()));
            passed.forEach((p) -> result.add(new SymbolicState(NumberExpr.mul(guard, p.probability()), p.passed(), p.marked(), p.others())));
            return result;
        }

        @NotNull
        private static SymbolicState candidate(boolean marked, NumberExpr weight, int multiplicity) {
            int others = marked ? multiplicity - 1 : multiplicity;
            List<NumberExpr> weights = new ArrayList<>();

            if (others > 0 && !weight.equals(NumberExpr.constant(0))) {
                weights.add(others == 1 ? weight : NumberExpr.mul(NumberExpr.constant(others), weight));
            }

            return new SymbolicState(NumberExpr.constant(1), true, marked, weights);
        }

        @Nullable
        private List<SymbolicState> composite(LootModel.Composite composite, LootModel target) {
            List<SymbolicState> states = List.of(new SymbolicState(NumberExpr.constant(1), !isFirst(composite.mode()), false, List.of()));

            for (LootModel child : composite.children()) {
                List<SymbolicState> offers = offers(child, target);

                if (offers == null) {
                    return null;
                }

                if (composite.mode() == LootModel.Mode.ALL) {
                    states = combine(states, offers);
                } else {
                    states = fold(states, offers, composite.mode() == LootModel.Mode.SEQUENCE);
                }

                if (states.size() > MAX_FORMULA_STATES) {
                    return null;
                }
            }

            return states;
        }

        @NotNull
        private static List<SymbolicState> fold(List<SymbolicState> states, List<SymbolicState> offers, boolean continueWhilePassed) {
            List<SymbolicState> result = new ArrayList<>();

            for (SymbolicState state : states) {
                if (state.passed() != continueWhilePassed) {
                    result.add(state);
                    continue;
                }

                for (SymbolicState offer : offers) {
                    result.add(new SymbolicState(NumberExpr.mul(state.probability(), offer.probability()), offer.passed(), state.marked() || offer.marked(),
                            append(state.others(), offer.others())));
                }
            }

            return result;
        }

        @NotNull
        private static List<SymbolicState> combine(List<SymbolicState> states, List<SymbolicState> offers) {
            List<SymbolicState> result = new ArrayList<>();

            for (SymbolicState state : states) {
                for (SymbolicState offer : offers) {
                    result.add(new SymbolicState(NumberExpr.mul(state.probability(), offer.probability()), state.passed(), state.marked() || offer.marked(),
                            append(state.others(), offer.others())));
                }
            }

            return result;
        }

        @NotNull
        private static List<NumberExpr> append(List<NumberExpr> first, List<NumberExpr> second) {
            List<NumberExpr> result = new ArrayList<>(first);

            result.addAll(second);
            return result;
        }
    }

    private record SymbolicState(NumberExpr probability, boolean passed, boolean marked, List<NumberExpr> others) {
    }

    private record Scenario(Set<Integer> atoms, NumberExpr value) {
    }

    private record Step(Object owner, boolean passes, boolean sibling) {
    }

    private record Literals(Set<TooltipNode> required, Set<TooltipNode> forbidden) {
    }
}
