package com.yanny.ali.plugin.common.chance;

import com.yanny.aci.api.NumberDistribution;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.api.NumberFunctions;
import com.yanny.aci.api.NumberInterval;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

final class Expectation {
    private Expectation() {
    }

    @Nullable
    static NumberExpr mean(NumberExpr expr) {
        if (expr instanceof NumberExpr.Const || expr instanceof NumberExpr.Var) {
            return expr;
        } else if (expr instanceof NumberExpr.Lookup lookup) {
            return lookup(lookup);
        } else if (expr instanceof NumberExpr.Fn fn) {
            NumberExpr mean = function(fn);

            if (mean != null) {
                return mean;
            }
        }

        if (expr.vars().isEmpty()) {
            NumberDistribution distribution = expr.distribution();

            return distribution != null ? NumberExpr.constant(distribution.mean()) : null;
        }

        return isFixed(expr) ? expr : null;
    }

    static boolean isFixed(NumberExpr expr) {
        if (expr instanceof NumberExpr.Cond cond) {
            return cond.branches().stream().allMatch((b) -> isFixed(b.value())) && isFixed(cond.otherwise());
        }

        return isFixed(expr, List.copyOf(expr.vars()), 0);
    }

    @Nullable
    private static NumberExpr lookup(NumberExpr.Lookup lookup) {
        if (!isFixed(lookup.index())) {
            return null;
        }

        List<NumberExpr> values = means(lookup.values());
        NumberExpr fallback = lookup.fallback() != null ? mean(lookup.fallback()) : null;

        if (values == null || (lookup.fallback() != null && fallback == null)) {
            return null;
        }

        return NumberExpr.lookup(lookup.index(), values, fallback);
    }

    @Nullable
    private static NumberExpr function(NumberExpr.Fn fn) {
        ResourceLocation id = fn.id();

        if (id.equals(NumberFunctions.UNIFORM_INT) || id.equals(NumberFunctions.UNIFORM_FLOAT)) {
            List<NumberExpr> bounds = means(fn.args());

            return bounds != null ? NumberExpr.mul(NumberExpr.add(bounds.get(0), bounds.get(1)), NumberExpr.constant(0.5)) : null;
        } else if (id.equals(NumberFunctions.BINOMIAL)) {
            List<NumberExpr> parameters = means(fn.args());

            return parameters != null ? NumberExpr.mul(parameters.get(0), parameters.get(1)) : null;
        } else if (id.equals(NumberFunctions.DIV) && isFixed(fn.args().get(1))) {
            NumberExpr dividend = mean(fn.args().get(0));

            return dividend != null ? NumberExpr.div(dividend, fn.args().get(1)) : null;
        } else if (id.equals(NumberFunctions.ROUND)) {
            return isFixed(fn) ? fn : mean(fn.args().get(0));
        } else if (id.equals(NumberFunctions.ADD) || id.equals(NumberFunctions.SUB) || id.equals(NumberFunctions.MUL) || id.equals(NumberFunctions.NEG)) {
            List<NumberExpr> args = means(fn.args());

            return args != null ? NumberExpr.fn(id, args) : null;
        }

        return null;
    }

    @Nullable
    private static List<NumberExpr> means(List<NumberExpr> exprs) {
        List<NumberExpr> result = new ArrayList<>();

        for (NumberExpr expr : exprs) {
            NumberExpr mean = mean(expr);

            if (mean == null) {
                return null;
            }

            result.add(mean);
        }

        return result;
    }

    private static boolean isFixed(NumberExpr expr, List<NumberExpr.Var> variables, int index) {
        if (index == variables.size()) {
            NumberInterval bounds = expr.bounds();

            return bounds.lo() == bounds.hi();
        }

        NumberExpr.Var variable = variables.get(index);

        if (!ModelAnalysis.isStepped(variable)) {
            return false;
        }

        for (int value = (int) variable.min(); value <= variable.max(); value++) {
            if (!isFixed(expr.bind(variable, value), variables, index + 1)) {
                return false;
            }
        }

        return true;
    }
}
