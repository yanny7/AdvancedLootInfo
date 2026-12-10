package com.yanny.alicompat.compat.apotheosis;

import com.mojang.datafixers.util.Either;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Modification;
import com.yanny.ali.api.Prob;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.common.nodes.LootPoolNode;
import com.yanny.ali.plugin.glm.GlobalLootModifierUtils;
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.ali.plugin.glm.LootPage;
import com.yanny.ali.plugin.glm.Verdict;
import com.yanny.ali.plugin.server.TooltipUtils;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IGlobalLootModifierAccessor;
import com.yanny.alicompat.accessor.IPageResolverAccessor;
import dev.shadowsoffire.apotheosis.adventure.AdventureConfig;
import dev.shadowsoffire.apotheosis.adventure.loot.AffixLootEntry;
import dev.shadowsoffire.apotheosis.adventure.loot.AffixLootModifier;
import dev.shadowsoffire.apotheosis.adventure.loot.AffixLootRegistry;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

public class AffixLootModifierAccessor extends BaseAccessor<AffixLootModifier> implements IGlobalLootModifierAccessor, IPageResolverAccessor {
    @FieldAccessor
    protected LootItemCondition[] conditions;

    public AffixLootModifierAccessor(AffixLootModifier parent) {
        super(parent);
    }

    @Override
    public Optional<IPageLootModifier> getLootModifier(IServerUtils utils) {
        return Optional.of(GlobalLootModifierUtils.getLootModifier(utils, parent, Arrays.asList(this.conditions),
                (page, c) -> List.of(getModification(utils, page, c))));
    }

    @NotNull
    @Override
    public Verdict test(IServerUtils ignoredUtils, LootPage page) {
        return GlobalLootModifierUtils.testTable(page, (location) -> ApotheosisUtils.matches(AdventureConfig.AFFIX_ITEM_LOOT_RULES, location), true);
    }

    @NotNull
    private static Modification getModification(IServerUtils utils, LootPage page, List<LootItemCondition> conditions) {
        Collection<AffixLootEntry> entries = AffixLootRegistry.INSTANCE.getValues();
        float chance = ApotheosisUtils.chance(AdventureConfig.AFFIX_ITEM_LOOT_RULES, page.tableId());
        List<LootModel> leaves = entries.stream().map((entry) -> getEntryModel(utils, conditions, entry)).toList();
        TooltipNode tooltip = TooltipBuilder.array((b) -> {
            b.add(TooltipBuilder.keyOnly(Lang.Group.RANDOM));
            b.add(utils.getValueTooltip(utils, chance).build(Lang.Value.PROBABILITY));
            b.add(TooltipBuilder.keyOnly(ApotheosisLang.Conditions.REQUIRES_PLAYER));
            b.add(utils.getValueTooltip(utils, conditions).build(Lang.Branch.PREDICATES));
        }, ApotheosisLang.GlobalLootModifier.RANDOM_AFFIX_ITEM).build();
        LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, leaves, (children) -> new LootPoolNode(children, tooltip));

        return new Modification.Add(Prob.and(List.of(NodeUtils.getProbability(utils, conditions), Prob.constant(chance))), new LootModel.Table(List.of(pool), (pools) -> pools.get(0)));
    }

    @NotNull
    private static LootModel getEntryModel(IServerUtils utils, List<LootItemCondition> conditions, AffixLootEntry entry) {
        return new LootModel.Leaf(Prob.ALWAYS, NumberExpr.constant(entry.getWeight()), 1, Either.left(entry.getStack()), LootCount.of(NumberExpr.constant(1)), (chance) -> getEntryNode(utils, conditions, entry, chance));
    }

    @NotNull
    private static IDataNode getEntryNode(IServerUtils utils, List<LootItemCondition> conditions, AffixLootEntry entry, LootChance chanceExpr) {
        TooltipBuilder tooltip = TooltipUtils.getTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, chanceExpr, LootCount.of(NumberExpr.constant(1)), Collections.emptyList(), conditions);

        tooltip.add(utils.getValueTooltip(utils, entry.getWeight()).build(Lang.Value.WEIGHT));
        tooltip.add(utils.getValueTooltip(utils, entry.getQuality()).build(Lang.Description.QUALITY));
        tooltip.add(utils.getValueTooltip(utils, entry.getMinRarity()).build(ApotheosisLang.Value.MIN_RARITY));
        tooltip.add(utils.getValueTooltip(utils, entry.getMaxRarity()).build(ApotheosisLang.Value.MAX_RARITY));
        tooltip.add(utils.getValueTooltip(utils, entry.getDimensions()).build(Lang.Branch.DIMENSIONS));
        tooltip.add(utils.getValueTooltip(utils, entry.getStages()).build(ApotheosisLang.Branch.STAGES));

        return new ItemNode(NodeUtils.toFloat(chanceExpr.chance().value()), NumberExpr.constant(1), entry.getStack(), tooltip.build(), Collections.emptyList(), conditions);
    }
}
