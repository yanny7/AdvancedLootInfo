package com.yanny.ali.plugin.common.chance;

import com.yanny.aci.api.NumberDistribution;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.api.NumberInterval;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.Guarded;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;

final class NumericRun {
    private static final Map<State, Double> NOTHING = Map.of(new State(true, false, 0), 1.0);

    private final ModelAnalysis analysis;
    private final Set<Integer> scenario;
    private final double[] values;
    private final Map<Guarded, Double> forced;
    private final Map<LootModel.Pool, Map<ShareKey, Map<LootModel.Candidate, Double>>> shareCache;
    private final Map<LootModel.Pool, Map<LootModel.Candidate, Double>> shares = new IdentityHashMap<>();
    private final Map<Prob, Double> probabilities = new IdentityHashMap<>();
    private final Map<LootModel.Candidate, Double> weights = new IdentityHashMap<>();
    private final Map<LootModel.Pool, Shape> rolls = new IdentityHashMap<>();

    private NumericRun(ModelAnalysis analysis, Set<Integer> scenario, double[] values, Map<Guarded, Double> forced,
                       Map<LootModel.Pool, Map<ShareKey, Map<LootModel.Candidate, Double>>> shareCache) {
        this.analysis = analysis;
        this.scenario = scenario;
        this.values = values;
        this.forced = forced;
        this.shareCache = shareCache;
    }

    @NotNull
    static NumericRun cached(ModelAnalysis analysis, Set<Integer> scenario, double[] values, Map<LootModel.Pool, Map<ShareKey, Map<LootModel.Candidate, Double>>> shareCache) {
        return new NumericRun(analysis, scenario, values, Map.of(), shareCache);
    }

    @NotNull
    static NumericRun forced(ModelAnalysis analysis, Set<Integer> scenario, double[] values, Map<Guarded, Double> forced) {
        return new NumericRun(analysis, scenario, values, forced, new IdentityHashMap<>());
    }

    @NotNull
    Fold fold(LootModel.Candidate target, int factor, boolean high) {
        TargetInfo info = analysis.info(target);
        Fold fold = fold(info.pools(), 0, true, factor, high);

        if (info.isSingleRoll()) {
            return fold;
        }

        List<LootModel.Modified> drawnOnce = info.modifications().stream().filter((m) -> isRandom(probability(m.event()))).toList();

        if (drawnOnce.isEmpty()) {
            return fold;
        }

        return new Fold(fold.roll(), once(target, drawnOnce, 0, new IdentityHashMap<>(forced), factor, high), fold.expected());
    }

    private double once(LootModel.Candidate target, List<LootModel.Modified> modifications, int index, Map<Guarded, Double> drawn, int factor, boolean high) {
        if (index == modifications.size()) {
            return forced(analysis, scenario, values, drawn).fold(analysis.info(target).pools(), 0, true, factor, high).once();
        }

        LootModel.Modified modified = modifications.get(index);
        double event = probability(modified.event());
        double perStack = probability(modified.effect().guard()) / event;
        double result = 0;

        if (target == modified.effect() || perStack < 1 || Double.isNaN(perStack)) {
            drawn.put(modified.effect(), perStack);
            result += event * once(target, modifications, index + 1, drawn, factor, high);
        }
        if (target != modified.effect()) {
            drawn.put(modified.effect(), 0.0);
            result += (1 - event) * once(target, modifications, index + 1, drawn, factor, high);
        }

        return result;
    }

    private static boolean isRandom(double probability) {
        return probability > 0 && probability < 1;
    }

    @NotNull
    private Fold fold(List<TargetInfo.PathPool> path, int index, boolean reached, int factor, boolean high) {
        LootModel.Pool pool = path.get(index).pool();
        double guard = guard(pool);
        double share = reached && guard != 0 ? shares.computeIfAbsent(pool, this::shares).get(path.get(index).wanted()) : 0;
        double success;
        double expected;

        if (index == path.size() - 1) {
            success = Math.min(1, factor * share);
            expected = success;
        } else {
            Fold inner = fold(path, index + 1, share != 0, factor, high);

            success = Math.min(1, share * inner.once());
            expected = share * inner.expected();
        }

        Shape shape = rolls.computeIfAbsent(pool, (p) -> Shape.of(resolve(p.rolls(), analysis.variables(), values)));

        return new Fold(guard * success, guard * (1 - shape.generating(1 - success, high)), guard * shape.mean(high) * expected);
    }

    @NotNull
    NumberExpr resolve(LootCount number, List<NumberExpr.Var> variables, double[] values) {
        NumberExpr bound = number.value();

        if (bound instanceof NumberExpr.Const) {
            return bound;
        }

        for (int i = 0; i < variables.size(); i++) {
            bound = bound.bind(variables.get(i), values[i]);
        }

        return bound.transform((e) -> e instanceof NumberExpr.Cond cond ? decide(cond, number.conditions()) : e);
    }

    record Shape(NumberExpr value, @Nullable NumberDistribution distribution, NumberInterval bounds) {
        @NotNull
        static Shape of(NumberExpr value) {
            if (value instanceof NumberExpr.Const) {
                return new Shape(value, null, value.bounds());
            }

            NumberDistribution distribution = value.distribution();

            return new Shape(value, distribution != null ? distribution.clamp(0, Double.POSITIVE_INFINITY) : null, value.bounds());
        }

        double mean(boolean high) {
            if (value instanceof NumberExpr.Const c) {
                return Math.max(0, c.value());
            } else if (distribution != null) {
                return distribution.mean();
            } else if (!bounds.isBounded()) {
                return Double.NaN;
            }

            return Math.max(0, high ? bounds.hi() : bounds.lo());
        }

