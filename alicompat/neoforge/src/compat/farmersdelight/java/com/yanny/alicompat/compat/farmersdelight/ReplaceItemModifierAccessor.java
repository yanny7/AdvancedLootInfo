package com.yanny.alicompat.compat.farmersdelight;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.ali.api.*;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.glm.GlobalLootModifierUtils;
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.ali.plugin.server.TooltipUtils;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IGlobalLootModifierAccessor;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import vectorwing.farmersdelight.common.loot.modifier.ReplaceItemModifier;

import java.util.*;
import java.util.stream.Stream;

public class ReplaceItemModifierAccessor extends BaseAccessor<ReplaceItemModifier> implements IGlobalLootModifierAccessor {
    @FieldAccessor
    private Item removedItem;
    @FieldAccessor
    private Item addedItem;
    @FieldAccessor
    private int addedCount;
    @FieldAccessor
    protected LootItemCondition[] conditions;

    public ReplaceItemModifierAccessor(ReplaceItemModifier parent) {
        super(parent);
    }

    public Optional<IPageLootModifier> getLootModifier(IServerUtils utils) {
        List<LootItemCondition> conditionList = Arrays.asList(this.conditions);

        return Optional.of(GlobalLootModifierUtils.getLootModifier(utils, parent, conditionList, (page, c) -> {
            Modification.Factory factory = (src, chance) -> {
                if (!(src instanceof IItemNode node)) {
                    return src;
                }

                List<LootItemCondition> allConditions = Stream.concat(c.stream(), node.getConditions().stream()).toList();
                LootCount count = LootCount.of(NumberExpr.constant(addedCount));
                TooltipBuilder tooltip = TooltipUtils.getTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, new LootChance(chance.chance(), chance.perRoll(), null, null), count, List.of(), allConditions);

                return new ItemNode(NodeUtils.toFloat(chance.chance().value()), NumberExpr.constant(addedCount), addedItem.getDefaultInstance(), tooltip.build(), List.of(), allConditions);
            };

            return List.of(new Modification.Replace(NodeUtils.getProbability(utils, c), (itemStack) -> itemStack.getItem().equals(removedItem), factory));
        }));
    }
}
