package com.yanny.alicompat.accessor;

import com.mojang.datafixers.util.Either;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IItemNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Modification;
import com.yanny.ali.api.Prob;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.common.nodes.ReferenceNode;
import com.yanny.ali.plugin.server.GenericTooltipUtils;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

public class GlmNodeUtils {
    @NotNull
    public static Modification addItem(IServerUtils utils, List<LootItemCondition> conditions, ItemStack item, float chance, NumberExpr count) {
        LootCount itemCount = LootCount.of(count);
        LootModel.Leaf leaf = new LootModel.Leaf(Prob.constant(chance), NumberExpr.constant(1), 1, Either.left(item), itemCount, (itemChance) -> {
            TooltipBuilder tooltip = TooltipUtils.getTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, itemChance, itemCount, NodeUtils.getCountLimit(item), List.of(), conditions);

            return new ItemNode(NodeUtils.toFloat(itemChance.chance().value()), count, item, tooltip.build(), List.of(), conditions);
        });

        return new Modification.Add(NodeUtils.getProbability(utils, conditions), table(leaf));
    }

    @NotNull
    public static Modification addTable(IServerUtils utils, List<LootItemCondition> conditions, ResourceLocation lootTable) {
        LootModel reference = NodeUtils.getReferenceModel(utils, lootTable, Prob.ALWAYS, NumberExpr.constant(1), List.of(), conditions, (chance, node) -> {
            TooltipBuilder tooltip = TooltipBuilder.array((b) -> {
                b.add(TooltipBuilder.keyOnly(Lang.Group.ALL));
                b.add(TooltipUtils.getChanceTooltip(chance.chance()));
                b.add(TooltipUtils.getPerRollTooltip(chance));
                b.add(GenericTooltipUtils.getConditionsSectionTooltip(utils, conditions));
            });

            return new ReferenceNode(List.of(node), NodeUtils.toFloat(chance.chance().value()), tooltip.build());
        });

        return new Modification.Add(NodeUtils.getProbability(utils, conditions), table(reference));
    }

    @NotNull
    public static Modification remove(IServerUtils utils, List<LootItemCondition> conditions, Predicate<ItemStack> target) {
        return new Modification.Remove(NodeUtils.getProbability(utils, conditions), target);
    }

    @NotNull
    public static Modification replaceItem(IServerUtils utils, List<LootItemCondition> conditions, Predicate<ItemStack> target, ItemStack item, NumberExpr count) {
        return new Modification.Replace(NodeUtils.getProbability(utils, conditions), target, (original, chance) -> replacedNode(utils, conditions, original, chance, item, count));
    }

    @NotNull
    public static IDataNode replacedNode(IServerUtils utils, List<LootItemCondition> conditions, IDataNode original, LootCount chance, ItemStack item, NumberExpr count) {
        if (!(original instanceof IItemNode node)) {
            return original;
        }

        List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), node.getConditions().stream()).toList();
        TooltipBuilder tooltip = TooltipUtils.getTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, LootChance.of(chance), LootCount.of(count), NodeUtils.getCountLimit(item), node.getFunctions(), allConditions);

        return new ItemNode(NodeUtils.toFloat(chance.value()), count, item, tooltip.build(), node.getFunctions(), allConditions);
    }

    @NotNull
    private static LootModel.Table table(LootModel entry) {
        LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, List.of(entry), (children) -> children.get(0));

        return new LootModel.Table(List.of(pool), (pools) -> pools.get(0));
    }
}
