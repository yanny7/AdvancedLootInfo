package com.yanny.ali.api;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.api.NumberInterval;
import com.yanny.aci.tooltip.TooltipNode;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public sealed interface Prob {
    Prob ALWAYS = new Const(1);
    Prob NEVER = new Const(0);

    record Const(double value) implements Prob {
    }

    record Atom(TooltipNode condition) implements Prob {
    }

    record Not(Prob term) implements Prob {
    }

    record And(List<Prob> terms) implements Prob {
        public And {
            terms = List.copyOf(terms);
        }
    }

    record Or(List<Prob> terms) implements Prob {
        public Or {
            terms = List.copyOf(terms);
        }
    }

    record Chance(NumberExpr value) implements Prob {
    }

    record InRange(NumberExpr value, NumberInterval range) implements Prob {
    }

    record If(Prob test, Prob onTrue, Prob onFalse) implements Prob {
    }

    @NotNull
    static Prob constant(double value) {
        return new Const(Math.min(Math.max(value, 0), 1));
    }

    @NotNull
    static Prob atom(TooltipNode condition) {
        return new Atom(condition);
    }

    @NotNull
    static Prob chance(NumberExpr value) {
        if (value instanceof NumberExpr.Const c) {
            return constant(c.value());
        }

        return new Chance(value);
    }

    @NotNull
    static Prob not(Prob term) {
        if (term instanceof Const c) {
            return constant(1 - c.value());
        }
        if (term instanceof Not not) {
            return not.term();
        }

        return new Not(term);
    }

    @NotNull
    static Prob and(List<Prob> terms) {
        List<Prob> kept = new ArrayList<>();

        for (Prob term : terms) {
            if (term instanceof And and) {
                kept.addAll(and.terms());
            } else if (term.equals(NEVER)) {
                return NEVER;
            } else if (!term.equals(ALWAYS)) {
                kept.add(term);
            }
        }

        if (kept.isEmpty()) {
            return ALWAYS;
        }

        return kept.size() == 1 ? kept.get(0) : new And(kept);
    }

    @NotNull
    static Prob or(List<Prob> terms) {
        List<Prob> kept = new ArrayList<>();

        for (Prob term : terms) {
            if (term instanceof Or or) {
                kept.addAll(or.terms());
            } else if (term.equals(ALWAYS)) {
                return ALWAYS;
            } else if (!term.equals(NEVER)) {
                kept.add(term);
            }
        }

        if (kept.isEmpty()) {
            return NEVER;
        }

        return kept.size() == 1 ? kept.get(0) : new Or(kept);
    }
}
