package com.yanny.ali.plugin.common.chance;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.Guarded;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import org.jetbrains.annotations.NotNull;

import java.util.*;

final class ModelAnalysis {
    private final List<TooltipNode> atoms = new ArrayList<>();
    private final List<NumberExpr.Var> variables = new ArrayList<>();
    private final Map<LootModel.Candidate, TargetInfo> targets = new IdentityHashMap<>();
    private final Map<LootModel.Pool, PoolInputs> inputs = new IdentityHashMap<>();

    ModelAnalysis(LootModel.Table table) {
        collectTable(table, List.of(), List.of(), List.of(), Set.of());
    }

    @NotNull
    List<TooltipNode> atoms() {
        return atoms;
    }

    @NotNull
    List<NumberExpr.Var> variables() {
        return variables;
    }

    @NotNull
    Set<LootModel.Candidate> targets() {
        return targets.keySet();
    }

    @NotNull
    TargetInfo info(LootModel.Candidate target) {
        return targets.get(target);
    }

    @NotNull
    PoolInputs inputs(LootModel.Pool pool) {
        return inputs.get(pool);
    }

    @NotNull
    List<NumberExpr.Var> variables(LootModel.Candidate target, boolean withRolls) {
        Set<NumberExpr.Var> found = new HashSet<>();

        for (LootModel.Pool pool : info(target).pools()) {
            found.addAll(inputs(pool).chanceVariables());

            if (withRolls) {
                found.addAll(pool.rolls().value().vars());
            }
        }

        return variables.stream().filter(found::contains).toList();
    }

    @NotNull
    static List<LootModel> children(LootModel entry) {
        if (entry instanceof LootModel.Composite composite) {
            return composite.children();
        } else if (entry instanceof LootModel.Modified modified) {
            return List.of(modified.effect(), modified.original());
        }

        return List.of();
    }

    @NotNull
    static LootModel.Mode mode(LootModel entry) {
        return entry instanceof LootModel.Composite composite ? composite.mode() : LootModel.Mode.FIRST;
    }

    @NotNull
    static LootModel.Candidate marked(List<Guarded> chain, int pool, LootModel.Candidate target) {
        for (int j = pool + 1; j < chain.size(); j++) {
            if (chain.get(j) instanceof LootModel.SubTable subTable) {
                return subTable;
            }
        }

        return target;
    }

    private void collectTable(LootModel.Table table, List<Prob> path, List<Guarded> chain, List<Step> preceding, Set<TooltipNode> outer) {
        for (LootModel.Pool pool : table.pools()) {
            collectProb(pool.guard());
            collectNumber(pool.rolls());

            List<Prob> poolPath = append(path, pool.guard());
            List<Guarded> poolChain = append(chain, pool);

            Set<TooltipNode> poolAtoms = new LinkedHashSet<>();
            Set<TooltipNode> reach = new LinkedHashSet<>(outer);

            pool.entries().forEach((e) -> poolAtoms(e, poolAtoms));
            reach.addAll(poolAtoms);

            for (LootModel entry : pool.entries()) {
                collectEntry(entry, poolPath, poolChain, preceding, poolAtoms, reach, List.of(), false);
            }

            inputs.put(pool, inputs(pool, poolAtoms));
        }
    }

    private void collectEntry(LootModel entry, List<Prob> path, List<Guarded> chain, List<Step> preceding, Set<TooltipNode> poolAtoms, Set<TooltipNode> reach,
                              List<Prob> modifiers, boolean effect) {
        collectProb(entry.guard());

        List<Prob> entryPath = append(path, entry.guard());
        List<Guarded> entryChain = append(chain, entry);

        if (entry instanceof LootModel.Leaf leaf && leaf.count() != null) {
            leaf.count().conditions().forEach(this::collectAtom);
        }

        if (entry instanceof LootModel.Candidate candidate) {
            Set<TooltipNode> targetReach = new LinkedHashSet<>(reach);

            atomsIn(Prob.and(entryPath), targetReach);
            collectVariables(candidate.weight());
            targets.put(candidate, new TargetInfo(
                    Prob.and(entryPath),
                    atomsIn(guards(effect ? chain : entryChain)),
                    atomsIn(effect ? append(modifiers, entry.guard()) : modifiers),
                    targetReach,
                    poolAtoms,
                    steps(entryChain, preceding),
                    entryChain,
                    entryChain.stream().filter(LootModel.Pool.class::isInstance).map(LootModel.Pool.class::cast).toList()
            ));

            if (candidate instanceof LootModel.SubTable subTable) {
                collectTable(subTable.table(), entryPath, entryChain, preceding, targetReach);
            }
        } else if (entry instanceof LootModel.Modified modified) {
            LootModel effectEntry = modified.effect();

            collectEntry(effectEntry, entryPath, entryChain, preceding, poolAtoms, reach, modifiers, true);
            collectEntry(modified.original(), entryPath, entryChain, append(preceding, new Step(effectEntry, false, true)), poolAtoms, reach,
                    append(modifiers, passes(effectEntry)), false);
        } else if (entry instanceof LootModel.Composite composite) {
            List<LootModel> children = composite.children();

            for (int i = 0; i < children.size(); i++) {
                List<Prob> childPath = new ArrayList<>(entryPath);
                List<Step> childPreceding = new ArrayList<>(preceding);

                for (int j = 0; j < i; j++) {
                    if (composite.mode() == LootModel.Mode.FIRST) {
                        childPath.add(Prob.not(passes(children.get(j))));
                        childPreceding.add(new Step(children.get(j), false, true));
                    } else if (composite.mode() == LootModel.Mode.SEQUENCE) {
                        childPath.add(passes(children.get(j)));
                        childPreceding.add(new Step(children.get(j), true, true));
                    }
                }

                collectEntry(children.get(i), childPath, entryChain, childPreceding, poolAtoms, reach, modifiers, false);
            }
        }
    }

