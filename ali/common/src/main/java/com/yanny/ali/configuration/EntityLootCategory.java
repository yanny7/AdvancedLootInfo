package com.yanny.ali.configuration;

import com.google.gson.JsonElement;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.Collections;
import java.util.List;

public class EntityLootCategory extends LootCategory<EntityType<?>> {
    public static final MapCodec<EntityLootCategory> CODEC = RecordCodecBuilder.mapCodec((instance) ->
        instance.group(
                ResourceLocation.CODEC.fieldOf("key").forGetter(LootCategory::getKey),
                ResourceLocation.CODEC.fieldOf("icon").forGetter(LootCategory::getIconId),
                Codec.BOOL.optionalFieldOf("hide", false).forGetter(LootCategory::isHidden),
                catalysts().optionalFieldOf("catalysts", Collections.emptyList()).forGetter(LootCategory::getCatalystJson),
                lenientList(Codec.STRING, "entityTypes").fieldOf("entityTypes").forGetter(src -> src.entityTypes.toStrings())
        ).apply(instance, EntityLootCategory::new)
    );

    private final RegistryEntryList<EntityType<?>> entityTypes;

    public EntityLootCategory(ResourceLocation key, Item icon, boolean hide, List<Ingredient> catalysts, List<Either<TagKey<EntityType<?>>, ResourceLocation>> entityTypes) {
        super(key, icon, Type.ENTITY, hide, catalysts);
        this.entityTypes = new RegistryEntryList<>(BuiltInRegistries.ENTITY_TYPE, entityTypes, "entityTypes", key);
    }

    private EntityLootCategory(ResourceLocation key, ResourceLocation icon, boolean hide, List<JsonElement> catalysts, List<String> entityTypes) {
        super(key, icon, Type.ENTITY, hide, catalysts);
        this.entityTypes = RegistryEntryList.fromStrings(BuiltInRegistries.ENTITY_TYPE, entityTypes, "entityTypes", key);
    }

    @Override
    public boolean validate(EntityType<?> value) {
        return entityTypes.test(value);
    }
}
