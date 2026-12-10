package com.yanny.alicompat.compat.aether;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IItemNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.Modification;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

public class AetherNodeUtils {
    @NotNull
    public static List<LootItemCondition> withChance(List<LootItemCondition> conditions, float chance) {
        List<LootItemCondition> result = new ArrayList<>(conditions);

        result.add(LootItemRandomChanceCondition.randomChance(chance).build());
        return result;
    }

    @NotNull
    public static Modification counted(IServerUtils utils, List<LootItemCondition> conditions, Predicate<ItemStack> target, UnaryOperator<NumberExpr> count) {
        return new Modification.Replace(NodeUtils.getProbability(utils, conditions), target, (original, chance) -> countedNode(utils, conditions, original, chance, count));
    }

    @NotNull
    private static IDataNode countedNode(IServerUtils utils, List<LootItemCondition> conditions, IDataNode original, LootChance chance, UnaryOperator<NumberExpr> count) {
        if (!(original instanceof IItemNode node)) {
            return original;
        }

        NumberExpr counted = count.apply(node.getCount());
        List<LootItemCondition> allConditions = Stream.concat(conditions.stream(), node.getConditions().stream()).toList();
        TooltipBuilder tooltip = TooltipUtils.getTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, new LootChance(chance.chance(), chance.perRoll(), null, null), LootCount.of(counted), node.getFunctions(), allConditions);

        return new ItemNode(NodeUtils.toFloat(chance.chance().value()), counted, node.getItem(), tooltip.build(), node.getFunctions(), allConditions);
    }
}
