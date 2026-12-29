package com.yanny.ali.plugin.glm;

import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public record PageMatch(Match match, List<LootItemCondition> unexplained, boolean weak, boolean constant) {
    public static final PageMatch NO = new PageMatch(Match.NO, List.of());

    public PageMatch(Match match, List<LootItemCondition> unexplained) {
        this(match, unexplained, false);
    }

    public PageMatch(Match match, List<LootItemCondition> unexplained, boolean weak) {
        this(match, unexplained, weak, false);
    }

    @NotNull
    public Strength strength() {
        if (constant) {
            return Strength.CONSTANT;
        }

        return weak ? Strength.WEAK : Strength.STRONG;
    }

    public enum Strength {
        CONSTANT,
        WEAK,
        STRONG,
    }
}
