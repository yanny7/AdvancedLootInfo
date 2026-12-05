package com.yanny.ali.test;

import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import com.yanny.ali.manager.PluginManager;
import com.yanny.ali.plugin.common.ModelNodeBuilder;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.AlternativesNode;
import com.yanny.ali.plugin.common.nodes.GroupNode;
import com.yanny.ali.plugin.common.nodes.LootPoolNode;
import com.yanny.ali.plugin.common.nodes.MissingNode;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.entries.*;
import net.minecraft.world.level.storage.loot.predicates.ExplosionCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemKilledByPlayerCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static com.yanny.aci.test.utils.TestUtils.assertTooltip;
import static com.yanny.ali.test.TooltipTestSuite.LOOKUP;
import static com.yanny.ali.test.TooltipTestSuite.UTILS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.*;

public class EntryWeightTest {
    @Test
    public void testQualityChanceRows() {
        LootPool pool = LootPool.lootPool()
                .add(LootItem.lootTableItem(Items.STONE).setWeight(10).setQuality(-2))
                .add(LootItem.lootTableItem(Items.DIRT).setWeight(5).setQuality(2))
                .build();
        LootPoolNode node = poolNode(pool);
        assertTooltip(node.nodes().getFirst().getTooltip(), List.of(
                "Quality: -2",
                "Chance: 66.67%",
                "  -> Bad Luck: 80%",
                "  -> Luck 1: 53.33%",
                "  -> Luck 2: 40%",
                "  -> Luck 3: 26.67%",
                "  -> Luck 4: 13.33%",
                "Count: 1"
        ));
    }

    @Test
    public void testPoolChances() {
        LootPool pool = LootPool.lootPool()
                .add(EntryGroup.list(itemBuilder(2), itemBuilder(2)))
                .add(itemBuilder(4))
                .build();
        List<IDataNode> nodes = poolNode(pool).nodes();

        assertEquals(2, nodes.size());
        GroupNode group = assertInstanceOf(GroupNode.class, nodes.getFirst());
        assertEquals(2, group.nodes().size());
        assertEquals(0.25f, group.nodes().getFirst().getChance(), 1e-6);
        assertEquals(0.25f, group.nodes().get(1).getChance(), 1e-6);
        assertEquals(0.5f, nodes.get(1).getChance(), 1e-6);
    }

    @Test
    public void testAlternativesConditionedChild() {
        List<IDataNode> nodes = poolNodes(
                AlternativesEntry.alternatives(LootItem.lootTableItem(Items.DIAMOND).when(LootItemKilledByPlayerCondition.killedByPlayer()), itemBuilder(5)),
                itemBuilder(4)
        );
        List<IDataNode> alternatives = alternatives(nodes.getFirst());

        assertTooltip(alternatives.getFirst().getTooltip(), List.of(
                "Chance: 20%",
                "Count: 1",
                "----- Predicates -----",
                "Killed by player"
        ));
        assertTooltip(alternatives.get(1).getTooltip(), List.of(
                "Chance: 55.56%",
                "Count: 1"
        ));
        assertTooltip(nodes.get(1).getTooltip(), List.of(
                "Chance:",
                "  -> 80%",
                "    -> Killed by player",
                "  -> otherwise 44.44%",
                "Count: 1"
        ));
    }

    @Test
    public void testAlternativesRandomChanceChild() {
        List<IDataNode> nodes = poolNodes(
                AlternativesEntry.alternatives(LootItem.lootTableItem(Items.DIAMOND).when(LootItemRandomChanceCondition.randomChance(0.3f)), itemBuilder(5)),
                itemBuilder(4)
        );
        List<IDataNode> alternatives = alternatives(nodes.getFirst());

        assertTooltip(alternatives.getFirst().getTooltip(), List.of(
                "Chance: 6%",
                "Count: 1",
                "----- Predicates -----",
                "Random Chance:",
                "  -> Chance: 0.3"
        ));
        assertTooltip(alternatives.get(1).getTooltip(), List.of(
                "Chance: 38.89%",
                "Count: 1"
        ));
        assertTooltip(nodes.get(1).getTooltip(), List.of(
                "Chance: 55.11%",
                "Count: 1"
        ));
    }

