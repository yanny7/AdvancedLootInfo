package com.yanny.alicompat.compat.apotheosis;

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
import dev.shadowsoffire.apotheosis.adventure.loot.AffixLootEntry;
import dev.shadowsoffire.apotheosis.adventure.loot.AffixLootPoolEntry;
import dev.shadowsoffire.apotheosis.adventure.loot.RarityClamp;
import dev.shadowsoffire.placebo.reload.DynamicHolder;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.List;

public class AffixLootPoolEntryAccessor extends BaseAccessor<AffixLootPoolEntry> implements IEntryExpander, IEntryTooltip {
    @FieldAccessor
    private RarityClamp.Simple rarityLimit;

    @FieldAccessor
    private List<DynamicHolder<AffixLootEntry>> entries;

    public AffixLootPoolEntryAccessor(AffixLootPoolEntry parent) {
        super(parent);
    }

    @Override
    public LootModel expand(IServerUtils utils, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return NodeUtils.getItemModel(utils, parent, 1, (f) -> Either.left(TooltipUtils.getItemStack(utils, ApotheosisUtils.firstEntryStack(entries), f)), functions, conditions);
    }

    @Override
    public TooltipBuilder getTooltip(IServerUtils utils) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, rarityLimit).build(ApotheosisLang.Branch.RARITY));
            b.add(utils.getValueTooltip(utils, entries).build(Lang.Branch.ENTRIES));
            b.add(TooltipUtils.getWeightTooltip(parent.weight));
            b.add(TooltipUtils.getQualityTooltip(parent.quality));
            b.add(utils.getValueTooltip(utils, parent.conditions).build(Lang.Branch.PREDICATES));
            b.add(utils.getValueTooltip(utils, parent.functions).build(Lang.Branch.MODIFIERS));
        }, ApotheosisLang.Entry.RANDOM_AFFIX_ITEM);
    }
}
