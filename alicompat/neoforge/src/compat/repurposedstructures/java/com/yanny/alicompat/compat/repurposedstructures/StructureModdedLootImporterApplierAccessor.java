package com.yanny.alicompat.compat.repurposedstructures;

import com.telepathicgrunt.repurposedstructures.configs.neoforge.RSModdedLootConfig;
import com.telepathicgrunt.repurposedstructures.misc.lootmanager.StructureModdedLootImporter;
import com.telepathicgrunt.repurposedstructures.misc.neoforge.lootmanager.StructureModdedLootImporterApplier;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Modification;
import com.yanny.ali.api.Prob;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.ReferenceNode;
import com.yanny.ali.plugin.glm.GlobalLootModifierUtils;
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.ali.plugin.glm.LootPage;
import com.yanny.ali.plugin.glm.Verdict;
import com.yanny.ali.plugin.server.GenericTooltipUtils;
import com.yanny.ali.plugin.server.TooltipUtils;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IGlobalLootModifierAccessor;
import com.yanny.alicompat.accessor.IPageResolverAccessor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public class StructureModdedLootImporterApplierAccessor extends BaseAccessor<StructureModdedLootImporterApplier> implements IGlobalLootModifierAccessor, IPageResolverAccessor {
    @FieldAccessor
    protected LootItemCondition[] conditions;

    public StructureModdedLootImporterApplierAccessor(StructureModdedLootImporterApplier parent) {
        super(parent);
    }

    @Override
    public Optional<IPageLootModifier> getLootModifier(IServerUtils utils) {
        return Optional.of(GlobalLootModifierUtils.getLootModifier(utils, parent, Arrays.asList(conditions), (page, c) -> getModifications(utils, page, c)));
    }

    @NotNull
    @Override
    public Verdict test(IServerUtils ignoredUtils, LootPage page) {
        return GlobalLootModifierUtils.testTable(page, StructureModdedLootImporterApplierAccessor::isImported, false);
    }

    @NotNull
    private static List<Modification> getModifications(IServerUtils utils, LootPage page, List<LootItemCondition> conditions) {
        ResourceLocation imported = StructureModdedLootImporter.TABLE_IMPORTS.get(page.tableId());

        if (imported == null) {
            return List.of();
        }

        return List.of(new Modification.Add(NodeUtils.getProbability(utils, conditions), getImportModel(utils, conditions, imported)));
    }

    @NotNull
    private static LootModel.Table getImportModel(IServerUtils utils, List<LootItemCondition> conditions, ResourceLocation imported) {
        LootModel reference = NodeUtils.getReferenceModel(utils, imported, Prob.ALWAYS, NumberExpr.constant(1), List.of(), conditions, (chance, node) -> {
            TooltipNode tooltip = TooltipBuilder.array((b) -> {
                b.add(TooltipBuilder.keyOnly(Lang.Group.ALL));
                b.add(TooltipBuilder.keyOnly(RepurposedStructuresLang.Value.MODDED_ITEMS_ONLY));
                b.add(TooltipUtils.getChanceTooltip(chance.chance()));
                b.add(TooltipUtils.getPerRollTooltip(chance));
                b.add(GenericTooltipUtils.getConditionsSectionTooltip(utils, conditions));
            }).build();

            return new ReferenceNode(List.of(node), NodeUtils.toFloat(chance.chance().value()), tooltip);
        });
        LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, List.of(reference), (children) -> children.get(0));

        return new LootModel.Table(List.of(pool), (pools) -> pools.get(0));
    }

    private static boolean isImported(ResourceLocation location) {
        return RSModdedLootConfig.importModdedItems.get() && StructureModdedLootImporter.TABLE_IMPORTS.containsKey(location) && !StructureModdedLootImporter.isInBlacklist(location);
    }
}
