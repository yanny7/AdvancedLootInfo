package com.yanny.alicompat.compat.arsnouveau;

import com.hollingsworth.arsnouveau.api.loot.DungeonLootEnhancerModifier;
import com.hollingsworth.arsnouveau.api.loot.DungeonLootTables;
import com.hollingsworth.arsnouveau.setup.config.Config;
import com.yanny.aci.api.NumberExpr;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Modification;
import com.yanny.ali.api.Prob;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.MissingNode;
import com.yanny.ali.plugin.glm.GlobalLootModifierUtils;
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.ali.plugin.server.MissingTooltipUtils;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.GlmNodeUtils;
import com.yanny.alicompat.accessor.IGlobalLootModifierAccessor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.function.Supplier;
import java.util.stream.Stream;

public class DungeonLootEnhancerModifierAccessor extends BaseAccessor<DungeonLootEnhancerModifier> implements IGlobalLootModifierAccessor {
    @FieldAccessor
    protected LootItemCondition[] conditions;

    public DungeonLootEnhancerModifierAccessor(DungeonLootEnhancerModifier parent) {
        super(parent);
    }

    @Override
    public Optional<IPageLootModifier> getLootModifier(IServerUtils utils) {
        List<Drop> drops = new ArrayList<>();
        List<Supplier<ItemStack>> unsupported = new ArrayList<>();
        Random random = DungeonLootTables.r;

        DungeonLootTables.r = TrapRandom.INSTANCE;

        try {
            collect(drops, unsupported, DungeonLootTables.BASIC_LOOT, parent.commonChance, parent.commonRolls);
            collect(drops, unsupported, DungeonLootTables.UNCOMMON_LOOT, parent.uncommonChance, parent.uncommonRolls);
            collect(drops, unsupported, DungeonLootTables.RARE_LOOT, parent.rareChance, parent.rareRolls);

            if (Config.SPAWN_TOMES.get()) {
                collect(drops, unsupported, DungeonLootTables.CASTER_TOMES, parent.rareChance, parent.rareRolls);
            }
        } finally {
            DungeonLootTables.r = random;
        }

        if (drops.isEmpty() && unsupported.isEmpty()) {
            return Optional.empty();
        }

        return Optional.of(GlobalLootModifierUtils.getLootModifier(utils, parent, Arrays.asList(this.conditions),
                (page, c) -> Stream.concat(
                        drops.stream().map((d) -> GlmNodeUtils.addItem(utils, c, d.stack(), d.chance(), d.count())),
                        unsupported.stream().map((s) -> addMissing(utils, c, s))
                ).toList()));
    }

    @NotNull
    private static Modification addMissing(IServerUtils utils, List<LootItemCondition> conditions, Supplier<ItemStack> supplier) {
        IDataNode node = new MissingNode(MissingTooltipUtils.getMissingValueTooltip(utils, supplier).build());
        LootModel.Leaf leaf = new LootModel.Leaf(Prob.ALWAYS, NumberExpr.constant(1), 1, null, null, (chance) -> node);
        LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, List.of(leaf), (children) -> children.get(0));

        return new Modification.Add(NodeUtils.getProbability(utils, conditions), new LootModel.Table(List.of(pool), (pools) -> pools.get(0)));
    }

    private static void collect(List<Drop> drops, List<Supplier<ItemStack>> unsupported, List<Supplier<ItemStack>> pool, double chance, int rolls) {
        if (pool.isEmpty() || rolls <= 0 || chance <= 0) {
            return;
        }

        float rolledChance = (float) (1 - Math.pow(1 - chance / pool.size(), rolls));

        for (Supplier<ItemStack> supplier : pool) {
            ItemStack stack;

            try {
                stack = supplier.get();
            } catch (Throwable e) {
                unsupported.add(supplier);
                continue;
            }

            if (!stack.isEmpty()) {
                drops.add(new Drop(stack, NumberExpr.constant(stack.getCount()), rolledChance));
            }
        }
    }

    private record Drop(ItemStack stack, NumberExpr count, float chance) {}

    private static final class TrapRandom extends Random {
        private static final TrapRandom INSTANCE = new TrapRandom();

        @Override
        protected int next(int bits) {
            throw new UnsupportedOperationException();
        }
    }
}
