package com.yanny.ali.plugin.server;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.language.ITooltipKey;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.ScanCache;
import net.minecraft.advancements.critereon.MinMaxBounds;
import net.minecraft.advancements.critereon.MobEffectsPredicate;
import net.minecraft.advancements.critereon.PlayerPredicate;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.stats.Stat;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.IntRange;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.providers.number.NumberProvider;
import org.jetbrains.annotations.NotNull;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

public class GenericTooltipUtils {
    @NotNull
    public static TooltipNode getConditionsSectionTooltip(IServerUtils utils, List<LootItemCondition> conditions) {
        if (conditions.isEmpty()) {
            return TooltipNode.empty();
        }

        return ScanCache.section(conditions, () -> getSectionTooltip(utils.getValueTooltip(utils, conditions).build(), Lang.Utils.DELIMITER_CONDITIONS).build());
    }

    @NotNull
    public static TooltipNode getFunctionsSectionTooltip(IServerUtils utils, List<LootItemFunction> functions) {
        if (functions.isEmpty()) {
            return TooltipNode.empty();
        }

        return ScanCache.section(functions, () -> getSectionTooltip(utils.getValueTooltip(utils, functions).build(), Lang.Utils.DELIMITER_FUNCTIONS).build());
    }

    /**
     * Prepends a delimiter line to a section. The delimiter is a sibling of the content, so it has to mirror the
     * content's visibility itself - otherwise a section whose entries are all advanced-only would render as a lone
     * delimiter with nothing under it.
     */
    @NotNull
    private static TooltipBuilder getSectionTooltip(TooltipNode content, ITooltipKey delimiterKey) {
        if (content.isBlank(true)) {
            return TooltipBuilder.empty();
        }

        TooltipBuilder delimiter = TooltipBuilder.keyOnly(delimiterKey);

        if (content.isBlank(false)) {
            delimiter.isAdvancedTooltip();
        }

        return TooltipBuilder.array((b) -> {
            b.add(delimiter);
            b.add(content);
        });
    }

    @NotNull
    public static <K, V> TooltipBuilder getMapTooltip(IServerUtils utils, Map<K, V> values, Comparator<K> comparator, BiFunction<IServerUtils, Map.Entry<K, V>, TooltipBuilder> mapper) {
        if (!values.isEmpty()) {
            return TooltipBuilder.branch((b) -> values.entrySet().stream()
                    .sorted(Map.Entry.comparingByKey(comparator))
                    .forEach((e) -> b.add(mapper.apply(utils, e))));
        }

        return TooltipBuilder.empty();
    }

    // MAP ENTRY

    @NotNull
    public static TooltipBuilder getStatsEntryTooltip(IServerUtils utils, Map.Entry<Stat<?>, MinMaxBounds.Ints> entry) {
        Stat<?> stat = entry.getKey();
        MinMaxBounds.Ints ints = entry.getValue();
        Object value = stat.getValue();

        if (value instanceof Item item) {
            TooltipBuilder itemTooltip = utils.getValueTooltip(utils, item);

            itemTooltip.add(TooltipBuilder.number(getRange(ints)).rawKey(TooltipBuilder.translate(stat.getType().getTranslationKey())).build());
            return itemTooltip.key(Lang.Value.ITEM);
        } else if (value instanceof Block block) {
            TooltipBuilder blockTooltip = utils.getValueTooltip(utils, block);

            blockTooltip.add(TooltipBuilder.number(getRange(ints)).rawKey(TooltipBuilder.translate(stat.getType().getTranslationKey())).build());
            return blockTooltip.key(Lang.Value.BLOCK);
        } else if (value instanceof EntityType<?> entityType) {
            TooltipBuilder entityTooltip = utils.getValueTooltip(utils, entityType);

            entityTooltip.add(TooltipBuilder.number(getRange(ints)).rawKey(TooltipBuilder.translate(stat.getType().getTranslationKey())).build());
            return entityTooltip.key(Lang.Value.ENTITY_TYPE);
        } else if (value instanceof ResourceLocation resourceLocation) {
            TooltipBuilder locationTooltip = utils.getValueTooltip(utils, resourceLocation);

            locationTooltip.add(TooltipBuilder.number(getRange(ints)).rawKey(TooltipBuilder.translate(getTranslationKey(resourceLocation))).build());
            return locationTooltip.key(Lang.Value.ID);
        }

        return TooltipBuilder.empty();
    }

