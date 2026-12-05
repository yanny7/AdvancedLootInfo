package com.yanny.alicompat.compat.spellengine;

import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.GroupNode;
import com.yanny.ali.plugin.server.TooltipUtils;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IEntryExpander;
import com.yanny.alicompat.accessor.IEntryTooltip;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.spell_engine.rpg_series.loot.AffiliationGroupEntry;
import net.spell_engine.rpg_series.loot.LootConfig;

import java.util.List;

public class AffiliationGroupEntryAccessor extends BaseAccessor<AffiliationGroupEntry> implements IEntryExpander, IEntryTooltip {
    @FieldAccessor
    private float extraWeight;

    @FieldAccessor
    private LootConfig.Behavior.WeightOperation operation;

    @FieldAccessor
    private boolean includeTeam;

    public AffiliationGroupEntryAccessor(AffiliationGroupEntry parent) {
        super(parent);
    }

    @Override
    public LootModel expand(IServerUtils utils, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = NodeUtils.getAllFunctions(utils, parent, functions);
        List<LootItemCondition> allConditions = NodeUtils.getAllConditions(utils, parent, conditions);
        List<LootModel> children = parent.children().stream().map((c) -> utils.expandEntry(utils, c, allFunctions, allConditions)).toList();
        TooltipNode tooltip = TooltipBuilder.array((b) -> {
            b.add(TooltipUtils.getGroupTooltip());
            addAffiliation(b, utils);
        }).build();

        return new LootModel.Composite(LootModel.Mode.ALL, NodeUtils.getProbability(utils, parent.condition), children, (nodes) -> new GroupNode(nodes, tooltip));
    }

    @Override
    public TooltipBuilder getTooltip(IServerUtils utils) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, parent.children()).build(Lang.Branch.ENTRIES));
            addAffiliation(b, utils);
            b.add(utils.getValueTooltip(utils, parent.condition).build(Lang.Branch.PREDICATES));
            b.add(utils.getValueTooltip(utils, parent.modifier).build(Lang.Branch.MODIFIERS));
        }, SpellEngineLang.Entry.AFFILIATION_GROUP);
    }

    private void addAffiliation(TooltipBuilder builder, IServerUtils utils) {
        builder.add(utils.getValueTooltip(utils, extraWeight).build(SpellEngineLang.Value.EXTRA_WEIGHT));
        builder.add(utils.getValueTooltip(utils, operation).build(Lang.Value.OPERATION));
        builder.add(utils.getValueTooltip(utils, includeTeam).build(SpellEngineLang.Value.INCLUDE_TEAM));
    }
}