    private void collectNumber(LootCount number) {
        number.conditions().forEach(this::collectAtom);
        collectVariables(number.value());
    }

    private void collectAtom(TooltipNode condition) {
        if (!atoms.contains(condition)) {
            atoms.add(condition);
        }
    }

    private void collectProb(Prob prob) {
        if (prob instanceof Prob.Atom atom) {
            collectAtom(atom.condition());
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
    private PoolInputs inputs(LootModel.Pool pool, Set<TooltipNode> poolAtoms) {
        Set<NumberExpr.Var> entryVariables = new HashSet<>();

        pool.entries().forEach((e) -> entryVariables(e, entryVariables));

        Set<NumberExpr.Var> chanceVariables = new HashSet<>(entryVariables);

        variablesIn(pool.guard(), chanceVariables);
        return new PoolInputs(
                poolAtoms.stream().map(atoms::indexOf).toList(),
                entryVariables.stream().map(variables::indexOf).filter((i) -> i >= 0).toList(),
                chanceVariables
        );
    }

    private static void entryVariables(LootModel entry, Set<NumberExpr.Var> found) {
        variablesIn(entry.guard(), found);

        if (entry instanceof LootModel.Candidate candidate) {
            found.addAll(candidate.weight().vars());
        }

        children(entry).forEach((c) -> entryVariables(c, found));
    }

    private static void poolAtoms(LootModel entry, Set<TooltipNode> found) {
        atomsIn(entry.guard(), found);
        children(entry).forEach((c) -> poolAtoms(c, found));
    }

    @NotNull
    private static Prob passes(LootModel entry) {
        if (entry instanceof LootModel.Candidate) {
            return entry.guard();
        }

        List<Prob> children = children(entry).stream().map(ModelAnalysis::passes).toList();
        LootModel.Mode mode = mode(entry);

        if (mode == LootModel.Mode.SEQUENCE) {
            List<Prob> terms = new ArrayList<>(children);

            terms.add(0, entry.guard());
            return Prob.and(terms);
        } else if (mode == LootModel.Mode.FIRST) {
            return Prob.and(List.of(entry.guard(), Prob.or(children)));
        }

        return entry.guard();
    }

    @NotNull
    private static List<Prob> guards(List<Guarded> chain) {
        return chain.stream().map(Guarded::guard).toList();
    }

    @NotNull
    private static List<Step> steps(List<Guarded> chain, List<Step> preceding) {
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

    private static void variablesIn(Prob prob, Set<NumberExpr.Var> found) {
        if (prob instanceof Prob.Not not) {
            variablesIn(not.term(), found);
        } else if (prob instanceof Prob.And and) {
            and.terms().forEach((t) -> variablesIn(t, found));
        } else if (prob instanceof Prob.Or or) {
            or.terms().forEach((t) -> variablesIn(t, found));
        } else if (prob instanceof Prob.If ifProb) {
            variablesIn(ifProb.test(), found);
            variablesIn(ifProb.onTrue(), found);
            variablesIn(ifProb.onFalse(), found);
        } else if (prob instanceof Prob.Chance chance) {
            found.addAll(chance.value().vars());
        } else if (prob instanceof Prob.InRange inRange) {
            found.addAll(inRange.value().vars());
        }
    }

    static boolean isStepped(NumberExpr.Var variable) {
        return Double.isFinite(variable.min()) && Double.isFinite(variable.max()) && variable.min() <= 0 && variable.max() >= 0
                && variable.min() == Math.floor(variable.min()) && variable.max() == Math.floor(variable.max());
    }

    @NotNull
    private static <T> List<T> append(List<T> list, T value) {
        List<T> result = new ArrayList<>(list);

        result.add(value);
        return result;
    }

    record PoolInputs(List<Integer> atoms, List<Integer> entryVariables, Set<NumberExpr.Var> chanceVariables) {
    }
}
