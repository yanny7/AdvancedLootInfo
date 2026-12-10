package com.yanny.alicompat.compat.apotheosis;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IItemNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.Modification;
import com.yanny.ali.api.Prob;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ItemNode;
import com.yanny.ali.plugin.glm.GlobalLootModifierUtils;
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.ali.plugin.glm.LootPage;
import com.yanny.ali.plugin.glm.Verdict;
import com.yanny.ali.plugin.server.TooltipUtils;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IGlobalLootModifierAccessor;
import com.yanny.alicompat.accessor.IPageResolverAccessor;
import dev.shadowsoffire.apotheosis.loot.LootCategory;
import dev.shadowsoffire.apotheosis.loot.modifiers.AffixConvertLootModifier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemRandomChanceCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public class AffixConvertLootModifierAccessor extends BaseAccessor<AffixConvertLootModifier> implements IGlobalLootModifierAccessor, IPageResolverAccessor {
    @FieldAccessor
    private List<AffixConvertLootModifier.AffixConversionEntry> entries;

    @FieldAccessor
    protected LootItemCondition[] conditions;

    public AffixConvertLootModifierAccessor(AffixConvertLootModifier parent) {
        super(parent);
    }

    @Override
    public Optional<IPageLootModifier> getLootModifier(IServerUtils utils) {
        return Optional.of(GlobalLootModifierUtils.getLootModifier(utils, parent, Arrays.asList(this.conditions), (page, c) -> getModifications(utils, page, c)));
    }

    @NotNull
    @Override
    public Verdict test(IServerUtils ignoredUtils, LootPage page) {
        return GlobalLootModifierUtils.testTable(page, (location) -> matching(location) != null, true);
    }

    @NotNull
    private List<Modification> getModifications(IServerUtils utils, LootPage page, List<LootItemCondition> conditions) {
        AffixConvertLootModifier.AffixConversionEntry entry = matching(page.tableId());

        if (entry == null || entry.chance() <= 0) {
            return Collections.emptyList();
        }

        return Collections.singletonList(new Modification.Replace(Prob.and(List.of(NodeUtils.getProbability(utils, conditions), Prob.constant(entry.chance()))),
                (itemStack) -> !LootCategory.forItem(itemStack).isNone(),
                (src, itemChance) -> getNode(utils, conditions, entry, src, itemChance)));
    }

    @NotNull
    private static IDataNode getNode(IServerUtils utils, List<LootItemCondition> conditions, AffixConvertLootModifier.AffixConversionEntry entry, IDataNode src, LootChance itemChance) {
        if (!(src instanceof IItemNode node)) {
            return src;
        }

        List<LootItemCondition> shownConditions = Stream.concat(conditions.stream(), node.getConditions().stream()).toList();
        List<LootItemCondition> allConditions = Stream.concat(shownConditions.stream(), Stream.of(LootItemRandomChanceCondition.randomChance(entry.chance()).build())).toList();
        NumberExpr count = node.getCount();
        TooltipBuilder tooltip = TooltipUtils.getTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, new LootChance(itemChance.chance(), itemChance.perRoll(), null, null), LootCount.of(count), node.getFunctions(), shownConditions);

        tooltip.add(TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, entry.chance()).build(Lang.Value.PROBABILITY));
            b.add(utils.getValueTooltip(utils, entry.rarities()).build(ApotheosisLang.Branch.RARITY));
        }, ApotheosisLang.GlobalLootModifier.AFFIX_CONVERSION));

        return new ItemNode(NodeUtils.toFloat(itemChance.chance().value()), count, node.getItem(), tooltip.build(), node.getFunctions(), allConditions);
    }

    @Nullable
    private AffixConvertLootModifier.AffixConversionEntry matching(@Nullable ResourceLocation location) {
        if (location == null) {
            return null;
        }

        return entries.stream().filter((e) -> e.pattern().matches(location)).findFirst().orElse(null);
    }
}
