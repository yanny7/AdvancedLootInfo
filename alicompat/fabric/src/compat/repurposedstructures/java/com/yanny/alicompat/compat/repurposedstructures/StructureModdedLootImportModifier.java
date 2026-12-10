package com.yanny.alicompat.compat.repurposedstructures;

import com.telepathicgrunt.repurposedstructures.configs.RSMainModdedLootConfig;
import com.telepathicgrunt.repurposedstructures.misc.lootmanager.StructureModdedLootImporter;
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
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.ali.plugin.glm.LootPage;
import com.yanny.ali.plugin.glm.Match;
import com.yanny.ali.plugin.glm.PageMatch;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public record StructureModdedLootImportModifier(IServerUtils utils) implements IPageLootModifier {
    @NotNull
    @Override
    public PageMatch test(LootPage page) {
        if (isImported(page.tableId())) {
            return new PageMatch(Match.YES, List.of());
        }

        return PageMatch.NO;
    }

    @NotNull
    @Override
    public List<Modification> getModifications(LootPage page, PageMatch ignoredMatch) {
        ResourceKey<LootTable> imported = StructureModdedLootImporter.TABLE_IMPORTS.get(tableKey(page.tableId()));

        if (imported == null) {
            return List.of();
        }

        return List.of(new Modification.Add(Prob.ALWAYS, getImportModel(imported.identifier())));
    }

    @NotNull
    private LootModel.Table getImportModel(Identifier imported) {
        LootModel reference = NodeUtils.getReferenceModel(utils, imported, Prob.ALWAYS, NumberExpr.constant(1), List.of(), List.of(), (chance, node) -> {
            TooltipNode tooltip = TooltipBuilder.array((b) -> {
                b.add(TooltipBuilder.keyOnly(Lang.Group.ALL));
                b.add(TooltipBuilder.keyOnly(RepurposedStructuresLang.Value.MODDED_ITEMS_ONLY));
                b.add(TooltipUtils.getChanceTooltip(chance.chance()));
                b.add(TooltipUtils.getPerRollTooltip(chance));
            }).build();

            return new ReferenceNode(List.of(node), NodeUtils.toFloat(chance.chance().value()), tooltip);
        });
        LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, List.of(reference), (children) -> children.getFirst());

        return new LootModel.Table(List.of(pool), (pools) -> pools.getFirst());
    }

    private static boolean isImported(Identifier location) {
        ResourceKey<LootTable> key = tableKey(location);

        return RSMainModdedLootConfig.importModdedItems && StructureModdedLootImporter.TABLE_IMPORTS.containsKey(key) && !StructureModdedLootImporter.isInBlacklist(key);
    }

    @NotNull
    private static ResourceKey<LootTable> tableKey(Identifier location) {
        return ResourceKey.create(Registries.LOOT_TABLE, location);
    }
}
