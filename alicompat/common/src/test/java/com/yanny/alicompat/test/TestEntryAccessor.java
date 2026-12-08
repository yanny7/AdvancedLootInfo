package com.yanny.alicompat.test;

import com.mojang.datafixers.util.Either;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IEntryExpander;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

import java.util.List;

public class TestEntryAccessor extends BaseAccessor<TestEntry> implements IEntryExpander {
    @FieldAccessor
    private Item item;

    public TestEntryAccessor(TestEntry parent) {
        super(parent);
    }

    @Override
    public LootModel expand(IServerUtils utils, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        ItemStack stack = new ItemStack(item);

        return new LootModel.Leaf(Prob.constant(0.5), NumberExpr.constant(1), 1, Either.left(stack), null,
                (chance) -> new ItemNode(NodeUtils.toFloat(chance.chance().value()), NumberExpr.constant(1), stack, TooltipNode.empty(), functions, conditions));
    }

    public static class Broken extends BaseAccessor<TestEntry> implements IEntryExpander {
        @FieldAccessor
        private Item removedField;

        public Broken(TestEntry parent) {
            super(parent);
        }

        @Override
        public LootModel expand(IServerUtils utils, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
            throw new IllegalStateException("a skipped accessor is never asked");
        }
    }
}
