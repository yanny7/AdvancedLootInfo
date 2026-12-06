package com.yanny.ali.forge.gametest;

import com.mojang.datafixers.util.Either;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.ali.Utils;
import com.yanny.ali.api.AliEntrypoint;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Modification;
import com.yanny.ali.api.Prob;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.glm.GlobalLootModifierUtils;
import com.yanny.ali.plugin.glm.IGlobalLootModifierPlugin;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@AliEntrypoint
public class GameTestPlugin implements IGlobalLootModifierPlugin {
    @NotNull
    @Override
    public String getModId() {
        return Utils.MOD_ID;
    }

    @Override
    public void registerGlobalLootModifier(IRegistry registry) {
        registry.registerGlobalLootModifier(GameTestLootModifiers.AddItem.class, (utils, modifier) -> Optional.of(GlobalLootModifierUtils.getLootModifier(
                utils, modifier, Arrays.asList(modifier.getConditions()),
                (page, conditions) -> List.of(new Modification.Add(NodeUtils.getProbability(utils, conditions), addedTable(utils, conditions, new ItemStack(modifier.item), modifier.count))))));
        registry.registerGlobalLootModifier(GameTestLootModifiers.RemoveItem.class, (utils, modifier) -> Optional.of(GlobalLootModifierUtils.getLootModifier(
                utils, modifier, Arrays.asList(modifier.getConditions()),
                (page, conditions) -> List.of(new Modification.Remove(NodeUtils.getProbability(utils, conditions), (stack) -> stack.is(modifier.item))))));
    }

    @NotNull
    private static LootModel.Table addedTable(IServerUtils utils, List<LootItemCondition> conditions, ItemStack item, int count) {
        LootCount itemCount = LootCount.of(NumberExpr.constant(count));
        LootModel.Leaf leaf = new LootModel.Leaf(Prob.ALWAYS, NumberExpr.constant(1), 1, Either.left(item), itemCount, (chance) -> {
            TooltipBuilder tooltip = TooltipUtils.getTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, chance, itemCount,
                    NodeUtils.getCountLimit(item), Collections.emptyList(), conditions);

            return new ItemNode(NodeUtils.toFloat(chance.chance().value()), NumberExpr.constant(count), item, tooltip.build(), Collections.emptyList(), conditions);
        });
        LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, List.of(leaf), (children) -> children.get(0));

        return new LootModel.Table(List.of(pool), (pools) -> pools.get(0));
    }
}
