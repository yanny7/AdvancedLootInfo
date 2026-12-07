package com.yanny.alicompat.compat.spellengine;

import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.LootTableNode;
import com.yanny.ali.plugin.common.nodes.ReferenceNode;
import com.yanny.ali.plugin.server.TooltipUtils;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IEntryExpander;
import com.yanny.alicompat.accessor.IEntryTooltip;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.spell_engine.rpg_series.loot.InlinePoolEntry;

import java.util.Arrays;
import java.util.List;

public class InlinePoolEntryAccessor extends BaseAccessor<InlinePoolEntry> implements IEntryExpander, IEntryTooltip {
    @FieldAccessor
    private LootPool pool;

    public InlinePoolEntryAccessor(InlinePoolEntry parent) {
        super(parent);
    }

    @Override
    public LootModel expand(IServerUtils utils, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemCondition> allConditions = NodeUtils.getAllConditions(parent, conditions);
        List<LootItemFunction> allFunctions = NodeUtils.getAllFunctions(parent, functions);
        LootModel.Pool poolModel = NodeUtils.getPoolModel(utils, pool, allFunctions, allConditions);
        LootModel.Table table = new LootModel.Table(List.of(poolModel), (pools) -> new LootTableNode(pools, TooltipUtils.getLootTableTooltip().build()));

        return new LootModel.SubTable(NodeUtils.getProbability(utils, Arrays.asList(parent.conditions)), NodeUtils.getWeight(parent), table, null, (chance, tableNode) -> {
            TooltipNode tooltip = TooltipBuilder.array((b) -> {
                b.add(TooltipBuilder.keyOnly(Lang.Group.ALL));
                b.add(TooltipUtils.getQualityTooltip(parent.quality));
                b.add(TooltipUtils.getChanceTooltip(chance.chance()));
                b.add(TooltipUtils.getPerRollTooltip(chance));
            }).build();

            return new ReferenceNode(List.of(tableNode), NodeUtils.toFloat(chance.chance().value()), tooltip);
        });
    }

    @Override
    public TooltipBuilder getTooltip(IServerUtils utils) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, pool.entries).build(Lang.Branch.ENTRIES));
            b.add(TooltipUtils.getWeightTooltip(parent.weight));
            b.add(TooltipUtils.getQualityTooltip(parent.quality));
            b.add(utils.getValueTooltip(utils, parent.conditions).build(Lang.Branch.PREDICATES));
            b.add(utils.getValueTooltip(utils, parent.functions).build(Lang.Branch.MODIFIERS));
        }, SpellEngineLang.Entry.INLINE_POOL);
    }
}