    @Test
    public void testAlternativesMultipleConditionedChildren() {
        List<IDataNode> nodes = poolNodes(
                AlternativesEntry.alternatives(
                        LootItem.lootTableItem(Items.DIAMOND).setWeight(3).when(LootItemKilledByPlayerCondition.killedByPlayer()),
                        LootItem.lootTableItem(Items.EMERALD).setWeight(2).when(ExplosionCondition.survivesExplosion()),
                        itemBuilder(5)
                ),
                itemBuilder(4)
        );
        List<IDataNode> alternatives = alternatives(nodes.getFirst());

        assertTooltip(alternatives.getFirst().getTooltip(), List.of(
                "Chance: 42.86%",
                "Count: 1",
                "----- Predicates -----",
                "Killed by player"
        ));
        assertTooltip(alternatives.get(1).getTooltip(), List.of(
                "Chance: 33.33%",
                "Count: 1",
                "----- Predicates -----",
                "Survives Explosion"
        ));
        assertTooltip(alternatives.get(2).getTooltip(), List.of(
                "Chance: 55.56%",
                "Count: 1"
        ));
        assertTooltip(nodes.get(1).getTooltip(), List.of(
                "Chance:",
                "  -> 57.14%",
                "    -> Killed by player",
                "  -> otherwise 66.67%",
                "    -> Survives Explosion",
                "  -> otherwise 44.44%",
                "Count: 1"
        ));
    }

    @Test
    public void testAlternativesWithoutUnconditionedChild() {
        List<IDataNode> nodes = poolNodes(
                AlternativesEntry.alternatives(LootItem.lootTableItem(Items.DIAMOND).when(LootItemKilledByPlayerCondition.killedByPlayer())),
                itemBuilder(4)
        );

        assertTooltip(alternatives(nodes.getFirst()).getFirst().getTooltip(), List.of(
                "Chance: 20%",
                "Count: 1",
                "----- Predicates -----",
                "Killed by player"
        ));
        assertTooltip(nodes.get(1).getTooltip(), List.of(
                "Chance:",
                "  -> 80%",
                "    -> Killed by player",
                "  -> otherwise 100%",
                "Count: 1"
        ));
    }

    @Test
    public void testTwoAlternatives() {
        List<IDataNode> nodes = poolNodes(
                AlternativesEntry.alternatives(LootItem.lootTableItem(Items.DIAMOND).when(LootItemKilledByPlayerCondition.killedByPlayer()), itemBuilder(5)),
                AlternativesEntry.alternatives(LootItem.lootTableItem(Items.EMERALD).setWeight(2).when(ExplosionCondition.survivesExplosion()), itemBuilder(6)),
                itemBuilder(4)
        );
        List<IDataNode> first = alternatives(nodes.getFirst());
        List<IDataNode> second = alternatives(nodes.get(1));

        assertTooltip(first.getFirst().getTooltip(), List.of(
                "Chance: 9.09%",
                "Count: 1",
                "----- Predicates -----",
                "Killed by player"
        ));
        assertTooltip(first.get(1).getTooltip(), List.of(
                "Chance:",
                "  -> 45.45%",
                "    -> Survives Explosion",
                "  -> otherwise 33.33%",
                "Count: 1"
        ));
        assertTooltip(second.getFirst().getTooltip(), List.of(
                "Chance: 18.18%",
                "Count: 1",
                "----- Predicates -----",
                "Survives Explosion"
        ));
        assertTooltip(second.get(1).getTooltip(), List.of(
                "Chance:",
                "  -> 54.55%",
                "    -> Killed by player",
                "  -> otherwise 40%",
                "Count: 1"
        ));
        assertTooltip(nodes.get(2).getTooltip(), List.of(
                "Chance:",
                "  -> 57.14%",
                "    -> All Of:",
                "      -> Killed by player",
                "      -> Survives Explosion",
                "  -> otherwise 36.36%",
                "    -> Killed by player",
                "  -> otherwise 36.36%",
                "    -> Survives Explosion",
                "  -> otherwise 26.67%",
                "Count: 1"
        ));
    }

