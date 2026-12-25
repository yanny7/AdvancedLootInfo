package com.yanny.ali.plugin.server;

import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.language.Lang;
import net.minecraft.advancements.critereon.*;
import org.jetbrains.annotations.NotNull;

public class ItemSubPredicateTooltipUtils {
    @NotNull
    public static TooltipBuilder getItemDamagePredicateTooltip(IServerUtils utils, ItemDamagePredicate predicate) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, predicate.damage()).build(Lang.Value.DAMAGE));
            b.add(utils.getValueTooltip(utils, predicate.durability()).build(Lang.Value.DURABILITY));
            b.mergeable();
        }, Lang.ItemSubPredicates.DAMAGE);
    }

    @NotNull
    public static TooltipBuilder getItemEnchantmentsPredicateTooltip(IServerUtils utils, ItemEnchantmentsPredicate.Enchantments predicate) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, predicate.enchantments)).mergeable(), Lang.ItemSubPredicates.ENCHANTMENTS);
    }

    @NotNull
    public static TooltipBuilder getItemStoredEnchantmentsPredicateTooltip(IServerUtils utils, ItemEnchantmentsPredicate.StoredEnchantments predicate) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, predicate.enchantments)).mergeable(), Lang.ItemSubPredicates.STORED_ENCHANTMENTS);
    }

    @NotNull
    public static TooltipBuilder getItemPotionsPredicateTooltip(IServerUtils utils, ItemPotionsPredicate predicate) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, predicate.potions())).mergeable(), Lang.ItemSubPredicates.POTIONS);
    }

    @NotNull
    public static TooltipBuilder getItemCustomDataPredicateTooltip(IServerUtils utils, ItemCustomDataPredicate predicate) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, predicate.value()).build(Lang.Value.NBT)).mergeable(), Lang.ItemSubPredicates.CUSTOM_DATA);
    }

    @NotNull
    public static TooltipBuilder getItemContainerPredicateTooltip(IServerUtils utils, ItemContainerPredicate predicate) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, predicate.items()).build(Lang.Branch.ITEMS)).mergeable(), Lang.ItemSubPredicates.CONTAINER);
    }

    @NotNull
    public static TooltipBuilder getItemBundlePredicateTooltip(IServerUtils utils, ItemBundlePredicate predicate) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, predicate.items())).mergeable(), Lang.ItemSubPredicates.BUNDLE);
    }

    @NotNull
    public static TooltipBuilder getItemFireworkExplosionPredicateTooltip(IServerUtils utils, ItemFireworkExplosionPredicate predicate) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, predicate.predicate())).mergeable(), Lang.ItemSubPredicates.FIREWORK_EXPLOSION);
    }

    @NotNull
    public static TooltipBuilder getItemFireworksPredicateTooltip(IServerUtils utils, ItemFireworksPredicate predicate) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, predicate.explosions()).build(Lang.Branch.EXPLOSIONS));
            b.add(utils.getValueTooltip(utils, predicate.flightDuration()).build(Lang.Value.FLIGHT_DURATION));
            b.mergeable();
        }, Lang.ItemSubPredicates.FIREWORKS);
    }

    @NotNull
    public static TooltipBuilder getItemWritableBookPredicateTooltip(IServerUtils utils, ItemWritableBookPredicate predicate) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, predicate.pages())).mergeable(), Lang.ItemSubPredicates.WRITABLE_BOOK);
    }

    @NotNull
    public static TooltipBuilder getItemWrittenBookPredicateTooltip(IServerUtils utils, ItemWrittenBookPredicate predicate) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, predicate.pages()).build(Lang.Branch.PAGES));
            b.add(utils.getValueTooltip(utils, predicate.author()).build(Lang.Value.AUTHOR));
            b.add(utils.getValueTooltip(utils, predicate.title()).build(Lang.Value.TITLE));
            b.add(utils.getValueTooltip(utils, predicate.generation()).build(Lang.Value.GENERATION));
            b.add(utils.getValueTooltip(utils, predicate.resolved()).build(Lang.Value.RESOLVED));
            b.mergeable();
        }, Lang.ItemSubPredicates.WRITTEN_BOOK);
    }

    @NotNull
    public static TooltipBuilder getItemAttributeModifiersPredicateTooltip(IServerUtils utils, ItemAttributeModifiersPredicate predicate) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, predicate.modifiers())).mergeable(), Lang.ItemSubPredicates.ATTRIBUTE_MODIFIERS);
    }

    @NotNull
    public static TooltipBuilder getItemTrimPredicateTooltip(IServerUtils utils, ItemTrimPredicate predicate) {
        return TooltipBuilder.array((b) -> {
            b.add(utils.getValueTooltip(utils, predicate.material()).build(Lang.Branch.MATERIALS));
            b.add(utils.getValueTooltip(utils, predicate.pattern()).build(Lang.Branch.PATTERNS));
            b.mergeable();
        }, Lang.ItemSubPredicates.TRIM);
    }

    @NotNull
    public static TooltipBuilder getItemJukeboxPlayableTooltip(IServerUtils utils, ItemJukeboxPlayablePredicate predicate) {
        return TooltipBuilder.array((b) -> b.add(utils.getValueTooltip(utils, predicate.song()).build(Lang.Branch.SONGS)).mergeable(), Lang.ItemSubPredicates.JUKEBOX_PLAYABLE);
    }
}
