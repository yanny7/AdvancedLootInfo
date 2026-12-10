package com.yanny.alicompat.compat.placebo;

import com.mojang.datafixers.util.Either;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.server.TooltipUtils;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IEntryExpander;
import com.yanny.alicompat.accessor.IEntryTooltip;
import dev.shadowsoffire.placebo.loot.StackLootEntry;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.Arrays;
import java.util.List;

public class StackLootEntryAccessor extends BaseAccessor<StackLootEntry> implements IEntryExpander, IEntryTooltip {
    @FieldAccessor
    private ItemStack stack;

    @FieldAccessor
    private int min;

    @FieldAccessor
    private int max;

    public StackLootEntryAccessor(StackLootEntry parent) {
        super(parent);
    }

    @Override
    public LootModel expand(IServerUtils utils, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemCondition> allConditions = NodeUtils.getAllConditions(parent, conditions);
        List<LootItemFunction> allFunctions = NodeUtils.getAllFunctions(parent, functions);
        ItemStack itemStack = TooltipUtils.getItemStack(utils, stack.copy(), allFunctions);

        Either<ItemStack, TagKey<? extends ItemLike>> item = Either.left(itemStack);
        LootCount count = NodeUtils.getCount(utils, item, NumberExpr.uniformInt(min, max), allFunctions);

        return new LootModel.Leaf(NodeUtils.getProbability(utils, Arrays.asList(parent.conditions)), NodeUtils.getWeight(parent), 1, item, count, (chance) -> {
            TooltipNode tooltip = TooltipUtils.getTooltip(utils, parent.quality, chance, count, allFunctions, allConditions).build();

            return new ItemNode(NodeUtils.toFloat(chance.chance().value()), count.value(), itemStack, tooltip, allFunctions, allConditions);
        });
    }

    @Override
    public TooltipBuilder getTooltip(IServerUtils utils) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, stack).build(Lang.Branch.ITEM));
            b.add(utils.getValueTooltip(utils, NumberExpr.uniformInt(min, max)).build(Lang.Value.COUNT));
            b.add(TooltipUtils.getWeightTooltip(parent.weight));
            b.add(TooltipUtils.getQualityTooltip(parent.quality));
            b.add(utils.getValueTooltip(utils, parent.conditions).build(Lang.Branch.PREDICATES));
            b.add(utils.getValueTooltip(utils, parent.functions).build(Lang.Branch.MODIFIERS));
        }, PlaceboLang.Entry.STACK);
    }
}
