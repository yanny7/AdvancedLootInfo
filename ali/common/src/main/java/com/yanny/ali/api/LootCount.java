package com.yanny.ali.api;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public record LootCount(NumberExpr value, List<TooltipNode> conditions, boolean tabulated) {
    public LootCount {
        conditions = List.copyOf(conditions);
    }

    public LootCount(NumberExpr value, List<TooltipNode> conditions) {
        this(value, conditions, false);
    }

    @NotNull
    public static LootCount of(NumberExpr value) {
        return new LootCount(value, List.of());
    }
}
