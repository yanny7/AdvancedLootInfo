package com.yanny.ali.plugin.server;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.language.Lang;
import net.minecraft.advancements.predicates.BlockPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.predicates.*;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import static com.yanny.ali.plugin.server.GenericTooltipUtils.getMapTooltip;

public class ConditionTooltipUtils {

    @NotNull
    public static TooltipBuilder getAllOfTooltip(IServerUtils utils, AllOfCondition cond) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, cond.terms)), Lang.Conditions.ALL_OF);
    }

    @NotNull
    public static TooltipBuilder getAnyOfTooltip(IServerUtils utils, AnyOfCondition cond) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, cond.terms)), Lang.Conditions.ANY_OF);
    }

    @NotNull
    public static TooltipBuilder getDamageSourcePropertiesTooltip(IServerUtils utils, DamageSourceCondition cond) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, cond.predicate())), Lang.Conditions.DAMAGE_SOURCE_PROPERTIES);
    }

    @NotNull
    public static TooltipBuilder getEnchantActiveCheckTooltip(IServerUtils utils, EnchantmentActiveCheck cond) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, cond.active()).build(Lang.Value.ACTIVE)), Lang.Conditions.ENCHANTMENT_ACTIVE_CHECK);
    }

    @NotNull
    public static TooltipBuilder getEntityPropertiesTooltip(IServerUtils utils, LootItemEntityPropertyCondition cond) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, cond.entityTarget()).build(Lang.Value.TARGET));
            b.add(utils.getValueTooltip(utils, cond.predicate()).build(Lang.Branch.PREDICATE));
        }, Lang.Conditions.ENTITY_PROPERTIES);
    }

    @NotNull
    public static TooltipBuilder getEntityScoresTooltip(IServerUtils utils, EntityHasScoreCondition cond) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, cond.entityTarget()).build(Lang.Value.TARGET));
            b.add(getMapTooltip(utils, cond.scores(), Comparator.naturalOrder(), GenericTooltipUtils::getIntRangeEntryTooltip).build(Lang.Branch.SCORES));
        }, Lang.Conditions.ENTITY_SCORES);
    }

    @NotNull
    public static TooltipBuilder getInvertedTooltip(IServerUtils utils, InvertedLootItemCondition cond) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, cond.term())), Lang.Conditions.INVERTED);
    }

    @NotNull
    public static TooltipBuilder getKilledByPlayerTooltip(IServerUtils ignoredUtils, LootItemKilledByPlayerCondition ignoredCond) {
        return TooltipBuilder.array(TooltipBuilder::showEmpty, Lang.Conditions.KILLED_BY_PLAYER);
    }

    @NotNull
    public static TooltipBuilder getLocationCheckTooltip(IServerUtils utils, LocationCheck cond) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, cond.predicate()).build(Lang.Branch.LOCATION));

            if (!cond.offset().equals(BlockPos.ZERO)) {
                b.add(utils.getValueTooltip(utils, new BlockPos(cond.offset().getX(), cond.offset().getY(), cond.offset().getZ())).build(Lang.Multi.OFFSET));
            }
        }, Lang.Conditions.LOCATION_CHECK);
    }

    @NotNull
    public static TooltipBuilder getMatchBlockTooltip(IServerUtils utils, MatchBlock cond) {
        BlockPredicate predicate = cond.predicate();
        boolean hasProperties = predicate.properties().filter((p) -> !p.properties().isEmpty()).isPresent();
        Optional<Block> block = predicate.blocks().flatMap((h) -> h.unwrap().right()).filter((l) -> l.size() == 1).map((l) -> l.getFirst().value());
        boolean isOwnBlock = hasProperties && block.filter(utils::isCurrentBlock).isPresent();
        BlockPredicate shown = isOwnBlock ? new BlockPredicate(Optional.empty(), predicate.properties(), predicate.nbt(), predicate.components()) : predicate;

        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, shown)), Lang.Conditions.MATCH_BLOCK);
    }

    @NotNull
    public static TooltipBuilder getMatchToolTooltip(IServerUtils utils, MatchTool cond) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, cond.predicate())), Lang.Conditions.MATCH_TOOL);
    }

    @NotNull
    public static TooltipBuilder getRandomChanceTooltip(IServerUtils utils, LootItemRandomChanceCondition cond) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, cond.chance()).build(Lang.Value.CHANCE)), Lang.Conditions.RANDOM_CHANCE)
                .isAdvancedTooltip();
    }

    @NotNull
    public static TooltipBuilder getRandomChanceWithEnchantedBonusTooltip(IServerUtils utils, LootItemRandomChanceWithEnchantedBonusCondition cond) {
        return TooltipBuilder.array((b) -> b.add(TooltipBuilder.number(TooltipUtils.getEnchantedBonusChance(utils, cond)).build(Lang.Value.CHANCE)),
                Lang.Conditions.RANDOM_CHANCE_WITH_ENCHANTED_BONUS).isAdvancedTooltip();
    }

    @NotNull
    public static TooltipBuilder getSurvivesExplosionTooltip(IServerUtils ignoredUtils, ExplosionCondition ignoredCond) {
        return TooltipBuilder.array(TooltipBuilder::showEmpty, Lang.Conditions.SURVIVES_EXPLOSION);
    }

    @NotNull
    public static TooltipBuilder getTableBonusTooltip(IServerUtils utils, BonusLevelTableCondition cond) {
        List<NumberExpr> values = new ArrayList<>();

        for (float value : cond.values()) {
            values.add(NumberExpr.constant(value));
        }

        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, cond.enchantment()).build(Lang.Value.ENCHANTMENT));

            if (!values.isEmpty()) {
                b.add(TooltipBuilder.percent(NumberExpr.lookup(TooltipUtils.level(cond.enchantment()), values, null)).build(Lang.Value.VALUES));
            }
        }, Lang.Conditions.TABLE_BONUS).isAdvancedTooltip();
    }

    @NotNull
    public static TooltipBuilder getTimeCheckTooltip(IServerUtils utils, TimeCheck cond) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, cond.clock()).build(Lang.Value.CLOCK));
            b.add(utils.getValueTooltip(utils, cond.period()).build(Lang.Value.PERIOD));
            b.add(utils.getValueTooltip(utils, cond.value()).build(Lang.Value.VALUE));
        }, Lang.Conditions.TIME_CHECK);
    }

    @NotNull
    public static TooltipBuilder getIntValueCheckTooltip(IServerUtils utils, IntValueCheck cond) {
        return TooltipBuilder.array((b) -> {
            b.add(TooltipUtils.getIntNumberTooltip(utils, cond.value()).build(Lang.Value.VALUE));
            b.add(utils.getValueTooltip(utils, cond.range()).build(Lang.Value.RANGE));
        }, Lang.Conditions.INT_VALUE_CHECK);
    }

    @NotNull
    public static TooltipBuilder getFloatValueCheckTooltip(IServerUtils utils, FloatValueCheck cond) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, cond.value()).build(Lang.Value.VALUE));
            b.add(utils.getValueTooltip(utils, cond.range()).build(Lang.Value.RANGE));
        }, Lang.Conditions.FLOAT_VALUE_CHECK);
    }

    @NotNull
    public static TooltipBuilder getWeatherCheckTooltip(IServerUtils utils, WeatherCheck cond) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, cond.isRaining()).build(Lang.Value.IS_RAINING));
            b.add(utils.getValueTooltip(utils, cond.isThundering()).build(Lang.Value.IS_THUNDERING));
        }, Lang.Conditions.WEATHER_CHECK);
    }

    @NotNull
    public static TooltipBuilder getEnvironmentAttributeCheckTooltip(IServerUtils utils, EnvironmentAttributeCheck<?> cond) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, cond.attribute()).build(Lang.Value.ATTRIBUTE));
            b.add(utils.getValueTooltip(utils, cond.value()).build(Lang.Value.VALUE));
        }, Lang.Conditions.ENVIRONMENT_ATTRIBUTE_CHECK);
    }
}
