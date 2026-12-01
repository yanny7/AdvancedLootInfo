package com.yanny.ali.api;

import com.mojang.datafixers.util.Either;
import com.yanny.aci.api.NumberExpr;
import com.yanny.ali.plugin.server.LootCount;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

public sealed interface LootModel {
    Prob guard();

    enum Mode {
        ALL,
        SEQUENCE,
        FIRST,
        MODIFIED
    }

    record Leaf(Prob guard, NumberExpr weight, int multiplicity, @Nullable Either<ItemStack, TagKey<? extends ItemLike>> item,
                BiFunction<LootCount, LootCount, IDataNode> factory) implements LootModel {
    }

    record Composite(Mode mode, Prob guard, List<LootModel> children, Function<List<IDataNode>, IDataNode> factory) implements LootModel {
        public Composite {
            children = List.copyOf(children);
        }
    }

    record SubTable(Prob guard, NumberExpr weight, Table table, @Nullable ResourceLocation id, BiFunction<LootCount, IDataNode, IDataNode> factory) implements LootModel {
    }

    record Pool(Prob guard, List<LootModel> entries, Function<List<IDataNode>, IDataNode> factory) {
        public Pool {
            entries = List.copyOf(entries);
        }
    }

    record Table(List<Pool> pools, Function<List<IDataNode>, IDataNode> factory) {
        public Table {
            pools = List.copyOf(pools);
        }
    }
}
