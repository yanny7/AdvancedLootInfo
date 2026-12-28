package com.yanny.ali.plugin.common;

import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.LootModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public final class ScanCache {
    private static final ScanCache SHARED = new ScanCache();

    private static ScanCache current = SHARED;

    private final Map<Instances, TooltipNode> sections = new HashMap<>();
    private final Map<SubTableKey, LootModel.Table> subTables = new HashMap<>();

    private ScanCache() {
    }

    public static void clear() {
        SHARED.sections.clear();
        SHARED.subTables.clear();
        current = SHARED;
    }

    public static void setBlock(@Nullable Block block) {
        current = block == null ? SHARED : new ScanCache();
    }

    @NotNull
    public static TooltipNode section(List<?> values, Supplier<TooltipNode> builder) {
        Instances key = new Instances(values);
        TooltipNode section = current.sections.get(key);

        if (section == null) {
            section = builder.get();
            current.sections.put(key, section);
        }

        return section;
    }

    @NotNull
    static LootModel.Table subTable(ResourceLocation id, List<LootItemFunction> functions, List<LootItemCondition> conditions, Supplier<LootModel.Table> builder) {
        SubTableKey key = new SubTableKey(id, new Instances(functions), new Instances(conditions));
        LootModel.Table table = current.subTables.get(key);

        if (table == null) {
            table = builder.get();
            current.subTables.put(key, table);
        }

        return table.copy();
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
