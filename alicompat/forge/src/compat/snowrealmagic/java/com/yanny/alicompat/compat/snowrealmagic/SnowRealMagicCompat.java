package com.yanny.alicompat.compat.snowrealmagic;

import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.ali.api.IServerRegistry;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.DynamicNode;
import com.yanny.ali.plugin.server.TooltipUtils;
import com.yanny.alicompat.IModCompat;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import snownee.snow.loot.NormalizeLoot;

import java.util.Arrays;
import java.util.List;

public class SnowRealMagicCompat implements IModCompat {
    @NotNull
    @Override
    public String targetModId() {
        return SnowRealMagicLang.MOD_ID;
    }

    @Override
    public void registerServer(IServerRegistry registry) {
        registry.registerEntryExpander(NormalizeLoot.class, SnowRealMagicCompat::getNormalizeModel);
        registry.registerEntryTooltip(NormalizeLoot.class, SnowRealMagicCompat::getNormalizeTooltip);
    }

    @NotNull
    private static LootModel getNormalizeModel(IServerUtils utils, NormalizeLoot entry, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        List<LootItemFunction> allFunctions = NodeUtils.getAllFunctions(entry, functions);
        List<LootItemCondition> allConditions = NodeUtils.getAllConditions(entry, conditions);

        return new LootModel.Leaf(NodeUtils.getProbability(utils, Arrays.asList(entry.conditions)), NodeUtils.getWeight(entry), 1, null, null,
                (chance) -> new DynamicNode(NodeUtils.toFloat(chance.chance().value()), TooltipUtils.getDynamicTooltip(utils, entry.quality, chance, allFunctions, allConditions).build()));
    }

    @NotNull
    private static TooltipBuilder getNormalizeTooltip(IServerUtils utils, NormalizeLoot entry) {
        return TooltipBuilder.array((b) -> {
            b.add(TooltipUtils.getWeightTooltip(entry.weight));
            b.add(TooltipUtils.getQualityTooltip(entry.quality));
            b.add(utils.getValueTooltip(utils, entry.conditions).build(Lang.Branch.PREDICATES));
            b.add(utils.getValueTooltip(utils, entry.functions).build(Lang.Branch.MODIFIERS));
            b.showEmpty();
        }, SnowRealMagicLang.Entry.NORMALIZE);
    }
}
