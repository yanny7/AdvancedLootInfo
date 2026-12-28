package com.yanny.ali.lootjs;

import com.almostreliable.lootjs.core.LootContextParamSetsMapping;
import com.almostreliable.lootjs.core.LootContextType;
import com.almostreliable.lootjs.core.LootModificationByType;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.lootjs.mixin.MixinLootModificationByType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public class TypeLootModifier extends LootModifier<ResourceLocation> {
    private final IServerUtils utils;
    private final List<LootContextType> types;

    public TypeLootModifier(IServerUtils utils, LootModificationByType byType) {
        super(utils, byType);
        this.utils = utils;
        types = ((MixinLootModificationByType) byType).getTypes();
    }

    @Override
    public boolean predicate(ResourceLocation value) {
        LootTable table = utils.getLootTable(value);

        if (table == null || table.getParamSet() == LootContextParamSets.ALL_PARAMS) {
            return types.stream().anyMatch((type) -> matchesPath(type, value.getPath()));
        }

        return types.contains(LootContextParamSetsMapping.PSETS_TO_TYPE.getOrDefault(table.getParamSet(), LootContextType.UNKNOWN));
    }

    private static boolean matchesPath(LootContextType type, String path) {
        return switch (type) {
            case UNKNOWN, ADVANCEMENT_ENTITY, ADVANCEMENT_REWARD -> false;
            case BLOCK -> path.startsWith("blocks/");
            case ENTITY -> path.startsWith("entities/");
            case CHEST -> path.startsWith("chests/");
            case FISHING -> path.startsWith("gameplay/fishing");
            case GIFT -> path.endsWith("_gift");
            case PIGLIN_BARTER -> path.endsWith("_bartering");
        };
    }

    @NotNull
    @Override
    public IType<ResourceLocation> getType() {
        return IType.LOOT_TABLE;
    }
}
