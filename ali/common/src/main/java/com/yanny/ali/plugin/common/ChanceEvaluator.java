package com.yanny.ali.plugin.common;

import com.yanny.aci.api.NumberDistribution;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.Utils;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import com.yanny.ali.plugin.server.LootCount;
import org.jetbrains.annotations.NotNull;

import java.util.*;

public final class ChanceEvaluator {
    private static final double PRECISION = 1e12;
    private static final String UNKNOWN = Utils.modLoc("unknown_chance").toString();

    private final List<TooltipNode> atoms = new ArrayList<>();
    private final List<NumberExpr.Var> variables = new ArrayList<>();
    private final Map<LootModel, Prob> paths = new IdentityHashMap<>();
    private final Map<Key, Map<LootModel, Double>> evaluated = new HashMap<>();
    private final Map<LootModel, LootCount> results = new IdentityHashMap<>();
    private final LootModel.Table table;

    private ChanceEvaluator(LootModel.Table table) {
        this.table = table;
        collectTable(table, List.of());

        for (LootModel target : paths.keySet()) {
            results.put(target, result(target));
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

    private void collectTable(LootModel.Table table, List<Prob> path) {
        for (LootModel.Pool pool : table.pools()) {
            collectProb(pool.guard());

            List<Prob> poolPath = append(path, pool.guard());

            for (LootModel entry : pool.entries()) {
                collectEntry(entry, poolPath);
            }
        }
    }

    private void collectEntry(LootModel entry, List<Prob> path) {
        collectProb(entry.guard());

        List<Prob> entryPath = append(path, entry.guard());

        if (entry instanceof LootModel.Leaf leaf) {
            collectVariables(leaf.weight());
            paths.put(leaf, Prob.and(entryPath));
        } else if (entry instanceof LootModel.SubTable subTable) {
            collectVariables(subTable.weight());
            paths.put(subTable, Prob.and(entryPath));
            collectTable(subTable.table(), entryPath);
        } else if (entry instanceof LootModel.Composite composite) {
            List<LootModel> children = composite.children();

            for (int i = 0; i < children.size(); i++) {
                List<Prob> childPath = new ArrayList<>(entryPath);

                for (int j = 0; j < i; j++) {
                    if (composite.mode() == LootModel.Mode.FIRST) {
                        childPath.add(Prob.not(passes(children.get(j))));
                    } else if (composite.mode() == LootModel.Mode.SEQUENCE) {
                        childPath.add(passes(children.get(j)));
                    }
                }

                collectEntry(children.get(i), childPath);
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

    @NotNull
    private static Prob passes(LootModel entry) {
        if (entry instanceof LootModel.Composite composite) {
            List<Prob> children = composite.children().stream().map(ChanceEvaluator::passes).toList();

            if (composite.mode() == LootModel.Mode.SEQUENCE) {
                List<Prob> terms = new ArrayList<>(children);

                terms.add(0, composite.guard());
                return Prob.and(terms);
            } else if (composite.mode() == LootModel.Mode.FIRST) {
                return Prob.and(List.of(composite.guard(), Prob.or(children)));
            }
        }

        return entry.guard();
    }

    @NotNull
    private LootCount result(LootModel target) {
        Literals literals = literals(paths.get(target), true);

        if (!literals.required().isEmpty()) {
            return LootCount.of(expr(target, indexes(literals.required())));
        }

        NumberExpr otherwise = expr(target, Set.of());
        List<NumberExpr.Branch> branches = new ArrayList<>();
        List<TooltipNode> conditions = new ArrayList<>();

        for (int i = 0; i < atoms.size(); i++) {
            if (literals.forbidden().contains(atoms.get(i))) {
                continue;
            }

            NumberExpr value = expr(target, Set.of(i));

            if (!value.equals(otherwise)) {
                branches.add(new NumberExpr.Branch(conditions.size(), value));
                conditions.add(atoms.get(i));
            }
        }

        return new LootCount(NumberExpr.cond(branches, otherwise), conditions);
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
    private NumberExpr expr(LootModel target, Set<Integer> scenario) {
        return expr(target, scenario, new double[variables.size()], 0);
    }

    @NotNull
    private NumberExpr expr(LootModel target, Set<Integer> scenario, double[] values, int index) {
        if (index == variables.size()) {
            double chance = evaluate(scenario, values).getOrDefault(target, 0.0);

            if (Double.isNaN(chance)) {
                return NumberExpr.opaque(UNKNOWN);
            }

            return NumberExpr.constant(Math.round(chance * PRECISION) / PRECISION);
        }

        NumberExpr.Var variable = variables.get(index);
        List<NumberExpr> rows = new ArrayList<>();

        for (int value = (int) variable.min(); value <= variable.max(); value++) {
            values[index] = value;
            rows.add(expr(target, scenario, values, index + 1));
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

            new Run(scenario, values).table(table, 1, chances);
            return chances;
        });
    }

    @NotNull
    private IDataNode buildTable(LootModel.Table table) {
        List<IDataNode> pools = new ArrayList<>();

        for (LootModel.Pool pool : table.pools()) {
            pools.add(pool.factory().apply(pool.entries().stream().map(this::buildEntry).toList()));
        }

        return table.factory().apply(pools);
    }

    @NotNull
    private IDataNode buildEntry(LootModel entry) {
        if (entry instanceof LootModel.Leaf leaf) {
            return leaf.factory().apply(results.get(leaf));
        } else if (entry instanceof LootModel.SubTable subTable) {
            return subTable.factory().apply(results.get(subTable), buildTable(subTable.table()));
        }

        LootModel.Composite composite = (LootModel.Composite) entry;

        return composite.factory().apply(composite.children().stream().map(this::buildEntry).toList());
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

        private Run(Set<Integer> scenario, double[] values) {
            this.scenario = scenario;
            this.values = values;
        }

        private void table(LootModel.Table table, double factor, Map<LootModel, Double> chances) {
            for (LootModel.Pool pool : table.pools()) {
                double guard = probability(pool.guard());

                if (guard == 0) {
                    continue;
                }

                List<LootModel> targets = new ArrayList<>();

                pool.entries().forEach((e) -> targets(e, targets));

                for (LootModel target : targets) {
                    double chance = factor * guard * pick(pool.entries(), target);

                    chances.put(target, chance);

                    if (target instanceof LootModel.SubTable subTable && chance > 0) {
                        table(subTable.table(), chance, chances);
                    }
                }
            }
        }

        private void targets(LootModel entry, List<LootModel> targets) {
            if (entry instanceof LootModel.Composite composite) {
                composite.children().forEach((c) -> targets(c, targets));
            } else {
                targets.add(entry);
            }
        }

        private double pick(List<LootModel> entries, LootModel target) {
            Map<State, Double> states = Map.of(new State(true, false, 0), 1.0);

            for (LootModel entry : entries) {
                states = combine(states, offers(entry, target));
            }

            double weight = weight(target);
            double chance = 0;

            for (Map.Entry<State, Double> state : states.entrySet()) {
                if (state.getKey().marked()) {
                    double total = weight + state.getKey().sum();

                    if (Double.isNaN(total)) {
                        return Double.NaN;
                    }
                    if (total > 0) {
                        chance += state.getValue() * weight / total;
                    }
                }
            }

            return chance;
        }

        @NotNull
        private Map<State, Double> offers(LootModel entry, LootModel target) {
            double guard = probability(entry.guard());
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
            Map<State, Double> states = Map.of(new State(composite.mode() != LootModel.Mode.FIRST, false, 0), 1.0);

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

    private record Literals(Set<TooltipNode> required, Set<TooltipNode> forbidden) {
    }
}
