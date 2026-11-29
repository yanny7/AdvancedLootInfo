package com.yanny.ali.configuration;

import com.google.gson.JsonElement;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;

import java.util.Collections;
import java.util.List;

public class BlockLootCategory extends LootCategory<Block> {
    public static final MapCodec<BlockLootCategory> CODEC = RecordCodecBuilder.mapCodec((instance) ->
        instance.group(
                ResourceLocation.CODEC.fieldOf("key").forGetter(LootCategory::getKey),
                ResourceLocation.CODEC.fieldOf("icon").forGetter(LootCategory::getIconId),
                Codec.BOOL.optionalFieldOf("hide", false).forGetter(LootCategory::isHidden),
                catalysts().optionalFieldOf("catalysts", Collections.emptyList()).forGetter(LootCategory::getCatalystJson),
                lenientList(Codec.STRING, "blocks").fieldOf("blocks").forGetter(src -> src.blocks.toStrings())
        ).apply(instance, BlockLootCategory::new)
    );

    private final RegistryEntryList<Block> blocks;

    public BlockLootCategory(ResourceLocation key, Item icon, boolean hide, List<Ingredient> catalysts, List<Either<TagKey<Block>, ResourceLocation>> blocks) {
        super(key, icon, Type.BLOCK, hide, catalysts);
        this.blocks = new RegistryEntryList<>(BuiltInRegistries.BLOCK, blocks, "blocks", key);
    }

    private BlockLootCategory(ResourceLocation key, ResourceLocation icon, boolean hide, List<JsonElement> catalysts, List<String> blocks) {
        super(key, icon, Type.BLOCK, hide, catalysts);
        this.blocks = RegistryEntryList.fromStrings(BuiltInRegistries.BLOCK, blocks, "blocks", key);
    }

    @Override
    public boolean validate(Block value) {
        return blocks.test(value);
    }
}
