package com.yanny.ali.plugin.server;

import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.language.Lang;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.storage.loot.functions.*;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static com.yanny.ali.plugin.server.GenericTooltipUtils.getMapTooltip;
import static com.yanny.ali.plugin.server.GenericTooltipUtils.getStandaloneTooltip;

public class FunctionTooltipUtils {
    @NotNull
    public static TooltipBuilder getApplyBonusTooltip(IServerUtils utils, ApplyBonusCount fun) {
        return hideWhenFoldedIntoCount(TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.enchantment).build(Lang.Value.ENCHANTMENT));
            b.add(utils.getValueTooltip(utils, fun.formula).build(Lang.Value.FORMULA));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.APPLY_BONUS), fun);
    }

    @NotNull
    public static TooltipBuilder getCopyNameTooltip(IServerUtils utils, CopyNameFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.source).build(Lang.Value.SOURCE));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.COPY_NAME);
    }

    @NotNull
    public static TooltipBuilder getCopyCustomDataTooltip(IServerUtils utils, CopyCustomDataFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.source).build(Lang.Value.SOURCE));
            b.add(utils.getValueTooltip(utils, fun.operations).build(Lang.Branch.COPY_OPERATIONS));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.COPY_CUSTOM_DATA);
    }

    @NotNull
    public static TooltipBuilder getCopyStateTooltip(IServerUtils utils, CopyBlockState fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.block).build(Lang.Value.BLOCK));
            b.add(utils.getValueTooltip(utils, fun.properties.stream().sorted(Comparator.comparing(Property::getName)).toList()).build(Lang.Branch.PROPERTIES));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.COPY_STATE);
    }

    @NotNull
    public static TooltipBuilder getEnchantRandomlyTooltip(IServerUtils utils, EnchantRandomlyFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.options).build(Lang.Branch.ENCHANTMENTS));
            b.add(utils.getValueTooltip(utils, fun.onlyCompatible).build(Lang.Value.ONLY_COMPATIBLE));
            b.add(utils.getValueTooltip(utils, fun.includeAdditionalCostComponent).build(Lang.Value.INCLUDE_ADDITIONAL_COST_COMPONENT));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
            b.showEmpty();
        }, Lang.Functions.ENCHANT_RANDOMLY);
    }

    @NotNull
    public static TooltipBuilder getEnchantWithLevelsTooltip(IServerUtils utils, EnchantWithLevelsFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(TooltipUtils.getIntNumberTooltip(utils, fun.levels).build(Lang.Value.LEVELS));
            b.add(utils.getValueTooltip(utils, fun.options).build(Lang.Branch.OPTIONS));
            b.add(utils.getValueTooltip(utils, fun.includeAdditionalCostComponent).build(Lang.Value.INCLUDE_ADDITIONAL_COST_COMPONENT));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.ENCHANT_WITH_LEVELS);
    }

    @NotNull
    public static TooltipBuilder getExplorationMapTooltip(IServerUtils utils, ExplorationMapFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.destination).build(Lang.Value.DESTINATION));
            b.add(utils.getValueTooltip(utils, fun.mapDecoration).build(Lang.Value.MAP_DECORATION));
            b.add(utils.getValueTooltip(utils, fun.zoom).build(Lang.Value.ZOOM));
            b.add(utils.getValueTooltip(utils, fun.searchRadius).build(Lang.Value.SEARCH_RADIUS));
            b.add(utils.getValueTooltip(utils, fun.skipKnownStructures).build(Lang.Value.SKIP_KNOWN_STRUCTURES));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.EXPLORATION_MAP);
    }

    @NotNull
    public static TooltipBuilder getExplosionDecayTooltip(IServerUtils utils, ApplyExplosionDecay fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
            b.showEmpty();
        }, Lang.Functions.EXPLOSION_DECAY);
    }

    @NotNull
    public static TooltipBuilder getFillPlayerHeadTooltip(IServerUtils utils, FillPlayerHead fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.entityTarget).build(Lang.Value.TARGET));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.FILL_PLAYER_HEAD);
    }

    @NotNull
    public static TooltipBuilder getFurnaceSmeltTooltip(IServerUtils utils, SmeltItemFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.useInputCount).build(Lang.Value.USE_INPUT_COUNT));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
            b.showEmpty();
        }, Lang.Functions.FURNACE_SMELT);
    }

    @NotNull
    public static TooltipBuilder getLimitCountTooltip(IServerUtils utils, LimitCount fun) {
        return hideWhenFoldedIntoCount(TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.limit).build(Lang.Value.LIMIT));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.LIMIT_COUNT), fun);
    }

    @NotNull
    public static TooltipBuilder getEnchantedCountIncreaseTooltip(IServerUtils utils, EnchantedCountIncreaseFunction fun) {
        return hideWhenFoldedIntoCount(TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.enchantment).build(Lang.Value.ENCHANTMENT));
            b.add(utils.getValueTooltip(utils, fun.count).build(Lang.Value.COUNT));

            if (fun.limit > 0) {
                b.add(utils.getValueTooltip(utils, fun.limit).build(Lang.Value.LIMIT));
            }

            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
            b.showEmpty();
        }, Lang.Functions.ENCHANTED_COUNT_INCREASE), fun);
    }

    @NotNull
    public static TooltipBuilder getReferenceTooltip(IServerUtils utils, FunctionReference fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.name).build(Lang.Value.NAME));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.REFERENCE);
    }

    @NotNull
    public static TooltipBuilder getSequenceTooltip(IServerUtils utils, SequenceFunction fun) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, fun.functions)), Lang.Functions.SEQUENCE);
    }

    @NotNull
    public static TooltipBuilder getSetAttributesTooltip(IServerUtils utils, SetAttributesFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.modifiers).build(Lang.Branch.MODIFIERS));
            b.add(utils.getValueTooltip(utils, fun.replace).build(Lang.Value.REPLACE));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_ATTRIBUTES);
    }

    @NotNull
    public static TooltipBuilder getSetBannerPatternTooltip(IServerUtils utils, SetBannerPatternFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.append).build(Lang.Value.APPEND));
            b.add(utils.getValueTooltip(utils, fun.patterns).build(Lang.Branch.BANNER_PATTERNS));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_BANNER_PATTERN);
    }

    @NotNull
    public static TooltipBuilder getSetContentsTooltip(IServerUtils utils, SetContainerContents fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.component).build(Lang.Value.CONTAINER));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
            b.add(utils.getValueTooltip(utils, fun.entries).build(Lang.Branch.ENTRIES));
        }, Lang.Functions.SET_CONTENTS);
    }

    @NotNull
    public static TooltipBuilder getSetCountTooltip(IServerUtils utils, SetItemCountFunction fun) {
        return hideWhenFoldedIntoCount(TooltipBuilder.array((b) -> {
            b.add(TooltipUtils.getIntNumberTooltip(utils, fun.count).build(Lang.Value.COUNT));
            b.add(utils.getValueTooltip(utils, fun.add).build(Lang.Value.ADD));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_COUNT), fun);
    }

    @NotNull
    public static TooltipBuilder getSetDamageTooltip(IServerUtils utils, SetItemDamageFunction fun) {
        return TooltipBuilder.array((b) -> {
            List<TooltipNode> conditions = new ArrayList<>();
            TooltipBuilder damage = TooltipBuilder.percent(utils.convertNumber(utils, fun.damage, conditions));

            conditions.forEach(damage::add);
            b.add(damage.build(Lang.Value.DAMAGE));
            b.add(utils.getValueTooltip(utils, fun.add).build(Lang.Value.ADD));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_DAMAGE);
    }

    @NotNull
    public static TooltipBuilder getSetEnchantmentsTooltip(IServerUtils utils, SetEnchantmentsFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(getMapTooltip(utils, fun.enchantments, TooltipUtils.comparingHolder(Enchantment::toString), GenericTooltipUtils::getEnchantmentLevelsEntryTooltip).build(Lang.Branch.ENCHANTMENTS));
            b.add(utils.getValueTooltip(utils, fun.add).build(Lang.Value.ADD));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_ENCHANTMENTS);
    }

    @NotNull
    public static TooltipBuilder getSetInstrumentTooltip(IServerUtils utils, SetInstrumentFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.options).build(Lang.Branch.OPTIONS));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_INSTRUMENT);
    }

    @NotNull
    public static TooltipBuilder getSetLootTableTooltip(IServerUtils utils, SetContainerLootTable fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.name).build(Lang.Value.NAME));
            b.add(utils.getValueTooltip(utils, fun.seed).build(Lang.Value.SEED));
            b.add(utils.getValueTooltip(utils, fun.type).build(Lang.Value.BLOCK_ENTITY_TYPE));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_LOOT_TABLE);
    }

    @NotNull
    public static TooltipBuilder getSetLoreTooltip(IServerUtils utils, SetLoreFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.mode).build(Lang.Value.LIST_OPERATION));
            b.add(utils.getValueTooltip(utils, fun.lore).build(Lang.Branch.LORE));
            b.add(utils.getValueTooltip(utils, fun.resolutionContext).build(Lang.Value.RESOLUTION_CONTEXT));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_LORE);
    }

    @NotNull
    public static TooltipBuilder getSetNameTooltip(IServerUtils utils, SetNameFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.name).build(Lang.Value.NAME));
            b.add(utils.getValueTooltip(utils, fun.resolutionContext).build(Lang.Value.RESOLUTION_CONTEXT));
            b.add(utils.getValueTooltip(utils, fun.target).build(Lang.Value.TARGET));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_NAME);
    }

    @NotNull
    public static TooltipBuilder getSetCustomDataTooltip(IServerUtils utils, SetCustomDataFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.tag.toString()).build(Lang.Value.TAG));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_CUSTOM_DATA);
    }

    @NotNull
    public static TooltipBuilder getSetPotionTooltip(IServerUtils utils, SetPotionFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.potion).build(Lang.Value.POTION));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_POTION);
    }

    @NotNull
    public static TooltipBuilder getSetStewEffectTooltip(IServerUtils utils, SetStewEffectFunction fun) {
        return TooltipBuilder.array((b) -> {
            if (!fun.effects.isEmpty()) {
                b.add(utils.getValueTooltip(utils, fun.effects));
            }

            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_STEW_EFFECT);
    }

    @NotNull
    public static TooltipBuilder getSetItemTooltip(IServerUtils utils, SetItemFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.item).build(Lang.Value.ITEM));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
            b.showEmpty();
        }, Lang.Functions.SET_ITEM);
    }

    @NotNull
    public static TooltipBuilder getSetComponentsTooltip(IServerUtils utils, SetComponentsFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.components).build(Lang.Branch.COMPONENTS));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
            b.showEmpty();
        }, Lang.Functions.SET_COMPONENTS);
    }

    @NotNull
    public static TooltipBuilder getModifyContentsTooltip(IServerUtils utils, ModifyContainerContents fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.component).build(Lang.Value.CONTAINER));
            b.add(TooltipBuilder.branch((c) -> c.add(utils.getValueTooltip(utils, fun.modifier))).build(Lang.Branch.MODIFIER));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.MODIFY_CONTENTS);
    }

    @NotNull
    public static TooltipBuilder getFilteredTooltip(IServerUtils utils, FilteredFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.filter).build(Lang.Branch.FILTER));
            b.add(utils.getValueTooltip(utils, fun.onPass).build(Lang.Branch.ON_PASS));
            b.add(utils.getValueTooltip(utils, fun.onFail).build(Lang.Branch.ON_FAIL));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.FILTERED);
    }

    @NotNull
    public static TooltipBuilder getCopyComponentsTooltip(IServerUtils utils, CopyComponentsFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.source).build(Lang.Value.SOURCE));
            b.add(utils.getValueTooltip(utils, fun.include).build(Lang.Branch.INCLUDE));
            b.add(utils.getValueTooltip(utils, fun.exclude).build(Lang.Branch.EXCLUDE));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.COPY_COMPONENTS);
    }

    @NotNull
    public static TooltipBuilder getSetFireworksTooltip(IServerUtils utils, SetFireworksFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(getStandaloneTooltip(utils, fun.explosions).build(Lang.Branch.EXPLOSIONS));
            b.add(utils.getValueTooltip(utils, fun.flightDuration).build(Lang.Value.FLIGHT_DURATION));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_FIREWORKS);
    }

    @NotNull
    public static TooltipBuilder getSetFireworkExplosionTooltip(IServerUtils utils, SetFireworkExplosionFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.shape).build(Lang.Value.SHAPE));
            b.add(utils.getValueTooltip(utils, fun.colors).build(Lang.Value.COLORS));
            b.add(utils.getValueTooltip(utils, fun.fadeColors).build(Lang.Value.FADE_COLORS));
            b.add(utils.getValueTooltip(utils, fun.trail).build(Lang.Value.TRAIL));
            b.add(utils.getValueTooltip(utils, fun.twinkle).build(Lang.Value.TWINKLE));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_FIREWORK_EXPLOSION);
    }

    @NotNull
    public static TooltipBuilder getSetBookCoverTooltip(IServerUtils utils, SetBookCoverFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.author).build(Lang.Value.AUTHOR));
            b.add(utils.getValueTooltip(utils, fun.title).build(Lang.Branch.TITLE));
            b.add(utils.getValueTooltip(utils, fun.generation).build(Lang.Value.GENERATION));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_BOOK_COVER);
    }

    @NotNull
    public static TooltipBuilder getSetWrittenBookPagesTooltip(IServerUtils utils, SetWrittenBookPagesFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.pages).build(Lang.Branch.PAGES));
            b.add(utils.getValueTooltip(utils, fun.pageOperation).build(Lang.Value.LIST_OPERATION));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_WRITTEN_BOOK_PAGES);
    }

    @NotNull
    public static TooltipBuilder getSetWritableBookPagesTooltip(IServerUtils utils, SetWritableBookPagesFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.pages).build(Lang.Branch.PAGES));
            b.add(utils.getValueTooltip(utils, fun.pageOperation).build(Lang.Value.LIST_OPERATION));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_WRITABLE_BOOK_PAGES);
    }

    @NotNull
    public static TooltipBuilder getToggleTooltipsTooltip(IServerUtils utils, ToggleTooltips fun) {
        return TooltipBuilder.array((b) -> {
            b.add(getMapTooltip(utils, fun.values, Comparator.comparing(BuiltInRegistries.DATA_COMPONENT_TYPE::getKey), GenericTooltipUtils::getDataComponentEntryTooltip).build(Lang.Branch.COMPONENTS));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.TOGGLE_TOOLTIPS);
    }

    @NotNull
    public static TooltipBuilder getSetOminousBottleAmplifierTooltip(IServerUtils utils, SetOminousBottleAmplifierFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(TooltipUtils.getIntNumberTooltip(utils, fun.amplifier).build(Lang.Value.AMPLIFIER));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_OMINOUS_BOTTLE_AMPLIFIER);
    }

    @NotNull
    public static TooltipBuilder getSetCustomModelDataTooltip(IServerUtils utils, SetCustomModelDataFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.floats).build(Lang.Branch.FLOATS));
            b.add(utils.getValueTooltip(utils, fun.colors).build(Lang.Branch.COLORS));
            b.add(utils.getValueTooltip(utils, fun.flags).build(Lang.Branch.FLAGS));
            b.add(utils.getValueTooltip(utils, fun.strings).build(Lang.Branch.STRINGS));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_CUSTOM_MODEL_DATA);
    }

    @NotNull
    public static TooltipBuilder getDiscardItemTooltip(IServerUtils utils, DiscardItem fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
            b.showEmpty();
        }, Lang.Functions.DISCARD_ITEM);
    }

    @NotNull
    public static TooltipBuilder getSetRandomDyesTooltip(IServerUtils utils, SetRandomDyesFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.numberOfDyes).build(Lang.Value.NUMBER_OF_DYES));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_RANDOM_DYES);
    }

    @NotNull
    public static TooltipBuilder getSetRandomPotionsTooltip(IServerUtils utils, SetRandomPotionFunction fun) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, fun.options).build(Lang.Branch.POTIONS));
            b.add(utils.getValueTooltip(utils, fun.predicates).build(Lang.Branch.PREDICATES));
        }, Lang.Functions.SET_RANDOM_POTIONS);
    }

    /**
     * Marks a function whose effect {@link TooltipUtils} already folds into the displayed count as advanced-only - the
     * count says it all, so repeating the function is noise. A conditional function is not folded in the same way (it
     * only widens the range), so it stays visible and keeps its predicates readable.
     */
    @NotNull
    private static TooltipBuilder hideWhenFoldedIntoCount(TooltipBuilder builder, LootItemConditionalFunction fun) {
        if (!TooltipUtils.isConditional(fun)) {
            builder.isAdvancedTooltip();
        }

        return builder;
    }
}
