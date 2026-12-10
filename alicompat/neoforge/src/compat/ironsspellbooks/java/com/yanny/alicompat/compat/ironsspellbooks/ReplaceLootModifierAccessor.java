package com.yanny.alicompat.compat.ironsspellbooks;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Modification;
import com.yanny.ali.api.Prob;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ReferenceNode;
import com.yanny.ali.plugin.glm.GlobalLootModifierUtils;
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.ali.plugin.server.GenericTooltipUtils;
import com.yanny.ali.plugin.server.TooltipUtils;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IGlobalLootModifierAccessor;
import io.redspace.ironsspellbooks.loot.ReplaceLootModifier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public class ReplaceLootModifierAccessor extends BaseAccessor<ReplaceLootModifier> implements IGlobalLootModifierAccessor {
    @FieldAccessor
    private String resourceLocationKey;
    @FieldAccessor
    private double chanceToReplace;
    @FieldAccessor
    protected LootItemCondition[] conditions;

    public ReplaceLootModifierAccessor(ReplaceLootModifier parent) {
        super(parent);
    }

    @Override
    public Optional<IPageLootModifier> getLootModifier(IServerUtils utils) {
        List<LootItemCondition> conditionList = Arrays.asList(this.conditions);
        ResourceLocation lootTable = ResourceLocation.parse(resourceLocationKey);
        float chance = (float) chanceToReplace;

        return Optional.of(GlobalLootModifierUtils.getLootModifier(utils, parent, conditionList, (page, c) -> {
            LootModel reference = NodeUtils.getReferenceModel(utils, lootTable, Prob.ALWAYS, NumberExpr.constant(1), List.of(), c, (tableChance, node) -> {
                TooltipNode tooltip = TooltipBuilder.array((b) -> {
                    b.add(TooltipBuilder.keyOnly(Lang.Group.ALL));
                    b.add(TooltipUtils.getChanceTooltip(tableChance.chance()));
                    b.add(TooltipUtils.getPerRollTooltip(tableChance));
                    b.add(GenericTooltipUtils.getConditionsSectionTooltip(utils, c));
                }).build();

                return new ReferenceNode(List.of(node), NodeUtils.toFloat(tableChance.chance().value()), tooltip);
            });
            LootModel.Table table = new LootModel.Table(List.of(new LootModel.Pool(Prob.ALWAYS, List.of(reference), List::getFirst)), List::getFirst);

            return List.of(new Modification.Add(Prob.and(List.of(NodeUtils.getProbability(utils, c), Prob.constant(chance))), table));
        }));
    }
}
