package com.yanny.ali.configuration;

import com.mojang.datafixers.util.Either;
import com.yanny.aci.CommonLogUtils;
import com.yanny.ali.Utils;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class RegistryEntryList<T> {
    private static final Logger LOGGER = CommonLogUtils.getLogger(Utils.MOD_ID);

    private final Registry<T> registry;
    private final List<Either<TagKey<T>, ResourceLocation>> entries;
    private final boolean matchesAll;
    private final String field;
    private final ResourceLocation category;
    private boolean checked;

    public RegistryEntryList(Registry<T> registry, List<Either<TagKey<T>, ResourceLocation>> entries, String field, ResourceLocation category) {
        this(registry, entries, entries.isEmpty(), field, category);
    }

    private RegistryEntryList(Registry<T> registry, List<Either<TagKey<T>, ResourceLocation>> entries, boolean matchesAll, String field, ResourceLocation category) {
        this.registry = registry;
        this.entries = entries;
        this.matchesAll = matchesAll;
        this.field = field;
        this.category = category;
    }

    @NotNull
    public static <T> RegistryEntryList<T> fromStrings(Registry<T> registry, List<String> strings, String field, ResourceLocation category) {
        List<Either<TagKey<T>, ResourceLocation>> entries = new ArrayList<>();

        for (String s : strings) {
            boolean tag = s.startsWith("#");
            ResourceLocation location = ResourceLocation.tryParse(tag ? s.substring(1) : s);

            if (location == null) {
                LOGGER.warn("Ignoring invalid entry '{}' in '{}' of category {}", s, field, category);
            } else if (tag) {
                entries.add(Either.left(TagKey.create(registry.key(), location)));
            } else {
                entries.add(Either.right(location));
            }
        }

        return new RegistryEntryList<>(registry, List.copyOf(entries), strings.isEmpty(), field, category);
    }

    @NotNull
    public List<String> toStrings() {
        return entries.stream().map((entry) -> entry.map((tag) -> "#" + tag.location(), ResourceLocation::toString)).toList();
    }

    public boolean test(T value) {
        if (matchesAll) {
            return true;
        }

        if (!checked) {
            checked = true;
            entries.stream().flatMap((e) -> e.right().stream()).filter((id) -> !registry.containsKey(id))
                    .forEach((id) -> LOGGER.warn("Unknown id '{}' in '{}' of category {} matches nothing", id, field, category));
        }

        ResourceLocation id = registry.getKey(value);
        Optional<Holder<T>> holder = registry.getResourceKey(value).flatMap(registry::getHolder);

        return entries.stream().anyMatch((entry) -> entry.map((tag) -> holder.map((h) -> h.is(tag)).orElse(false), (location) -> location.equals(id)));
    }
}