    @NotNull
    public static TooltipBuilder getRecipeEntryTooltip(IServerUtils ignoredUtils, Map.Entry<ResourceLocation, Boolean> entry) {
        return TooltipBuilder.keyValue(entry.getKey().toString(), entry.getValue());
    }

    @NotNull
    public static TooltipBuilder getCriterionEntryTooltip(IServerUtils ignoredUtils, Map.Entry<String, Boolean> entry) {
        return TooltipBuilder.keyValue(entry.getKey(), entry.getValue());
    }

    @NotNull
    public static TooltipBuilder getIntRangeEntryTooltip(IServerUtils utils, Map.Entry<String, IntRange> entry) {
        return utils.getValueTooltip(utils, entry.getKey())
                .add(utils.getValueTooltip(utils, entry.getValue()).build(Lang.Value.LIMIT));
    }

    @NotNull
    public static TooltipBuilder getMobEffectPredicateEntryTooltip(IServerUtils utils, Map.Entry<MobEffect, MobEffectsPredicate.MobEffectInstancePredicate> entry) {
        return utils.getValueTooltip(utils, entry.getKey())
                .add(utils.getValueTooltip(utils, entry.getValue().amplifier).build(Lang.Value.AMPLIFIER))
                .add(utils.getValueTooltip(utils, entry.getValue().duration).build(Lang.Value.DURATION))
                .add(utils.getValueTooltip(utils, entry.getValue().ambient).build(Lang.Value.IS_AMBIENT))
                .add(utils.getValueTooltip(utils, entry.getValue().visible).build(Lang.Value.IS_VISIBLE));
    }

    @NotNull
    public static TooltipBuilder getEnchantmentLevelsEntryTooltip(IServerUtils utils, Map.Entry<Enchantment, NumberProvider> entry) {
        return utils.getValueTooltip(utils, entry.getKey())
                .add(TooltipUtils.getIntNumberTooltip(utils, entry.getValue()).build(Lang.Value.LEVELS));
    }

    @NotNull
    public static TooltipBuilder getMobEffectDurationEntryTooltip(IServerUtils utils, Map.Entry<MobEffect, NumberProvider> entry) {
        return utils.getValueTooltip(utils, entry.getKey())
                .add(TooltipUtils.getIntNumberTooltip(utils, entry.getValue()).build(Lang.Value.DURATION));
    }

    @NotNull
    public static TooltipBuilder getAdvancementEntryTooltip(IServerUtils utils, Map.Entry<ResourceLocation, PlayerPredicate.AdvancementPredicate> entry) {
        return utils.getValueTooltip(utils, entry.getKey())
                .add(utils.getValueTooltip(utils, entry.getValue()));
    }

    @NotNull
    public static NumberExpr getRange(MinMaxBounds.Doubles doubles) {
        Double min = doubles.getMin();
        Double max = doubles.getMax();

        return NumberExpr.range(min != null ? NumberExpr.constant(min) : null, max != null ? NumberExpr.constant(max) : null, min != null, max != null);
    }

    @NotNull
    public static NumberExpr getRange(MinMaxBounds.Ints ints) {
        Integer min = ints.getMin();
        Integer max = ints.getMax();

        return NumberExpr.range(min != null ? NumberExpr.constant(min) : null, max != null ? NumberExpr.constant(max) : null, min != null, max != null);
    }

    @NotNull
    public static NumberExpr getRange(IServerUtils utils, IntRange range, List<TooltipNode> conditions) {
        NumberExpr min = range.min != null ? utils.convertIntNumber(utils, range.min, conditions) : null;
        NumberExpr max = range.max != null ? utils.convertIntNumber(utils, range.max, conditions) : null;

        return NumberExpr.range(min, max, min != null, max != null);
    }

    @NotNull
    private static String getTranslationKey(ResourceLocation location) {
        return "stat." + location.toString().replace(':', '.');
    }
}
