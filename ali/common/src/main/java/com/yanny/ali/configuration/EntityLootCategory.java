package com.yanny.ali.configuration;

import com.google.gson.JsonObject;
import com.mojang.datafixers.util.Either;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.List;

public class EntityLootCategory extends LootCategory<EntityType<?>> {
    private final RegistryEntryList<EntityType<?>> entityTypes;

    public EntityLootCategory(ResourceLocation key, Item icon, boolean hide, List<Ingredient> catalysts, List<Either<TagKey<EntityType<?>>, ResourceLocation>> entityTypes) {
        super(key, icon, Type.ENTITY, hide, catalysts);
        this.entityTypes = new RegistryEntryList<>(BuiltInRegistries.ENTITY_TYPE, entityTypes, "entityTypes", key);
    }

    public EntityLootCategory(JsonObject object) {
        super(Type.ENTITY, object);
        entityTypes = RegistryEntryList.fromJson(BuiltInRegistries.ENTITY_TYPE, GsonHelper.getAsJsonArray(object, "entityTypes"), "entityTypes", getKey());
    }

    @Override
    protected void toJson(JsonObject object) {
        object.add("entityTypes", entityTypes.toJson());
    }

    @Override
    public boolean validate(EntityType<?> value) {
        return entityTypes.test(value);
    }
}
