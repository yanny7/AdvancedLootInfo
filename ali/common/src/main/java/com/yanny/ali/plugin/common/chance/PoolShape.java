package com.yanny.ali.plugin.common.chance;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.LootModel;
import org.jetbrains.annotations.NotNull;

import java.util.*;

final class PoolShape {
    private final LootModel.Pool pool;
    private final List<Object> parts = new ArrayList<>();
    private final List<LootModel.Candidate> candidates = new ArrayList<>();
    private final Set<TooltipNode> atoms = new LinkedHashSet<>();
    private final Set<NumberExpr.Var> chanceVariables = new LinkedHashSet<>();
    private final Set<NumberExpr.Var> countVariables = new LinkedHashSet<>();

    PoolShape(LootModel.Pool pool) {
        this.pool = pool;
        addPool(pool);
    }

    @NotNull
    LootModel.Pool pool() {
        return pool;
    }

    @NotNull
    List<LootModel.Candidate> candidates() {
        return candidates;
    }

    @NotNull
    Set<TooltipNode> atoms() {
        return atoms;
    }

    @NotNull
    Set<NumberExpr.Var> chanceVariables() {
        return chanceVariables;
    }

    @NotNull
    Key key(Set<TooltipNode> tableAtoms, Set<NumberExpr.Var> tableVariables) {
        return new Key(
                parts,
                tableAtoms.stream().filter(atoms::contains).toList(),
                tableVariables.stream().filter((v) -> chanceVariables.contains(v) || countVariables.contains(v)).toList()
        );
    }

    private void addPool(LootModel.Pool pool) {
        parts.add(pool.guard());
        parts.add(pool.rolls());
        parts.add(pool.entries().size());
        ModelAnalysis.atomsIn(pool.guard(), atoms);
        ModelAnalysis.variablesIn(pool.guard(), chanceVariables);
        atoms.addAll(pool.rolls().conditions());
        chanceVariables.addAll(pool.rolls().value().vars());
        pool.entries().forEach(this::addEntry);
    }

    private void addEntry(LootModel entry) {
        parts.add(entry.getClass());
        parts.add(entry.guard());
        ModelAnalysis.atomsIn(entry.guard(), atoms);
        ModelAnalysis.variablesIn(entry.guard(), chanceVariables);

        if (entry instanceof LootModel.Candidate candidate) {
            candidates.add(candidate);
            parts.add(candidate.weight());
            chanceVariables.addAll(candidate.weight().vars());
        }

        if (entry instanceof LootModel.Leaf leaf) {
            parts.add(leaf.multiplicity());
            parts.add(leaf.count());

            if (leaf.count() != null) {
                atoms.addAll(leaf.count().conditions());
                countVariables.addAll(leaf.count().value().vars());
            }
        } else if (entry instanceof LootModel.SubTable subTable) {
            parts.add(subTable.table().pools().size());
            subTable.table().pools().forEach(this::addPool);
        } else {
            List<LootModel> children = ModelAnalysis.children(entry);

            if (entry instanceof LootModel.Modified modified) {
                parts.add(modified.event());
            }

            parts.add(ModelAnalysis.mode(entry));
            parts.add(children.size());
            children.forEach(this::addEntry);
        }
    }

    record Key(List<Object> parts, List<TooltipNode> atoms, List<NumberExpr.Var> variables) {
    }
}
