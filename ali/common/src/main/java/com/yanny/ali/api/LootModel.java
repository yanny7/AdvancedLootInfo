package com.yanny.ali.api;

import com.mojang.datafixers.util.Either;
import com.yanny.aci.api.NumberExpr;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Function;

public sealed interface LootModel extends Guarded {
    @NotNull
    LootModel copy();

    enum Mode {
        ALL,
        SEQUENCE,
        FIRST
    }

    sealed interface Candidate extends LootModel permits Leaf, SubTable {
        NumberExpr weight();
    }

    record Leaf(Prob guard, NumberExpr weight, int multiplicity, @Nullable Either<ItemStack, TagKey<? extends ItemLike>> item, @Nullable LootCount count,
                LeafFactory factory) implements Candidate {
        @NotNull
        @Override
        public Leaf copy() {
            return new Leaf(guard, weight, multiplicity, item, count, factory);
        }
    }

    record Composite(Mode mode, Prob guard, List<LootModel> children, Function<List<IDataNode>, IDataNode> factory) implements LootModel {
        public Composite {
            children = List.copyOf(children);
        }

        @NotNull
        @Override
        public Composite copy() {
            return new Composite(mode, guard, children.stream().map(LootModel::copy).toList(), factory);
        }
    }

    record Modified(Prob guard, Prob event, Leaf effect, LootModel original, ModifiedFactory factory) implements LootModel {
        @NotNull
        @Override
        public Modified copy() {
            return new Modified(guard, event, effect.copy(), original.copy(), factory);
        }
    }

    record SubTable(Prob guard, NumberExpr weight, Table table, @Nullable ResourceLocation id, SubTableFactory factory) implements Candidate {
        @NotNull
        @Override
        public SubTable copy() {
            return new SubTable(guard, weight, table.copy(), id, factory);
        }
    }

    record Pool(Prob guard, LootCount rolls, List<LootModel> entries, Function<List<IDataNode>, IDataNode> factory) implements Guarded {
        public Pool {
            entries = List.copyOf(entries);
        }

        public Pool(Prob guard, List<LootModel> entries, Function<List<IDataNode>, IDataNode> factory) {
            this(guard, LootCount.of(NumberExpr.constant(1)), entries, factory);
        }

        @NotNull
        public Pool copy() {
            return new Pool(guard, rolls, entries.stream().map(LootModel::copy).toList(), factory);
        }
    }

    record Table(List<Pool> pools, Function<List<IDataNode>, IDataNode> factory) {
        public Table {
            pools = List.copyOf(pools);
        }

        @NotNull
        public Table copy() {
            return new Table(pools.stream().map(Pool::copy).toList(), factory);
        }
    }

    @FunctionalInterface
    interface LeafFactory {
        @Nullable
        IDataNode create(LootChance chance);
    }

    @FunctionalInterface
    interface SubTableFactory {
        @Nullable
        IDataNode create(LootChance chance, IDataNode table);
    }

    @FunctionalInterface
    interface ModifiedFactory {
        @Nullable
        IDataNode create(@Nullable IDataNode modified, @Nullable IDataNode original);
    }
}
