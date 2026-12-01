package com.yanny.ali.plugin.common.chance;

import com.yanny.aci.api.NumberDistribution;
import com.yanny.aci.api.NumberExpr;
import com.yanny.ali.api.Guarded;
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
    private final Map<Prob, Double> probabilities = new IdentityHashMap<>();
    private final Map<LootModel.Candidate, Double> weights = new IdentityHashMap<>();

    NumericRun(ModelAnalysis analysis, Set<Integer> scenario, double[] values, Map<Guarded, Double> forced) {
        this.analysis = analysis;
        this.scenario = scenario;
        this.values = values;
        this.forced = forced;
    }

    void table(LootModel.Table table, double factor, Map<LootModel, Double> chances) {
        for (LootModel.Pool pool : table.pools()) {
            double guard = guard(pool);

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
                List<LootModel.Candidate> targets = new ArrayList<>();

                targets(entries.get(i), targets);

                for (LootModel.Candidate target : targets) {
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

    double chain(LootModel.Candidate target) {
        List<Guarded> chain = analysis.info(target).chain();
        double result = 1;

        for (int i = 0; i < chain.size(); i++) {
            if (chain.get(i) instanceof LootModel.Pool pool) {
                double guard = guard(pool);

                if (guard == 0) {
                    return 0;
                }

                result *= guard * pick(pool.entries(), ModelAnalysis.marked(chain, i, target));
            }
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

        if (guard < 1) {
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

        for (int i = 0; i < analysis.variables().size(); i++) {
            bound = bound.bind(analysis.variables().get(i), values[i]);
        }

        return bound;
    }

    private record State(boolean passed, boolean marked, double sum) {
    }
}
