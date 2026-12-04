package com.yanny.ali.platform;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.yanny.ali.api.IPlugin;
import com.yanny.ali.platform.services.IPlatformHelper;
import com.yanny.ali.plugin.Plugin;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

public class TestPlatformHelper implements IPlatformHelper {
    public static Path CONFIG_DIR = null;

    @Override
    public List<LootPool> getLootPools(LootTable table) {
        try {
            Field pools = LootTable.class.getDeclaredField("pools");

            pools.setAccessible(true);
            return List.of((LootPool[]) pools.get(table));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public List<IPlugin> getPlugins() {
        return List.of(new Plugin());
    }

    @Override
    public Path getConfiguration() {
        return CONFIG_DIR;
    }

    @Override
    public SpawnEggItem getSpawnEggItem(EntityType<?> entityType) {
        return null;
    }

    @Override
    public LootTable getLootTable(Gson gson, ResourceLocation location, JsonElement json) {
        return null;
    }

    @Override
    public String getModName(String modId) {
        return modId;
    }
}
