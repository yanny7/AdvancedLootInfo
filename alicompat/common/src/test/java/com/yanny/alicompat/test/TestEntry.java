package com.yanny.alicompat.test;

import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntries;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntry;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryType;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.function.Consumer;

public class TestEntry extends LootPoolEntryContainer {
    private final Item item;

    public TestEntry(Item item) {
        super(new LootItemCondition[0]);
        this.item = item;
    }

    @NotNull
    @Override
    public LootPoolEntryType getType() {
        return LootPoolEntries.ITEM;
    }

    @Override
    public boolean expand(LootContext context, Consumer<LootPoolEntry> consumer) {
        return false;
    }

    public static class Broken extends TestEntry {
        public Broken(Item item) {
            super(item);
        }
    }
}