    @Test
    public void testNegativeWeightWithoutQualityIsZero() {
        List<IDataNode> nodes = poolNodes(itemBuilder(3), LootItem.lootTableItem(Items.DIRT).setWeight(-1));

        assertEquals(1f, nodes.getFirst().getChance(), 1e-6);
        assertEquals(0f, nodes.get(1).getChance(), 1e-6);
    }

    @Test
    public void testUnregisteredSingletonKeepsItsWeight() {
        UniformContainerBase unknown = mock(UniformContainerBase.class, withSettings()
                .useConstructor(1, 0, Optional.empty(), Optional.empty()).defaultAnswer(CALLS_REAL_METHODS));

        doReturn(LootItem.MAP_CODEC).when(unknown).codec();

        List<IDataNode> nodes = entryNodes(unknown, itemBuilder(1).build());

        assertInstanceOf(MissingNode.class, nodes.getFirst());
        assertEquals(0.5f, nodes.get(1).getChance(), 1e-6);
    }

    @Test
    public void testUnregisteredCompositeOffersItsChildren() {
        Identifier id = Identifier.fromNamespaceAndPath("ali_test", "unregistered_composite");

        PluginManager.getInstance().serverRegistry.addLootTable(id, LootTable.lootTable().withPool(LootPool.lootPool().add(itemBuilder(1))).build());

        CompositeEntryBase unknown = mock(CompositeEntryBase.class, withSettings()
                .useConstructor(List.of(itemBuilder(1).build(), NestedLootTable.lootTableReference(Holder.Reference.createStandAlone(LOOKUP.lookupOrThrow(Registries.LOOT_TABLE), ResourceKey.create(Registries.LOOT_TABLE, id))).build()), Optional.empty(), Optional.empty())
                .defaultAnswer(CALLS_REAL_METHODS));

        doReturn(EntryGroup.MAP_CODEC).when(unknown).codec();

        LootModel.Composite model = assertInstanceOf(LootModel.Composite.class, UTILS.expandEntry(UTILS, unknown, List.of(), List.of()));
        List<IDataNode> nodes = entryNodes(unknown, LootItem.lootTableItem(Items.DIRT).setWeight(2).build());

        assertEquals(id, assertInstanceOf(LootModel.SubTable.class, model.children().get(1)).id());
        assertInstanceOf(MissingNode.class, nodes.getFirst());
        assertEquals(0.5f, nodes.get(1).getChance(), 1e-6);
    }

    @NotNull
    private static List<IDataNode> entryNodes(LootPoolEntryContainer... entries) {
        List<LootModel> models = Arrays.stream(entries).map((e) -> UTILS.expandEntry(UTILS, e, List.of(), List.of())).toList();
        LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, models, (c) -> new LootPoolNode(c, TooltipNode.empty()));

        return ((LootPoolNode) ModelNodeBuilder.build(new LootModel.Table(List.of(pool), (p) -> p.getFirst()))).nodes();
    }

    @NotNull
    private static List<IDataNode> poolNodes(LootPoolEntryContainer.Builder<?>... entries) {
        LootPool.Builder pool = LootPool.lootPool();

        for (LootPoolEntryContainer.Builder<?> entry : entries) {
            pool.add(entry);
        }

        return poolNode(pool.build()).nodes();
    }

    @NotNull
    private static LootPoolNode poolNode(LootPool pool) {
        return (LootPoolNode) ModelNodeBuilder.build(new LootModel.Table(List.of(NodeUtils.getPoolModel(UTILS, pool, List.of(), List.of())), (p) -> p.getFirst()));
    }

    @NotNull
    private static List<IDataNode> alternatives(IDataNode node) {
        return assertInstanceOf(AlternativesNode.class, node).nodes();
    }

    @NotNull
    private static UniformContainerBase.Builder<?> itemBuilder(int weight) {
        return LootItem.lootTableItem(Items.STONE).setWeight(weight);
    }
}
