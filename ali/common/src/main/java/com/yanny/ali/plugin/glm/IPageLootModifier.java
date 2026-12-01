package com.yanny.ali.plugin.glm;

import com.yanny.ali.api.IOperation;
import com.yanny.ali.api.Modification;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public interface IPageLootModifier {
    @NotNull
    PageMatch test(LootPage page);

    @NotNull
    default List<IOperation> getOperations(LootPage page, PageMatch match) {
        return List.of();
    }

    @NotNull
    default List<Modification> getModifications(LootPage page, PageMatch match) {
        return List.of();
    }

    default boolean isAutoDetected() {
        return false;
    }
}
