package com.yanny.ali.plugin.common.chance;

import com.yanny.aci.api.NumberExpr;
import com.yanny.ali.api.Guarded;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class SymbolicRun {
    private static final int MAX_FORMULA_STATES = 4;

    private final ModelAnalysis analysis;
    private final Set<Integer> scenario;
    private final Map<Guarded, Double> forced;

    SymbolicRun(ModelAnalysis analysis, Set<Integer> scenario, Map<Guarded, Double> forced) {
        this.analysis = analysis;
        this.scenario = scenario;
        this.forced = forced;
    }

    @Nullable
    NumberExpr probability(Prob prob) {
        if (prob instanceof Prob.Const c) {
            return NumberExpr.constant(c.value());
        } else if (prob instanceof Prob.Atom atom) {
            return NumberExpr.constant(scenario.contains(analysis.atoms().indexOf(atom.condition())) ? 1 : 0);
        } else if (prob instanceof Prob.Not not) {
            NumberExpr term = probability(not.term());

            return term == null ? null : NumberExpr.sub(NumberExpr.constant(1), term);
        } else if (prob instanceof Prob.And and) {
            NumberExpr product = NumberExpr.constant(1);

            for (Prob term : and.terms()) {
                NumberExpr chance = probability(term);

                if (chance == null) {
                    return null;
                }

                product = NumberExpr.mul(product, chance);
            }

            return product;
        } else if (prob instanceof Prob.Or or) {
            NumberExpr none = NumberExpr.constant(1);

            for (Prob term : or.terms()) {
                NumberExpr chance = probability(term);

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

    @Nullable
    NumberExpr conditional(LootModel.Candidate target) {
        List<Guarded> chain = analysis.info(target).chain();
        NumberExpr result = NumberExpr.constant(1);

        for (int i = 0; i < chain.size(); i++) {
            if (chain.get(i) instanceof LootModel.Pool pool) {
                NumberExpr pick = pick(pool.entries(), ModelAnalysis.marked(chain, i, target));

                if (pick == null) {
                    return null;
                }

                result = NumberExpr.mul(result, pick);
            }
        }

        return result;
    }

    @Nullable
    private NumberExpr pick(List<LootModel> entries, LootModel.Candidate target) {
        List<State> states = List.of(new State(NumberExpr.constant(1), true, false, List.of()));

        for (LootModel entry : entries) {
            List<State> offers = offers(entry, target);

            if (offers == null) {
                return null;
            }

            states = combine(states, offers);

            if (states.size() > MAX_FORMULA_STATES) {
                return null;
            }
        }

        NumberExpr weight = target.weight();
        List<NumberExpr> terms = new ArrayList<>();

        for (State state : states) {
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
    private List<State> offers(LootModel entry, LootModel.Candidate target) {
        NumberExpr guard = forced.containsKey(entry) ? NumberExpr.constant(forced.get(entry)) : probability(entry.guard());

        if (guard == null) {
            return null;
        }
        if (guard.equals(NumberExpr.constant(0))) {
            return List.of(new State(NumberExpr.constant(1), false, false, List.of()));
        }

        List<State> passed;

        if (entry instanceof LootModel.Leaf leaf) {
            passed = List.of(candidate(entry == target, leaf.weight(), leaf.multiplicity()));
        } else if (entry instanceof LootModel.SubTable subTable) {
            passed = List.of(candidate(entry == target, subTable.weight(), 1));
        } else {
            passed = group(entry, target);
        }

        if (passed == null || guard.equals(NumberExpr.constant(1))) {
            return passed;
        }

        List<State> result = new ArrayList<>();

        result.add(new State(NumberExpr.sub(NumberExpr.constant(1), guard), false, false, List.of()));
        passed.forEach((p) -> result.add(new State(NumberExpr.mul(guard, p.probability()), p.passed(), p.marked(), p.others())));
        return result;
    }

    @NotNull
    private static State candidate(boolean marked, NumberExpr weight, int multiplicity) {
        int others = marked ? multiplicity - 1 : multiplicity;
        List<NumberExpr> weights = new ArrayList<>();

        if (others > 0 && !weight.equals(NumberExpr.constant(0))) {
            weights.add(others == 1 ? weight : NumberExpr.mul(NumberExpr.constant(others), weight));
        }

        return new State(NumberExpr.constant(1), true, marked, weights);
    }

    @Nullable
    private List<State> group(LootModel entry, LootModel.Candidate target) {
        LootModel.Mode mode = ModelAnalysis.mode(entry);
        List<State> states = List.of(new State(NumberExpr.constant(1), mode != LootModel.Mode.FIRST, false, List.of()));

        for (LootModel child : ModelAnalysis.children(entry)) {
            List<State> offers = offers(child, target);

            if (offers == null) {
                return null;
            }

            if (mode == LootModel.Mode.ALL) {
                states = combine(states, offers);
            } else {
                states = fold(states, offers, mode == LootModel.Mode.SEQUENCE);
            }

            if (states.size() > MAX_FORMULA_STATES) {
                return null;
            }
        }

        return states;
    }

    @NotNull
    private static List<State> fold(List<State> states, List<State> offers, boolean continueWhilePassed) {
        List<State> result = new ArrayList<>();

        for (State state : states) {
            if (state.passed() != continueWhilePassed) {
                result.add(state);
                continue;
            }

            for (State offer : offers) {
                result.add(new State(NumberExpr.mul(state.probability(), offer.probability()), offer.passed(), state.marked() || offer.marked(),
                        append(state.others(), offer.others())));
            }
        }

        return result;
    }

    @NotNull
    private static List<State> combine(List<State> states, List<State> offers) {
        List<State> result = new ArrayList<>();

        for (State state : states) {
            for (State offer : offers) {
                result.add(new State(NumberExpr.mul(state.probability(), offer.probability()), state.passed(), state.marked() || offer.marked(),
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

    private record State(NumberExpr probability, boolean passed, boolean marked, List<NumberExpr> others) {
    }
}
