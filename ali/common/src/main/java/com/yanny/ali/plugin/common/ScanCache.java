package com.yanny.ali.plugin.common;

import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.LootModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public final class ScanCache {
    private static final Map<Instances, TooltipNode> SECTIONS = new HashMap<>();
    private static final Map<SubTableKey, LootModel.Table> SUB_TABLES = new HashMap<>();

    private ScanCache() {
    }

    public static void clear() {
        SECTIONS.clear();
        SUB_TABLES.clear();
    }

    @NotNull
    public static TooltipNode section(List<?> values, Supplier<TooltipNode> builder) {
        Instances key = new Instances(values);
        TooltipNode section = SECTIONS.get(key);

        if (section == null) {
            section = builder.get();
            SECTIONS.put(key, section);
        }

        return section;
    }

    @NotNull
    static LootModel.Table subTable(ResourceLocation id, List<LootItemFunction> functions, List<LootItemCondition> conditions, Supplier<LootModel.Table> builder) {
        SubTableKey key = new SubTableKey(id, new Instances(functions), new Instances(conditions));
        LootModel.Table table = SUB_TABLES.get(key);

        if (table == null) {
            table = builder.get();
            SUB_TABLES.put(key, table);
        }

        return copy(table);
    }

    @NotNull
    private static LootModel.Table copy(LootModel.Table table) {
        return new LootModel.Table(table.pools().stream()
                .map((p) -> new LootModel.Pool(p.guard(), p.rolls(), p.entries().stream().map(ScanCache::copy).toList(), p.factory()))
                .toList(), table.factory());
    }

    @NotNull
    private static LootModel copy(LootModel entry) {
        if (entry instanceof LootModel.Leaf leaf) {
            return new LootModel.Leaf(leaf.guard(), leaf.weight(), leaf.multiplicity(), leaf.item(), leaf.count(), leaf.factory());
        } else if (entry instanceof LootModel.Composite composite) {
            return new LootModel.Composite(composite.mode(), composite.guard(), composite.children().stream().map(ScanCache::copy).toList(), composite.factory());
        } else if (entry instanceof LootModel.Modified modified) {
            return new LootModel.Modified(modified.guard(), (LootModel.Leaf) copy(modified.effect()), copy(modified.original()), modified.factory());
        }

        LootModel.SubTable subTable = (LootModel.SubTable) entry;

        return new LootModel.SubTable(subTable.guard(), subTable.weight(), copy(subTable.table()), subTable.id(), subTable.factory());
    }

    private record SubTableKey(ResourceLocation id, Instances functions, Instances conditions) {
    }

    private record Instances(List<?> values) {
        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Instances instances) || instances.values.size() != values.size()) {
                return false;
            }

            for (int i = 0; i < values.size(); i++) {
                if (values.get(i) != instances.values.get(i)) {
                    return false;
                }
            }

            return true;
        }

        @Override
        public int hashCode() {
            int hash = 1;

            for (Object value : values) {
                hash = 31 * hash + System.identityHashCode(value);
            }

            return hash;
        }
    }
}
