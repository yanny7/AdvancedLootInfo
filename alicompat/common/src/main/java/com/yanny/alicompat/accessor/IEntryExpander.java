package com.yanny.alicompat.accessor;

import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootModel;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.List;

public interface IEntryExpander {
    LootModel expand(IServerUtils utils, List<LootItemFunction> functions, List<LootItemCondition> conditions);
}
