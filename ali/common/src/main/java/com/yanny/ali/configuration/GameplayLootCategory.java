package com.yanny.ali.configuration;

import com.google.gson.JsonElement;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

public class GameplayLootCategory extends LootCategory<Identifier> {
    public static final MapCodec<GameplayLootCategory> CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    Identifier.CODEC.fieldOf("key").forGetter(LootCategory::getKey),
                    Identifier.CODEC.fieldOf("icon").forGetter(LootCategory::getIconId),
                    Codec.BOOL.optionalFieldOf("hide", false).forGetter(LootCategory::isHidden),
                    catalysts().optionalFieldOf("catalysts", Collections.emptyList()).forGetter(LootCategory::getCatalystJson),
                    lenientList(PATTERN_CODEC, "pattern").fieldOf("pattern").forGetter(src -> src.patterns)
            ).apply(instance, (key, icon, hide, catalysts, patterns) -> new GameplayLootCategory(key, icon, hide, catalysts, patterns))
    );

    private final List<Pattern> patterns;

    public GameplayLootCategory(Identifier key, Item icon, boolean hide, List<Ingredient> catalysts, List<Pattern> patterns) {
        super(key, icon, Type.GAMEPLAY, hide, catalysts);
        this.patterns = patterns;
    }

    private GameplayLootCategory(Identifier key, Identifier icon, boolean hide, List<JsonElement> catalysts, List<Pattern> patterns) {
        super(key, icon, Type.GAMEPLAY, hide, catalysts);
        this.patterns = patterns;
    }

    @Override
    public boolean validate(Identifier path) {
        return patterns.stream().anyMatch((p) -> p.matcher(path.toString()).find());
    }
}
