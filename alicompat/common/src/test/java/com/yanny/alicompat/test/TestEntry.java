package com.yanny.alicompat.test;

import com.mojang.serialization.MapCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntry;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import org.jetbrains.annotations.NotNull;

import java.util.Optional;
import java.util.function.Consumer;

public class TestEntry extends LootPoolEntryContainer {
    private final Item item;

    public TestEntry(Item item) {
        super(Optional.empty(), Optional.empty());
        this.item = item;
    }

    @NotNull
    @Override
    public MapCodec<? extends LootPoolEntryContainer> codec() {
        return LootItem.MAP_CODEC;
    }

    @Override
    protected boolean expandRaw(LootContext context, Consumer<LootPoolEntry> consumer) {
        return false;
    }

    public static class Broken extends TestEntry {
        public Broken(Item item) {
            super(item);
        }
    }
}
