package com.yanny.ali.test;

import com.yanny.aci.api.NumberExpr;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import com.yanny.ali.plugin.common.chance.ChanceEvaluator;
import com.yanny.ali.plugin.common.NodeUtils;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public class ChanceTestUtils {
    @NotNull
    public static LootCount chance(IServerUtils utils, List<LootItemCondition> conditions, double rawChance) {
        Prob guard = Prob.and(List.of(NodeUtils.getProbability(utils, conditions), Prob.constant(rawChance)));
        LootModel.Leaf leaf = new LootModel.Leaf(guard, NumberExpr.constant(1), 1, null, null, (c) -> null);
        LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, List.of(leaf), (c) -> null);

        return ChanceEvaluator.evaluate(new LootModel.Table(List.of(pool), (c) -> null)).chance(leaf).chance();
    }
}
