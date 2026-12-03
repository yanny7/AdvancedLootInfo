package com.yanny.ali.plugin.common.chance;

import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.Prob;
import org.jetbrains.annotations.NotNull;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

record Literals(Set<TooltipNode> required, Set<TooltipNode> forbidden) {
    @NotNull
    static Literals derive(Prob path) {
        Set<TooltipNode> required = new LinkedHashSet<>();
        Set<TooltipNode> forbidden = new LinkedHashSet<>();

        while (true) {
            Literals literals = of(assign(path, required, forbidden), true);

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
    private static Literals of(Prob prob, boolean positive) {
        if (prob instanceof Prob.Atom atom) {
            return positive ? new Literals(Set.of(atom.condition()), Set.of()) : new Literals(Set.of(), Set.of(atom.condition()));
        } else if (prob instanceof Prob.Not not) {
            return of(not.term(), !positive);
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
            Literals literals = of(term, positive);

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
            Literals literals = of(term, positive);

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
}
