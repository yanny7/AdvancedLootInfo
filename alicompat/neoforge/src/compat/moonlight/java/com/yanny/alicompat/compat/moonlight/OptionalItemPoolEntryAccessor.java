package com.yanny.alicompat.compat.moonlight;

import com.mojang.datafixers.util.Either;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.server.TooltipUtils;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IEntryExpander;
import com.yanny.alicompat.accessor.IEntryTooltip;
import net.mehvahdjukaar.moonlight.core.loot.OptionalItemPoolEntry;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.List;

public class OptionalItemPoolEntryAccessor extends BaseAccessor<OptionalItemPoolEntry> implements IEntryExpander, IEntryTooltip {
    @FieldAccessor
    private Item item;

    @FieldAccessor
    private String tagOrItemId;

    public OptionalItemPoolEntryAccessor(OptionalItemPoolEntry parent) {
        super(parent);
    }

    @Override
    public LootModel expand(IServerUtils utils, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return NodeUtils.getItemModel(utils, parent, 1, (f) -> Either.left(TooltipUtils.getItemStack(utils, getItemStack(), f)), functions, conditions);
    }

    @Override
    public TooltipBuilder getTooltip(IServerUtils utils) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, item).build(Lang.Value.ITEM));
            b.add(utils.getValueTooltip(utils, tagOrItemId).build(Lang.Value.NAME));
            b.add(TooltipUtils.getWeightTooltip(parent.weight));
            b.add(TooltipUtils.getQualityTooltip(parent.quality));
            b.add(utils.getValueTooltip(utils, parent.conditions).build(Lang.Branch.PREDICATES));
            b.add(utils.getValueTooltip(utils, parent.functions).build(Lang.Branch.MODIFIERS));
        }, MoonlightLang.Entry.OPTIONAL_ITEM);
    }

    private ItemStack getItemStack() {
        return item == null ? ItemStack.EMPTY : item.getDefaultInstance();
    }
}
