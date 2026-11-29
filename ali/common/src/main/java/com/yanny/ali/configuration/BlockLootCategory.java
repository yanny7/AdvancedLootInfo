package com.yanny.ali.configuration;

import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Either;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;

import java.util.List;

public class BlockLootCategory extends LootCategory<Block> {
    private final RegistryEntryList<Block> blocks;

    public BlockLootCategory(ResourceLocation key, Item icon, boolean hide, List<Ingredient> catalysts, List<Either<TagKey<Block>, ResourceLocation>> blocks) {
        super(key, icon, Type.BLOCK, hide, catalysts);
        this.blocks = new RegistryEntryList<>(BuiltInRegistries.BLOCK, blocks, "blocks", key);
    }

    public BlockLootCategory(JsonObject object) {
        super(Type.BLOCK, object);
        blocks = RegistryEntryList.fromJson(BuiltInRegistries.BLOCK, GsonHelper.getAsJsonArray(object, "blocks"), "blocks", getKey());
    }

    @Override
    protected void toJson(JsonObject object) {
        object.add("blocks", blocks.toJson());
    }

    @Override
    public boolean validate(Block value) {
        return blocks.test(value);
    }
}
