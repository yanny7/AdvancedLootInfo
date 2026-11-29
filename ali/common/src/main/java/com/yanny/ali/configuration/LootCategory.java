package com.yanny.ali.configuration;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import com.yanny.aci.CommonLogUtils;
import com.yanny.aci.configuration.ConfigCodecs;
import com.yanny.ali.Utils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public abstract class LootCategory<T> {
    private static final Logger LOGGER = CommonLogUtils.getLogger(Utils.MOD_ID);
    protected static final Codec<Pattern> PATTERN_CODEC = Codec.STRING.comapFlatMap(LootCategory::compile, Pattern::pattern);

    private final ResourceLocation key;
    private final ResourceLocation iconId;
    private final Type type;
    private final boolean hide;
    @Nullable
    private List<JsonElement> catalystJson;
    @Nullable
    private Item icon;
    @Nullable
    private List<Ingredient> catalysts;

    public LootCategory(ResourceLocation key, Item icon, Type type, boolean hide, List<Ingredient> catalysts) {
        this.key = key;
        this.iconId = BuiltInRegistries.ITEM.getKey(icon);
        this.type = type;
        this.hide = hide;
        this.icon = icon;
        this.catalysts = catalysts;
    }

    protected LootCategory(ResourceLocation key, ResourceLocation iconId, Type type, boolean hide, List<JsonElement> catalystJson) {
        this.key = key;
        this.iconId = iconId;
        this.type = type;
        this.hide = hide;
        this.catalystJson = List.copyOf(catalystJson);
    }

    public abstract boolean validate(T t);

    @NotNull
    protected static Codec<List<JsonElement>> catalysts() {
        return lenientList(ExtraCodecs.JSON, "catalysts");
    }

    private static DataResult<Pattern> compile(String regex) {
        try {
            return DataResult.success(Pattern.compile(regex));
        } catch (PatternSyntaxException e) {
            return DataResult.error(e::getMessage);
        }
    }

    @NotNull
    protected static <E> Codec<List<E>> lenientList(Codec<E> element, String name) {
        return ConfigCodecs.lenientList(Utils.MOD_ID, element, name);
    }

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

    public ResourceLocation getIconId() {
        return iconId;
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

    public List<JsonElement> getCatalystJson() {
        if (catalystJson == null) {
            catalystJson = Objects.requireNonNull(catalysts).stream().map((c) -> Ingredient.CODEC.encodeStart(JsonOps.INSTANCE, c).getOrThrow()).toList();
        }

        return catalystJson;
    }

    public List<Ingredient> getCatalysts() {
        if (catalysts == null) {
            List<Ingredient> list = new ArrayList<>();
            DynamicOps<JsonElement> ops = ConfigUtils.ops();

            for (JsonElement json : Objects.requireNonNull(catalystJson)) {
                DataResult<Ingredient> result = Ingredient.CODEC.parse(ops, json);

                result.result().ifPresentOrElse(list::add, () -> LOGGER.warn("Ignoring invalid catalyst {} of category {}: {}", json, key,
                        result.error().map(DataResult.Error::message).orElse("")));
            }

            catalysts = List.copyOf(list);
        }

        return catalysts;
    }

    public enum Type {
        BLOCK,
        ENTITY,
        GAMEPLAY,
        TRADE
    }
}
