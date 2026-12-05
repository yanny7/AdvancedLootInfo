package com.yanny.ali.plugin.common;

import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.plugin.common.chance.ChanceEvaluator;
import com.yanny.ali.plugin.common.chance.Chances;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

public final class ModelNodeBuilder {
    private final Chances chances;

    private ModelNodeBuilder(Chances chances) {
        this.chances = chances;
    }

    @NotNull
    public static IDataNode build(LootModel.Table table) {
        return new ModelNodeBuilder(ChanceEvaluator.evaluate(table)).buildTable(table);
    }

    @NotNull
    private IDataNode buildTable(LootModel.Table table) {
        List<IDataNode> pools = new ArrayList<>();

        for (LootModel.Pool pool : table.pools()) {
            List<IDataNode> children = buildEntries(pool.entries());

            if (!children.isEmpty() || pool.entries().isEmpty()) {
                pools.add(pool.factory().apply(children));
            }
        }

        return table.factory().apply(pools);
    }

    @Nullable
    private IDataNode buildEntry(LootModel entry) {
        if (entry instanceof LootModel.Leaf leaf) {
            return leaf.factory().create(chances.total(leaf), chances.chance(leaf));
        } else if (entry instanceof LootModel.SubTable subTable) {
            return subTable.factory().create(chances.chance(subTable), buildTable(subTable.table()));
        } else if (entry instanceof LootModel.Modified modified) {
            return modified.factory().create(buildEntry(modified.effect()), buildEntry(modified.original()));
        }

        LootModel.Composite composite = (LootModel.Composite) entry;
        List<IDataNode> children = buildEntries(composite.children());

        return children.isEmpty() && !composite.children().isEmpty() ? null : composite.factory().apply(children);
    }

    @NotNull
    private List<IDataNode> buildEntries(List<LootModel> entries) {
        List<IDataNode> nodes = new ArrayList<>();

        for (LootModel entry : entries) {
            IDataNode node = buildEntry(entry);

            if (node != null) {
                nodes.add(node);
            }
        }

        return nodes;
    }
}
