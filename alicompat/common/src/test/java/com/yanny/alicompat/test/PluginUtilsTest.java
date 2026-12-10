package com.yanny.alicompat.test;

import com.yanny.ali.api.IServerRegistry;
import com.yanny.ali.api.Prob;
import com.yanny.ali.manager.PluginManager;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.common.nodes.MissingNode;
import com.yanny.alicompat.accessor.PluginUtils;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

import static com.yanny.ali.test.TooltipTestSuite.UTILS;
import static org.junit.jupiter.api.Assertions.*;

public class PluginUtilsTest {
    private static final IServerRegistry REGISTRY = PluginManager.getInstance().serverRegistry;

    @Test
    public void entryExpanderReadsTheAccessorFields() {
        PluginUtils.registerEntryExpander(REGISTRY, TestEntry.class, TestEntryAccessor.class);

        ItemNode node = assertInstanceOf(ItemNode.class, NodeUtils.getEntryNode(UTILS, new TestEntry(Items.DIAMOND)));

        assertEquals(Items.DIAMOND, node.getItem().left().orElseThrow().getItem());
        assertEquals(0.5f, node.getChance(), 1e-6);
    }

    @Test
    public void entryExpanderWithMissingFieldIsSkipped() {
        PluginUtils.registerEntryExpander(REGISTRY, TestEntry.Broken.class, TestEntryAccessor.Broken.class);

        assertInstanceOf(MissingNode.class, NodeUtils.getEntryNode(UTILS, new TestEntry.Broken(Items.DIAMOND)));
    }

    @Test
    public void conditionProbabilityReadsTheAccessorFields() {
        PluginUtils.registerConditionProbability(REGISTRY, TestCondition.class, TestCondition.Accessor.class);

        assertEquals(Prob.constant(0.25), UTILS.getConditionProbability(UTILS, new TestCondition(0.25f)));
    }

    @Test
    public void conditionProbabilityResolvesTheNamedClass() {
        PluginUtils.registerConditionProbability(REGISTRY, TestCondition.NamedAccessor.class);

        assertEquals(Prob.constant(0.75), UTILS.getConditionProbability(UTILS, new TestCondition.Named(0.75f)));
    }

    @Test
    public void conditionProbabilityFromConstructor() {
        PluginUtils.registerConditionProbability(REGISTRY, TestCondition.Constructed.class, TestCondition.ConstructedAccessor::new);

        assertEquals(Prob.constant(0.5), UTILS.getConditionProbability(UTILS, new TestCondition.Constructed(0.5f)));
    }
}
