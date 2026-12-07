package com.yanny.alicompat.compat.mantle;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.ali.api.IItemNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.Modification;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.glm.GlobalLootModifierUtils;
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.ali.plugin.server.TooltipUtils;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IGlobalLootModifierAccessor;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import slimeknights.mantle.loot.ReplaceItemLootModifier;
import slimeknights.mantle.recipe.helper.ItemOutput;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public class ReplaceItemLootModifierAccessor extends BaseAccessor<ReplaceItemLootModifier> implements IGlobalLootModifierAccessor {
    @FieldAccessor
    private Ingredient original;

    @FieldAccessor
    private ItemOutput replacement;

    @FieldAccessor
    private LootItemFunction[] functions;

    @FieldAccessor
    protected LootItemCondition[] conditions;

    public ReplaceItemLootModifierAccessor(ReplaceItemLootModifier parent) {
        super(parent);
    }

    public Optional<IPageLootModifier> getLootModifier(IServerUtils utils) {
        List<LootItemCondition> conditionList = Arrays.asList(conditions);
        List<LootItemFunction> functionList = Arrays.asList(functions);

        return Optional.of(GlobalLootModifierUtils.getLootModifier(utils, parent, conditionList, (page, c) -> {
            Modification.Factory factory = (src, chance) -> {
                if (!(src instanceof IItemNode node)) {
                    return src;
                }

                List<LootItemCondition> allConditions = Stream.concat(c.stream(), node.getConditions().stream()).toList();
                LootCount functionCount = NodeUtils.getCount(utils, functionList);
                LootCount count = new LootCount(NumberExpr.mul(functionCount.value(), NumberExpr.constant(replacement.getCount()), node.getCount()), functionCount.conditions());
                TooltipBuilder tooltip = TooltipUtils.getTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, new LootChance(chance.chance(), chance.perRoll(), null, null), count, functionList, allConditions);

                return new ItemNode(NodeUtils.toFloat(chance.chance().value()), count.value(), replacement.copy(), tooltip.build(), functionList, allConditions);
            };

            return List.of(new Modification.Replace(NodeUtils.getProbability(utils, c), original, factory));
        }));
    }
}
