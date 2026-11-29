package com.yanny.ali.configuration;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yanny.aci.CommonLogUtils;
import com.yanny.ali.Utils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public abstract class LootCategory<T> {
    private static final Logger LOGGER = CommonLogUtils.getLogger(Utils.MOD_ID);

    private final ResourceLocation key;
    private final ResourceLocation iconId;
    private final Type type;
    private final boolean hide;
    private final List<JsonElement> catalystJson;
    @Nullable
    private Item icon;
    @Nullable
    private List<Ingredient> catalysts;

    public LootCategory(ResourceLocation key, Item icon, Type type, boolean hide, List<Ingredient> catalysts) {
        this.key = key;
        this.iconId = BuiltInRegistries.ITEM.getKey(icon);
        this.type = type;
        this.hide = hide;
        this.catalystJson = catalysts.stream().map(Ingredient::toJson).toList();
        this.icon = icon;
        this.catalysts = catalysts;
    }

    public LootCategory(LootCategory.Type type, JsonObject jsonObject) {
        this.type = type;
        key = ResourceLocation.tryParse(GsonHelper.getAsString(jsonObject, "key"));
        iconId = new ResourceLocation(GsonHelper.getAsString(jsonObject, "icon"));
        hide = GsonHelper.getAsBoolean(jsonObject, "hide");
        catalystJson = new ArrayList<>();

        if (jsonObject.has("catalysts")) {
            jsonObject.getAsJsonArray("catalysts").forEach(catalystJson::add);
        }
    }

    protected abstract void toJson(JsonObject object);

    public abstract boolean validate(T t);

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()){
            return false;
        }

        LootCategory<?> that = (LootCategory<?>) o;
        return Objects.equals(key, that.key) && type == that.type;
    }

    @Override
    public int hashCode() {
        return Objects.hash(key, type);
    }

    public ResourceLocation getKey() {
        return key;
    }

    public Item getIcon() {
        if (icon == null) {
            if (!BuiltInRegistries.ITEM.containsKey(iconId)) {
                LOGGER.warn("Unknown icon '{}' of category {}", iconId, key);
            }

            icon = BuiltInRegistries.ITEM.get(iconId);
        }

        return icon;
    }

    public Type getType() {
        return type;
    }

    public boolean isHidden() {
        return hide;
    }

    public List<Ingredient> getCatalysts() {
        if (catalysts == null) {
            List<Ingredient> list = new ArrayList<>();

            for (JsonElement json : catalystJson) {
                try {
                    list.add(Ingredient.fromJson(json));
                } catch (Exception e) {
                    LOGGER.warn("Ignoring invalid catalyst {} of category {}: {}", json, key, e.getMessage());
                }
            }

            catalysts = List.copyOf(list);
        }

        return catalysts;
    }

    @NotNull
    public final JsonElement toJson() {
        JsonObject object = new JsonObject();

        object.addProperty("key", key.toString());
        object.addProperty("type", type.name());
        object.addProperty("icon", iconId.toString());
        object.addProperty("hide", hide);

        if (!catalystJson.isEmpty()) {
            JsonArray array = new JsonArray();

            catalystJson.forEach(array::add);

            object.add("catalysts", array);
        }

        toJson(object);
        return object;
    }

    public enum Type {
        BLOCK,
        ENTITY,
        GAMEPLAY,
        TRADE
    }
}