        double generating(double x, boolean high) {
            if (value instanceof NumberExpr.Const c) {
                return Math.pow(x, Math.max(0, c.value()));
            } else if (distribution != null && distribution.isDiscrete()) {
                double result = 0;

                for (Map.Entry<Double, Double> atom : distribution.atoms().entrySet()) {
                    result += atom.getValue() * Math.pow(x, atom.getKey());
                }

                return result;
            } else if (!bounds.isBounded()) {
                return Double.NaN;
            }

            return Math.pow(x, Math.max(0, Math.floor(high ? bounds.hi() : bounds.lo())));
        }
    }

    @NotNull
    private NumberExpr decide(NumberExpr.Cond cond, List<TooltipNode> conditions) {
        for (NumberExpr.Branch branch : cond.branches()) {
            if (branch.condition() >= 0 && branch.condition() < conditions.size() && scenario.contains(analysis.atoms().indexOf(conditions.get(branch.condition())))) {
                return branch.value();
            }
        }

        return cond.otherwise();
    }

    double conditional(LootModel.Candidate target) {
        double result = 1;

        for (TargetInfo.PathPool step : analysis.info(target).pools()) {
            double guard = guard(step.pool());

            if (guard == 0) {
                return 0;
            }

            result *= guard * pick(step.pool().entries(), step.wanted());
        }

        return result;
    }

    double value(NumberExpr expr) {
        NumberExpr bound = bind(expr);

        if (bound instanceof NumberExpr.Const c) {
            return c.value();
        }

        NumberDistribution distribution = bound.distribution();

        return distribution != null && distribution.single().isPresent() ? distribution.single().getAsDouble() : Double.NaN;
    }

    private double guard(Guarded owner) {
        return forced.containsKey(owner) ? forced.get(owner) : probability(owner.guard());
    }

    @NotNull
    private Map<LootModel.Candidate, Double> shares(LootModel.Pool pool) {
        ModelAnalysis.PoolInputs inputs = analysis.inputs(pool);
        ShareKey key = new ShareKey(inputs.atoms().stream().filter(scenario::contains).toList(), inputs.entryVariables().stream().map((i) -> values[i]).toList());

        return shareCache.computeIfAbsent(pool, (p) -> new HashMap<>()).computeIfAbsent(key, (k) -> computeShares(pool.entries()));
    }

    @NotNull
    private Map<LootModel.Candidate, Double> computeShares(List<LootModel> entries) {
        Map<LootModel.Candidate, Double> result = new IdentityHashMap<>();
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
            List<LootModel.Candidate> targets = new ArrayList<>();

            targets(entries.get(i), targets);

            for (LootModel.Candidate target : targets) {
                Map<State, Double> states = combine(before.get(i), offers(entries.get(i), target));

                result.put(target, share(states, after.get(i + 1), weight(target)));
            }
        }

        return result;
    }

    private static void targets(LootModel entry, List<LootModel.Candidate> targets) {
        if (entry instanceof LootModel.Candidate candidate) {
            targets.add(candidate);
        } else {
            ModelAnalysis.children(entry).forEach((c) -> targets(c, targets));
        }
    }

    private double pick(List<LootModel> entries, LootModel.Candidate target) {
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
    private Map<State, Double> offers(LootModel entry, @Nullable LootModel.Candidate target) {
        double guard = guard(entry);
        Map<State, Double> result = new HashMap<>();

        if (guard < 1 || Double.isNaN(guard)) {
            result.put(new State(false, false, 0), 1 - guard);
        }

        if (guard == 0) {
            return result;
        }

        Map<State, Double> passed;

        if (entry instanceof LootModel.Leaf leaf) {
            passed = candidate(entry == target, weight(leaf), leaf.multiplicity());
        } else if (entry instanceof LootModel.SubTable subTable) {
            passed = candidate(entry == target, weight(subTable), 1);
        } else {
            passed = group(entry, target);
        }

        passed.forEach((s, p) -> result.merge(s, guard * p, Double::sum));
        return result;
    }

    @NotNull
    private static Map<State, Double> candidate(boolean marked, double weight, int multiplicity) {
        double others = marked ? (multiplicity - 1) * weight : multiplicity * weight;

        return Map.of(new State(true, marked, others), 1.0);
    }

    @NotNull
    private Map<State, Double> group(LootModel entry, @Nullable LootModel.Candidate target) {
        LootModel.Mode mode = ModelAnalysis.mode(entry);
        Map<State, Double> states = Map.of(new State(mode != LootModel.Mode.FIRST, false, 0), 1.0);

        for (LootModel child : ModelAnalysis.children(entry)) {
            Map<State, Double> offers = offers(child, target);

            if (mode == LootModel.Mode.ALL) {
                states = combine(states, offers);
            } else {
                states = fold(states, offers, mode == LootModel.Mode.SEQUENCE);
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

    private double weight(LootModel.Candidate entry) {
        Double known = weights.get(entry);

        if (known == null) {
            NumberExpr weight = entry.weight();

            known = weight instanceof NumberExpr.Const c ? c.value() : value(weight);
            weights.put(entry, known);
        }

        return known;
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
            return scenario.contains(analysis.atoms().indexOf(atom.condition())) ? 1 : 0;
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

        if (bound instanceof NumberExpr.Const) {
            return bound;
        }

        for (int i = 0; i < analysis.variables().size(); i++) {
            bound = bound.bind(analysis.variables().get(i), values[i]);
        }

        return bound;
    }

    record Fold(double roll, double once, double expected) {
    }

    record ShareKey(List<Integer> atoms, List<Double> values) {
    }

    private record State(boolean passed, boolean marked, double sum) {
    }
}
