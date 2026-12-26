package com.yanny.ali.test;

import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.ILootModifier;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.ListNode;
import com.yanny.ali.api.Modification;
import com.yanny.ali.manager.AliServerRegistry;
import com.yanny.ali.manager.PluginManager;
import com.yanny.ali.plugin.Plugin;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.ali.plugin.glm.LootPage;
import com.yanny.ali.plugin.glm.PageMatch;
import net.minecraft.advancements.predicates.StatePropertiesPredicate;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.AlternativesEntry;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.MatchBlock;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static com.yanny.aci.test.utils.TestUtils.assertTooltip;
import static com.yanny.ali.test.TooltipTestSuite.LOOKUP;
import static org.junit.jupiter.api.Assertions.*;

public class CurrentBlockTest {
    private AliServerRegistry registry;

    @BeforeEach
    public void setUpRegistry() {
        PluginManager manager = PluginManager.getInstance();

        registry = new AliServerRegistry(manager.commonRegistry, manager.serverRegistry.getServerLevel());
        new Plugin().registerServer(registry);
    }

    @Test
    public void ownBlockIsLeftOut() {
        registry.setCurrentBlock(Blocks.WHEAT);

        assertBlockLeftOut(Blocks.WHEAT);
        assertBlockShown(Blocks.CARROTS, "minecraft:carrots");
    }

    @Test
    public void blockIsShownOutsideItsTable() {
        assertBlockShown(Blocks.WHEAT, "minecraft:wheat");

        registry.setCurrentBlock(Blocks.WHEAT);
        registry.clearCurrentBlock();
        assertBlockShown(Blocks.WHEAT, "minecraft:wheat");
    }

    @Test
    public void ownBlockIsShownWithoutProperties() {
        registry.setCurrentBlock(Blocks.WHEAT);

        assertTooltip(tooltip(registry, MatchBlock.blockMatches(LOOKUP.lookupOrThrow(Registries.BLOCK), Blocks.WHEAT).build()), List.of(
                "Match Block:",
                "  -> Block: minecraft:wheat"
        ));
    }

    @Test
    public void blockNamedByLootModifierIsShown() {
        List<TooltipNode> named = new ArrayList<>();

        registry.registerLootModifiers((utils) -> {
            named.add(tooltip(utils, grown(Blocks.WHEAT)));
            return List.of();
        });
        registry.buildLootModifiers();

        registry.setCurrentBlock(Blocks.WHEAT);
        assertBlockShown(Blocks.WHEAT, "minecraft:wheat");
        assertEquals(named, List.of(tooltip(registry, grown(Blocks.WHEAT))));

        registry.setCurrentBlock(Blocks.CARROTS);
        assertBlockLeftOut(Blocks.CARROTS);
    }

    @Test
    public void blockNamedByGlobalLootModifierIsShown() {
        registry.registerGlobalLootModifiers((utils) -> {
            TooltipNode named = tooltip(utils, grown(Blocks.WHEAT));

            return List.of(new IPageLootModifier() {
                @NotNull
                @Override
                public PageMatch test(LootPage page) {
                    return PageMatch.NO;
                }

                @NotNull
                @Override
                public List<Modification> getModifications(LootPage page, PageMatch match) {
                    return fail(named.toString());
                }
            });
        });

        assertEquals(1, registry.buildPageLootModifiers().size());
        registry.setCurrentBlock(Blocks.WHEAT);
        assertBlockShown(Blocks.WHEAT, "minecraft:wheat");
    }

    @Test
    public void failingLootModifierDoesNotAffectOtherBlocks() {
        registry.registerLootModifiers((utils) -> {
            tooltip(utils, grown(Blocks.WHEAT));
            throw new IllegalStateException("broken");
        });

        assertTrue(registry.buildLootModifiers().isEmpty());
        registry.setCurrentBlock(Blocks.CARROTS);
        assertBlockLeftOut(Blocks.CARROTS);
    }

    @Test
    public void namedBlocksLastOneScan() {
        registry.registerLootModifiers((utils) -> {
            tooltip(utils, grown(Blocks.WHEAT));
            return List.of();
        });
        registry.buildLootModifiers();
        registry.clearCaches();

        registry.setCurrentBlock(Blocks.WHEAT);
        assertBlockLeftOut(Blocks.WHEAT);
    }

    @Test
    public void lootModifierConditionIsTheSameEventAsInTheTable() {
        registry.registerLootModifiers((utils) -> List.of(new ILootModifier<Block>() {
            private final List<Modification> modifications = List.of(
                    new Modification.Remove(NodeUtils.getProbability(utils, List.of(grown(Blocks.WHEAT))), (stack) -> stack.is(Items.WHEAT)));

            @Override
            public boolean predicate(Block value) {
                return value == Blocks.WHEAT;
            }

            @NotNull
            @Override
            public List<Modification> getModifications() {
                return modifications;
            }

            @NotNull
            @Override
            public IType<Block> getType() {
                return IType.BLOCK;
            }
        }));

        List<Modification> modifications = registry.buildLootModifiers().getFirst().getModifications();
        LootTable table = LootTable.lootTable().withPool(LootPool.lootPool().add(AlternativesEntry.alternatives(
                LootItem.lootTableItem(Items.WHEAT).when(() -> grown(Blocks.WHEAT)),
                LootItem.lootTableItem(Items.WHEAT_SEEDS)
        ))).build();

        registry.setCurrentBlock(Blocks.WHEAT);

        IDataNode node = NodeUtils.getLootTableNode(registry, NodeUtils.getTableModel(registry, table, List.of(), List.of()), modifications);

        assertEquals(0, find(node, Items.WHEAT).getChance(), 1e-6);
        assertTooltip(find(node, Items.WHEAT).getTooltip(), List.of(
                "Chance: 0%",
                "Count: 1",
                "----- Predicates -----",
                "Match Block:",
                "  -> Block: minecraft:wheat",
                "  -> Properties: age: 7"
        ));
    }

    private void assertBlockLeftOut(Block block) {
        assertTooltip(tooltip(registry, grown(block)), List.of(
                "Match Block:",
                "  -> Properties: age: 7"
        ));
    }

    private void assertBlockShown(Block block, String name) {
        assertTooltip(tooltip(registry, grown(block)), List.of(
                "Match Block:",
                String.format("  -> Block: %s", name),
                "  -> Properties: age: 7"
        ));
    }

    @NotNull
    private static TooltipNode tooltip(IServerUtils utils, LootItemCondition condition) {
        return utils.getConditionTooltip(utils, condition).build();
    }

    @NotNull
    private static LootItemCondition grown(Block block) {
        return MatchBlock.blockMatches(LOOKUP.lookupOrThrow(Registries.BLOCK), block,
                StatePropertiesPredicate.Builder.properties().hasProperty(CropBlock.AGE, CropBlock.MAX_AGE)).build();
    }

    @NotNull
    private static ItemNode find(IDataNode node, Item item) {
        List<ItemNode> found = new ArrayList<>();

        collect(node, item, found);
        assertEquals(1, found.size());
        return found.getFirst();
    }

    private static void collect(IDataNode node, Item item, List<ItemNode> found) {
        if (node instanceof ItemNode itemNode && itemNode.getItem().left().filter((s) -> s.is(item)).isPresent()) {
            found.add(itemNode);
        }
        if (node instanceof ListNode list) {
            list.nodes().forEach((n) -> collect(n, item, found));
        }
    }
}
