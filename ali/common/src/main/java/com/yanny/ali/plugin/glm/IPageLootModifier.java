package com.yanny.ali.plugin.glm;

import com.yanny.ali.api.Modification;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public interface IPageLootModifier {
    @NotNull
    PageMatch test(LootPage page);

    @NotNull
    List<Modification> getModifications(LootPage page, PageMatch match);

    default boolean isAutoDetected() {
        return false;
    }
}
