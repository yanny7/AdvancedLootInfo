package com.yanny.ali.plugin;

import com.mojang.datafixers.util.Pair;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.api.NumberFunctions;
import com.yanny.aci.api.NumberText;
import com.yanny.aci.language.CoreLang;
import com.yanny.aci.tooltip.CommonNumberProviders;
import com.yanny.aci.tooltip.CommonValueTooltip;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.Utils;
import com.yanny.ali.api.*;
import com.yanny.ali.datagen.LanguageHolder;
import com.yanny.ali.plugin.client.widget.*;
import com.yanny.ali.plugin.client.widget.trades.ItemListingWidget;
import com.yanny.ali.plugin.client.widget.trades.SubTradesWidget;
import com.yanny.ali.plugin.client.widget.trades.TradeLevelWidget;
import com.yanny.ali.plugin.client.widget.trades.TradeWidget;
import com.yanny.ali.plugin.common.chance.ChanceEvaluator;
import com.yanny.ali.plugin.common.EntityUtils;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.ScanCache;
import com.yanny.ali.plugin.common.nodes.*;
import com.yanny.ali.plugin.common.trades.*;
import com.yanny.ali.plugin.glm.GlobalLootModifierUtils;
import com.yanny.ali.plugin.server.*;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.advancements.critereon.*;
import net.minecraft.commands.arguments.NbtPathArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.animal.CatVariant;
import net.minecraft.world.entity.animal.FrogVariant;
import net.minecraft.world.entity.animal.WolfVariant;
import net.minecraft.world.entity.decoration.PaintingVariant;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Instrument;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.JukeboxSong;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.armortrim.TrimMaterial;
import net.minecraft.world.item.armortrim.TrimPattern;
import net.minecraft.world.item.component.*;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.LevelBasedValue;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BannerPattern;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.level.block.entity.BeehiveBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.saveddata.maps.MapDecorationType;
import net.minecraft.world.level.storage.loot.ContainerComponentManipulator;
import net.minecraft.world.level.storage.loot.IntRange;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.entries.*;
import net.minecraft.world.level.storage.loot.functions.*;
import net.minecraft.world.level.storage.loot.predicates.*;
import net.minecraft.world.level.storage.loot.providers.nbt.LootNbtProviderType;
import net.minecraft.world.level.storage.loot.providers.number.*;
import net.minecraft.world.level.storage.loot.providers.score.ContextScoreboardNameProvider;
import net.minecraft.world.level.storage.loot.providers.score.FixedScoreboardNameProvider;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;

@AliEntrypoint
public class Plugin implements IPlugin {
    @NotNull
    @Override
    public String getModId() {
        return "ali";
    }

    @Override
    public void registerCommon(ICommonRegistry registry) {
        LanguageHolder.TRANSLATION_MAP.keySet().forEach(registry::registerTranslationKey);
        registry.registerEntityVariants(EntityType.SHEEP, EntityUtils::getSheepVariants);
    }

    @Override
    public void registerClient(IClientRegistry registry) {
        registry.registerWidget(LootTableNode.ID, LootTableWidget::new);
        registry.registerWidget(EntityLootTableNode.ID, LootTableWidget::new);
        registry.registerWidget(LootPoolNode.ID, LootPoolWidget::new);
        registry.registerWidget(ItemNode.ID, ItemWidget::new);
        registry.registerWidget(EmptyNode.ID, EmptyWidget::new);
        registry.registerWidget(ReferenceNode.ID, ReferenceWidget::new);
        registry.registerWidget(DynamicNode.ID, DynamicWidget::new);
        registry.registerWidget(AlternativesNode.ID, AlternativesWidget::new);
        registry.registerWidget(SequenceNode.ID, SequentialWidget::new);
        registry.registerWidget(GroupNode.ID, GroupWidget::new);
        registry.registerWidget(ModifiedNode.ID, ModifiedWidget::new);
        registry.registerWidget(GlobalLootModifierNode.ID, GlobalLootModifierWidget::new);
        registry.registerWidget(MissingNode.ID, MissingWidget::new);
        registry.registerWidget(MissingReferenceNode.ID, MissingWidget::new);

        registry.registerWidget(TradeNode.ID, TradeWidget::new);
        registry.registerWidget(TradeLevelNode.ID, TradeLevelWidget::new);
        registry.registerWidget(SubTradesNode.ID, SubTradesWidget::new);
        registry.registerWidget(TradeGroupNode.ID, SubTradesWidget::new);
        registry.registerWidget(ItemsToItemsNode.ID, ItemListingWidget::new);

        registry.registerDataNode(LootTableNode.ID, LootTableNode::new);
        registry.registerDataNode(EntityLootTableNode.ID, EntityLootTableNode::new);
        registry.registerDataNode(LootPoolNode.ID, LootPoolNode::new);
        registry.registerDataNode(ItemNode.ID, ItemNode::new);
        registry.registerDataNode(AlternativesNode.ID, AlternativesNode::new);
        registry.registerDataNode(SequenceNode.ID, SequenceNode::new);
        registry.registerDataNode(GroupNode.ID, GroupNode::new);
        registry.registerDataNode(EmptyNode.ID, EmptyNode::new);
        registry.registerDataNode(DynamicNode.ID, DynamicNode::new);
        registry.registerDataNode(ReferenceNode.ID, ReferenceNode::new);
        registry.registerDataNode(ModifiedNode.ID, ModifiedNode::new);
        registry.registerDataNode(GlobalLootModifierNode.ID, GlobalLootModifierNode::new);
        registry.registerDataNode(MissingNode.ID, MissingNode::new);
        registry.registerDataNode(MissingReferenceNode.ID, MissingReferenceNode::new);

        registry.registerDataNode(TradeNode.ID, TradeNode::new);
        registry.registerDataNode(TradeLevelNode.ID, TradeLevelNode::new);
        registry.registerDataNode(SubTradesNode.ID, SubTradesNode::new);
        registry.registerDataNode(TradeGroupNode.ID, TradeGroupNode::new);
        registry.registerDataNode(ItemsToItemsNode.ID, ItemsToItemsNode::new);
    }

    @Override
    public void registerServer(IServerRegistry registry) {
        new CommonValueTooltip<IServerUtils, IServerRegistry>().registerAll(registry);
        new CommonNumberProviders<IServerUtils, IServerRegistry>().registerAll(registry);

        EnumTypes.TRANSLATED_ENUMS.forEach((type, owner) -> registry.registerEnumTranslation(type, Utils.MOD_ID, owner));

        registry.registerCacheCleaner(GlobalLootModifierUtils::clearCaches);
        registry.registerCacheCleaner(TooltipUtils::clearCaches);
        registry.registerCacheCleaner(ChanceEvaluator::clearCaches);
        registry.registerCacheCleaner(ScanCache::clear);

        registry.registerNumberProvider(ConstantValue.class, Plugin::convertConstant);
        registry.registerNumberProvider(UniformGenerator.class, Plugin::convertUniform, Plugin::convertIntUniform);
        registry.registerNumberProvider(BinomialDistributionGenerator.class, Plugin::convertBinomial, Plugin::convertBinomial);
        registry.registerNumberProvider(ScoreboardValue.class, Plugin::convertScore, Plugin::convertIntScore);
        registry.registerNumberProvider(StorageValue.class, Plugin::convertStorage, Plugin::convertIntStorage);
        registry.registerNumberProvider(EnchantmentLevelProvider.class, Plugin::convertEnchantmentLevel);

        registry.registerLevelBasedValue(LevelBasedValue.Constant.class, Plugin::convertLevelConstant);
        registry.registerLevelBasedValue(LevelBasedValue.Linear.class, Plugin::convertLevelLinear);
        registry.registerLevelBasedValue(LevelBasedValue.LevelsSquared.class, Plugin::convertLevelsSquared);
        registry.registerLevelBasedValue(LevelBasedValue.Fraction.class, Plugin::convertLevelFraction);
        registry.registerLevelBasedValue(LevelBasedValue.Clamped.class, Plugin::convertLevelClamped);
        registry.registerLevelBasedValue(LevelBasedValue.Lookup.class, Plugin::convertLevelLookup);

        registry.registerEntryExpander(LootItem.class, NodeUtils::getItemModel);
        registry.registerEntryExpander(TagEntry.class, NodeUtils::getTagModel);
        registry.registerEntryExpander(AlternativesEntry.class, NodeUtils::getAlternativesModel);
        registry.registerEntryExpander(SequentialEntry.class, NodeUtils::getSequenceModel);
        registry.registerEntryExpander(EntryGroup.class, NodeUtils::getGroupModel);
        registry.registerEntryExpander(EmptyLootItem.class, NodeUtils::getEmptyModel);
        registry.registerEntryExpander(DynamicLoot.class, NodeUtils::getDynamicModel);
        registry.registerEntryExpander(NestedLootTable.class, NodeUtils::getReferenceModel);

        registry.registerEntryTooltip(LootItem.class, EntryTooltipUtils::getItemTooltip);
        registry.registerEntryTooltip(TagEntry.class, EntryTooltipUtils::getTagTooltip);
        registry.registerEntryTooltip(AlternativesEntry.class, EntryTooltipUtils::getAlternativesTooltip);
        registry.registerEntryTooltip(EntryGroup.class, EntryTooltipUtils::getGroupTooltip);
        registry.registerEntryTooltip(SequentialEntry.class, EntryTooltipUtils::getSequentialTooltip);
        registry.registerEntryTooltip(EmptyLootItem.class, EntryTooltipUtils::getEmptyTooltip);
        registry.registerEntryTooltip(DynamicLoot.class, EntryTooltipUtils::getDynamicTooltip);
        registry.registerEntryTooltip(NestedLootTable.class, EntryTooltipUtils::getReferenceTooltip);

        registry.registerPageResolver(LootItemBlockStatePropertyCondition.class, GlobalLootModifierUtils::testBlockStateProperty);
        registry.registerPageResolver(LootItemEntityPropertyCondition.class, GlobalLootModifierUtils::testEntityProperty);
        registry.registerPageResolver(DamageSourceCondition.class, GlobalLootModifierUtils::testDamageSource);

        registry.registerConditionTooltip(AllOfCondition.class, ConditionTooltipUtils::getAllOfTooltip);
        registry.registerConditionTooltip(AnyOfCondition.class, ConditionTooltipUtils::getAnyOfTooltip);
        registry.registerConditionTooltip(LootItemBlockStatePropertyCondition.class, ConditionTooltipUtils::getBlockStatePropertyTooltip);
        registry.registerConditionTooltip(DamageSourceCondition.class, ConditionTooltipUtils::getDamageSourcePropertiesTooltip);
        registry.registerConditionTooltip(EnchantmentActiveCheck.class, ConditionTooltipUtils::getEnchantActiveCheckTooltip);
        registry.registerConditionTooltip(LootItemEntityPropertyCondition.class, ConditionTooltipUtils::getEntityPropertiesTooltip);
        registry.registerConditionTooltip(EntityHasScoreCondition.class, ConditionTooltipUtils::getEntityScoresTooltip);
        registry.registerConditionTooltip(InvertedLootItemCondition.class, ConditionTooltipUtils::getInvertedTooltip);
        registry.registerConditionTooltip(LootItemKilledByPlayerCondition.class, ConditionTooltipUtils::getKilledByPlayerTooltip);
        registry.registerConditionTooltip(LocationCheck.class, ConditionTooltipUtils::getLocationCheckTooltip);
        registry.registerConditionTooltip(MatchTool.class, ConditionTooltipUtils::getMatchToolTooltip);
        registry.registerConditionTooltip(LootItemRandomChanceCondition.class, ConditionTooltipUtils::getRandomChanceTooltip);
        registry.registerConditionTooltip(LootItemRandomChanceWithEnchantedBonusCondition.class, ConditionTooltipUtils::getRandomChanceWithEnchantedBonusTooltip);
        registry.registerConditionTooltip(ConditionReference.class, ConditionTooltipUtils::getReferenceTooltip);
        registry.registerConditionTooltip(ExplosionCondition.class, ConditionTooltipUtils::getSurvivesExplosionTooltip);
        registry.registerConditionTooltip(BonusLevelTableCondition.class, ConditionTooltipUtils::getTableBonusTooltip);
        registry.registerConditionTooltip(TimeCheck.class, ConditionTooltipUtils::getTimeCheckTooltip);
        registry.registerConditionTooltip(ValueCheckCondition.class, ConditionTooltipUtils::getValueCheckTooltip);
        registry.registerConditionTooltip(WeatherCheck.class, ConditionTooltipUtils::getWeatherCheckTooltip);

        registry.registerFunctionTooltip(ApplyBonusCount.class, FunctionTooltipUtils::getApplyBonusTooltip);
        registry.registerFunctionTooltip(CopyNameFunction.class, FunctionTooltipUtils::getCopyNameTooltip);
        registry.registerFunctionTooltip(CopyCustomDataFunction.class, FunctionTooltipUtils::getCopyCustomDataTooltip);
        registry.registerFunctionTooltip(CopyBlockState.class, FunctionTooltipUtils::getCopyStateTooltip);
        registry.registerFunctionTooltip(EnchantRandomlyFunction.class, FunctionTooltipUtils::getEnchantRandomlyTooltip);
        registry.registerFunctionTooltip(EnchantWithLevelsFunction.class, FunctionTooltipUtils::getEnchantWithLevelsTooltip);
        registry.registerFunctionTooltip(ExplorationMapFunction.class, FunctionTooltipUtils::getExplorationMapTooltip);
        registry.registerFunctionTooltip(ApplyExplosionDecay.class, FunctionTooltipUtils::getExplosionDecayTooltip);
        registry.registerFunctionTooltip(FillPlayerHead.class, FunctionTooltipUtils::getFillPlayerHeadTooltip);
        registry.registerFunctionTooltip(SmeltItemFunction.class, FunctionTooltipUtils::getFurnaceSmeltTooltip);
        registry.registerFunctionTooltip(LimitCount.class, FunctionTooltipUtils::getLimitCountTooltip);
        registry.registerFunctionTooltip(EnchantedCountIncreaseFunction.class, FunctionTooltipUtils::getEnchantedCountIncreaseTooltip);
        registry.registerFunctionTooltip(FunctionReference.class, FunctionTooltipUtils::getReferenceTooltip);
        registry.registerFunctionTooltip(SequenceFunction.class, FunctionTooltipUtils::getSequenceTooltip);
        registry.registerFunctionTooltip(SetAttributesFunction.class, FunctionTooltipUtils::getSetAttributesTooltip);
        registry.registerFunctionTooltip(SetBannerPatternFunction.class, FunctionTooltipUtils::getSetBannerPatternTooltip);
        registry.registerFunctionTooltip(SetContainerContents.class, FunctionTooltipUtils::getSetContentsTooltip);
        registry.registerFunctionTooltip(SetItemCountFunction.class, FunctionTooltipUtils::getSetCountTooltip);
        registry.registerFunctionTooltip(SetItemDamageFunction.class, FunctionTooltipUtils::getSetDamageTooltip);
        registry.registerFunctionTooltip(SetEnchantmentsFunction.class, FunctionTooltipUtils::getSetEnchantmentsTooltip);
        registry.registerFunctionTooltip(SetInstrumentFunction.class, FunctionTooltipUtils::getSetInstrumentTooltip);
        registry.registerFunctionTooltip(SetContainerLootTable.class, FunctionTooltipUtils::getSetLootTableTooltip);
        registry.registerFunctionTooltip(SetLoreFunction.class, FunctionTooltipUtils::getSetLoreTooltip);
        registry.registerFunctionTooltip(SetNameFunction.class, FunctionTooltipUtils::getSetNameTooltip);
        registry.registerFunctionTooltip(SetCustomDataFunction.class, FunctionTooltipUtils::getSetCustomDataTooltip);
        registry.registerFunctionTooltip(SetPotionFunction.class, FunctionTooltipUtils::getSetPotionTooltip);
        registry.registerFunctionTooltip(SetStewEffectFunction.class, FunctionTooltipUtils::getSetStewEffectTooltip);
        registry.registerFunctionTooltip(SetItemFunction.class, FunctionTooltipUtils::getSetItemTooltip);
        registry.registerFunctionTooltip(SetComponentsFunction.class, FunctionTooltipUtils::getSetComponentsTooltip);
        registry.registerFunctionTooltip(ModifyContainerContents.class, FunctionTooltipUtils::getModifyContentsTooltip);
        registry.registerFunctionTooltip(FilteredFunction.class, FunctionTooltipUtils::getFilteredTooltip);
        registry.registerFunctionTooltip(CopyComponentsFunction.class, FunctionTooltipUtils::getCopyComponentsTooltip);
        registry.registerFunctionTooltip(SetFireworksFunction.class, FunctionTooltipUtils::getSetFireworksTooltip);
        registry.registerFunctionTooltip(SetFireworkExplosionFunction.class, FunctionTooltipUtils::getSetFireworkExplosionTooltip);
        registry.registerFunctionTooltip(SetBookCoverFunction.class, FunctionTooltipUtils::getSetBookCoverTooltip);
        registry.registerFunctionTooltip(SetWrittenBookPagesFunction.class, FunctionTooltipUtils::getSetWrittenBookPagesTooltip);
        registry.registerFunctionTooltip(SetWritableBookPagesFunction.class, FunctionTooltipUtils::getSetWritableBookPagesTooltip);
        registry.registerFunctionTooltip(ToggleTooltips.class, FunctionTooltipUtils::getToggleTooltipsTooltip);
        registry.registerFunctionTooltip(SetOminousBottleAmplifierFunction.class, FunctionTooltipUtils::getSetOminousBottleAmplifierTooltip);
        registry.registerFunctionTooltip(SetCustomModelDataFunction.class, FunctionTooltipUtils::getSetCustomModelDataTooltip);

        registry.registerItemSubPredicateTooltip(ItemDamagePredicate.class, ItemSubPredicateTooltipUtils::getItemDamagePredicateTooltip);
        registry.registerItemSubPredicateTooltip(ItemEnchantmentsPredicate.Enchantments.class, ItemSubPredicateTooltipUtils::getItemEnchantmentsPredicateTooltip);
        registry.registerItemSubPredicateTooltip(ItemEnchantmentsPredicate.StoredEnchantments.class, ItemSubPredicateTooltipUtils::getItemStoredEnchantmentsPredicateTooltip);
        registry.registerItemSubPredicateTooltip(ItemPotionsPredicate.class, ItemSubPredicateTooltipUtils::getItemPotionsPredicateTooltip);
        registry.registerItemSubPredicateTooltip(ItemCustomDataPredicate.class, ItemSubPredicateTooltipUtils::getItemCustomDataPredicateTooltip);
        registry.registerItemSubPredicateTooltip(ItemContainerPredicate.class, ItemSubPredicateTooltipUtils::getItemContainerPredicateTooltip);
        registry.registerItemSubPredicateTooltip(ItemBundlePredicate.class, ItemSubPredicateTooltipUtils::getItemBundlePredicateTooltip);
        registry.registerItemSubPredicateTooltip(ItemFireworkExplosionPredicate.class, ItemSubPredicateTooltipUtils::getItemFireworkExplosionPredicateTooltip);
        registry.registerItemSubPredicateTooltip(ItemFireworksPredicate.class, ItemSubPredicateTooltipUtils::getItemFireworksPredicateTooltip);
        registry.registerItemSubPredicateTooltip(ItemWritableBookPredicate.class, ItemSubPredicateTooltipUtils::getItemWritableBookPredicateTooltip);
        registry.registerItemSubPredicateTooltip(ItemWrittenBookPredicate.class, ItemSubPredicateTooltipUtils::getItemWrittenBookPredicateTooltip);
        registry.registerItemSubPredicateTooltip(ItemAttributeModifiersPredicate.class, ItemSubPredicateTooltipUtils::getItemAttributeModifiersPredicateTooltip);
        registry.registerItemSubPredicateTooltip(ItemTrimPredicate.class, ItemSubPredicateTooltipUtils::getItemTrimPredicateTooltip);
        registry.registerItemSubPredicateTooltip(ItemJukeboxPlayablePredicate.class, ItemSubPredicateTooltipUtils::getItemJukeboxPlayableTooltip);

        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.LIGHTNING, EntitySubPredicateTooltipUtils::getLightningBoltPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.FISHING_HOOK, EntitySubPredicateTooltipUtils::getFishingHookPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.PLAYER, EntitySubPredicateTooltipUtils::getPlayerPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.SLIME, EntitySubPredicateTooltipUtils::getSlimePredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.RAIDER, EntitySubPredicateTooltipUtils::getRaiderPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.AXOLOTL.codec, EntitySubPredicateTooltipUtils::getVariantPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.BOAT.codec, EntitySubPredicateTooltipUtils::getVariantPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.FOX.codec, EntitySubPredicateTooltipUtils::getVariantPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.MOOSHROOM.codec, EntitySubPredicateTooltipUtils::getVariantPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.RABBIT.codec, EntitySubPredicateTooltipUtils::getVariantPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.HORSE.codec, EntitySubPredicateTooltipUtils::getVariantPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.LLAMA.codec, EntitySubPredicateTooltipUtils::getVariantPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.VILLAGER.codec, EntitySubPredicateTooltipUtils::getVariantPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.PARROT.codec, EntitySubPredicateTooltipUtils::getVariantPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.TROPICAL_FISH.codec, EntitySubPredicateTooltipUtils::getVariantPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.PAINTING.codec, EntitySubPredicateTooltipUtils::getHolderVariantPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.CAT.codec, EntitySubPredicateTooltipUtils::getHolderVariantPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.FROG.codec, EntitySubPredicateTooltipUtils::getHolderVariantPredicateTooltip);
        registry.registerEntitySubPredicateTooltip(EntitySubPredicates.WOLF.codec, EntitySubPredicateTooltipUtils::getHolderVariantPredicateTooltip);

        registry.registerDataComponentTypeTooltip(DataComponents.CUSTOM_DATA, DataComponentTooltipUtils::getCustomDataTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.MAX_STACK_SIZE, DataComponentTooltipUtils::getIntTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.MAX_DAMAGE, DataComponentTooltipUtils::getIntTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.DAMAGE, DataComponentTooltipUtils::getIntTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.UNBREAKABLE, DataComponentTooltipUtils::getUnbreakableTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.CUSTOM_NAME, DataComponentTooltipUtils::getCustomNameTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.ITEM_NAME, DataComponentTooltipUtils::getItemNameTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.LORE, DataComponentTooltipUtils::getItemLoreTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.RARITY, DataComponentTooltipUtils::getRarityTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.ENCHANTMENTS, DataComponentTooltipUtils::getItemEnchantmentsTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.CAN_PLACE_ON, DataComponentTooltipUtils::getAdventureModePredicateTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.CAN_BREAK, DataComponentTooltipUtils::getAdventureModePredicateTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.ATTRIBUTE_MODIFIERS, DataComponentTooltipUtils::getAttributeModifiersTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.CUSTOM_MODEL_DATA, DataComponentTooltipUtils::getCustomModelDataTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.HIDE_ADDITIONAL_TOOLTIP, DataComponentTooltipUtils::getEmptyTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.HIDE_TOOLTIP, DataComponentTooltipUtils::getEmptyTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.REPAIR_COST, DataComponentTooltipUtils::getIntTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.CREATIVE_SLOT_LOCK, DataComponentTooltipUtils::getEmptyTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, DataComponentTooltipUtils::getBoolTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.INTANGIBLE_PROJECTILE, DataComponentTooltipUtils::getEmptyTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.FOOD, DataComponentTooltipUtils::getFoodTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.FIRE_RESISTANT, DataComponentTooltipUtils::getEmptyTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.TOOL, DataComponentTooltipUtils::getToolTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.STORED_ENCHANTMENTS, DataComponentTooltipUtils::getItemEnchantmentsTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.DYED_COLOR, DataComponentTooltipUtils::getDyedColorTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.MAP_COLOR, DataComponentTooltipUtils::getMapColorTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.MAP_ID, DataComponentTooltipUtils::getMapIdTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.MAP_DECORATIONS, DataComponentTooltipUtils::getMapDecorationsTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.MAP_POST_PROCESSING, DataComponentTooltipUtils::getMapPostProcessingTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.CHARGED_PROJECTILES, DataComponentTooltipUtils::getChargedProjectilesTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.BUNDLE_CONTENTS, DataComponentTooltipUtils::getBundleContentsTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.POTION_CONTENTS, DataComponentTooltipUtils::getPotionContentsTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.SUSPICIOUS_STEW_EFFECTS, DataComponentTooltipUtils::getSuspiciousStewEffectsTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.WRITABLE_BOOK_CONTENT, DataComponentTooltipUtils::getWritableBookContentTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.WRITTEN_BOOK_CONTENT, DataComponentTooltipUtils::getWrittenBookContentTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.TRIM, DataComponentTooltipUtils::getTrimTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.DEBUG_STICK_STATE, DataComponentTooltipUtils::getDebugStickStateTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.ENTITY_DATA, DataComponentTooltipUtils::getCustomDataTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.BUCKET_ENTITY_DATA, DataComponentTooltipUtils::getCustomDataTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.BLOCK_ENTITY_DATA, DataComponentTooltipUtils::getCustomDataTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.INSTRUMENT, DataComponentTooltipUtils::getHolderTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.OMINOUS_BOTTLE_AMPLIFIER, DataComponentTooltipUtils::getIntTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.JUKEBOX_PLAYABLE, DataComponentTooltipUtils::getJukeboxPlayableTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.RECIPES, DataComponentTooltipUtils::getRecipesTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.LODESTONE_TRACKER, DataComponentTooltipUtils::getLodestoneTrackerTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.FIREWORK_EXPLOSION, DataComponentTooltipUtils::getFireworkExplosionTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.FIREWORKS, DataComponentTooltipUtils::getFireworksTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.PROFILE, DataComponentTooltipUtils::getProfileTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.NOTE_BLOCK_SOUND, DataComponentTooltipUtils::getNoteBlockSoundTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.BANNER_PATTERNS, DataComponentTooltipUtils::getBannerPatternsTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.BASE_COLOR, DataComponentTooltipUtils::getBaseColorTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.POT_DECORATIONS, DataComponentTooltipUtils::getPotDecorationsTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.CONTAINER, DataComponentTooltipUtils::getContainerTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.BLOCK_STATE, DataComponentTooltipUtils::getBlockStateTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.BEES, DataComponentTooltipUtils::getBeesTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.LOCK, DataComponentTooltipUtils::getLockTooltip);
        registry.registerDataComponentTypeTooltip(DataComponents.CONTAINER_LOOT, DataComponentTooltipUtils::getContainerLootTooltip);

        registry.registerIngredientTooltip(Ingredient.class, IngredientTooltipUtils::getIngredientTooltip);

        registry.registerValueTooltip(LootPoolEntryType.class, RegistriesTooltipUtils::getEntryTypeTooltip);
        registry.registerValueTooltip(LootItemFunctionType.class, RegistriesTooltipUtils::getFunctionTypeTooltip);
        registry.registerValueTooltip(LootItemConditionType.class, RegistriesTooltipUtils::getConditionTypeTooltip);
        registry.registerValueTooltip(Block.class, RegistriesTooltipUtils::getBlockTooltip);
        registry.registerValueTooltip(Item.class, RegistriesTooltipUtils::getItemTooltip);
        registry.registerValueTooltip(EntityType.class, RegistriesTooltipUtils::getEntityTypeTooltip);
        registry.registerValueTooltip(BannerPattern.class, RegistriesTooltipUtils::getBannerPatternTooltip);
        registry.registerValueTooltip(BlockEntityType.class, RegistriesTooltipUtils::getBlockEntityTypeTooltip);
        registry.registerValueTooltip(Potion.class, RegistriesTooltipUtils::getPotionTooltip);
        registry.registerValueTooltip(MobEffect.class, RegistriesTooltipUtils::getMobEffectTooltip);
        registry.registerValueTooltip(LootNbtProviderType.class, RegistriesTooltipUtils::getLootNbtProviderTypeTooltip);
        registry.registerValueTooltip(Fluid.class, RegistriesTooltipUtils::getFluidTooltip);
        registry.registerValueTooltip(Enchantment.class, RegistriesTooltipUtils::getEnchantmentTooltip);
        registry.registerValueTooltip(Attribute.class, RegistriesTooltipUtils::getAttributeTooltip);
        registry.registerValueTooltip(DataComponentType.class, RegistriesTooltipUtils::getDataComponentTypeTooltip);
        registry.registerValueTooltip(Instrument.class, RegistriesTooltipUtils::getInstrumentTooltip);
        registry.registerValueTooltip(EntitySubPredicate.class, RegistriesTooltipUtils::getEntitySubPredicateTooltip);
        registry.registerValueTooltip(CatVariant.class, RegistriesTooltipUtils::getCatVariantTooltip);
        registry.registerValueTooltip(PaintingVariant.class, RegistriesTooltipUtils::getPaintingVariantTooltip);
        registry.registerValueTooltip(FrogVariant.class, RegistriesTooltipUtils::getFrogVariantTooltip);
        registry.registerValueTooltip(WolfVariant.class, RegistriesTooltipUtils::getWolfVariantTooltip);
        registry.registerValueTooltip(MapDecorationType.class, RegistriesTooltipUtils::getMapDecorationTypeTooltip);
        registry.registerValueTooltip(Biome.class, RegistriesTooltipUtils::getBiomeTooltip);
        registry.registerValueTooltip(Structure.class, RegistriesTooltipUtils::getStructureTooltip);
        registry.registerValueTooltip(TrimMaterial.class, RegistriesTooltipUtils::getTrimMaterialTooltip);
        registry.registerValueTooltip(TrimPattern.class, RegistriesTooltipUtils::getTrimPatternTooltip);
        registry.registerValueTooltip(JukeboxSong.class, RegistriesTooltipUtils::getJukeboxSongTooltip);

        registry.registerValueTooltip(Enum.class, ValueTooltipUtils::getEnumTooltip);
        registry.registerValueTooltip(LootPoolEntryContainer.class, ValueTooltipUtils::getEntryTooltip);
        registry.registerValueTooltip(LootItemCondition.class, ValueTooltipUtils::getConditionTooltip);
        registry.registerValueTooltip(LootItemFunction.class, ValueTooltipUtils::getFunctionTooltip);
        registry.registerValueTooltip(Ingredient.class, ValueTooltipUtils::getIngredientTooltip);
        registry.registerValueTooltip(EntitySubPredicate.class, ValueTooltipUtils::getEntitySubPredicateTooltip);
        registry.registerValueTooltip(ItemSubPredicate.class, ValueTooltipUtils::getItemSubPredicateTooltip);

        registry.registerValueTooltip(Pair.class, ValueTooltipUtils::getPairTooltip);
        registry.registerValueTooltip(StatePropertiesPredicate.class, ValueTooltipUtils::getStatePropertiesPredicateTooltip);
        registry.registerValueTooltip(DamageSourcePredicate.class, ValueTooltipUtils::getDamageSourcePredicateTooltip);
        registry.registerValueTooltip(TagPredicate.class, ValueTooltipUtils::getTagPredicateTooltip);
        registry.registerValueTooltip(EntityPredicate.class, ValueTooltipUtils::getEntityPredicateTooltip);
        registry.registerValueTooltip(EntityTypePredicate.class, ValueTooltipUtils::getEntityTypePredicateTooltip);
        registry.registerValueTooltip(DistancePredicate.class, ValueTooltipUtils::getDistancePredicateTooltip);
        registry.registerValueTooltip(LocationPredicate.class, ValueTooltipUtils::getLocationPredicateTooltip);
        registry.registerValueTooltip(LightPredicate.class, ValueTooltipUtils::getLightPredicateTooltip);
        registry.registerValueTooltip(BlockPredicate.class, ValueTooltipUtils::getBlockPredicateTooltip);
        registry.registerValueTooltip(NbtPredicate.class, ValueTooltipUtils::getNbtPredicateTooltip);
        registry.registerValueTooltip(FluidPredicate.class, ValueTooltipUtils::getFluidPredicateTooltip);
        registry.registerValueTooltip(MobEffectsPredicate.class, ValueTooltipUtils::getMobEffectPredicateTooltip);
        registry.registerValueTooltip(EntityFlagsPredicate.class, ValueTooltipUtils::getEntityFlagsPredicateTooltip);
        registry.registerValueTooltip(EntityEquipmentPredicate.class, ValueTooltipUtils::getEntityEquipmentPredicateTooltip);
        registry.registerValueTooltip(ItemPredicate.class, ValueTooltipUtils::getItemPredicateTooltip);
        registry.registerValueTooltip(EnchantmentPredicate.class, ValueTooltipUtils::getEnchantmentPredicateTooltip);
        registry.registerValueTooltip(BlockPos.class, ValueTooltipUtils::getBlockPosTooltip);
        registry.registerValueTooltip(CopyCustomDataFunction.CopyOperation.class, ValueTooltipUtils::getCopyOperationTooltip);
        registry.registerValueTooltip(PlayerPredicate.AdvancementDonePredicate.class, ValueTooltipUtils::getAdvancementDonePredicateTooltip);
        registry.registerValueTooltip(PlayerPredicate.AdvancementCriterionsPredicate.class, ValueTooltipUtils::getAdvancementCriterionsPredicateTooltip);
        registry.registerValueTooltip(ItemStack.class, ValueTooltipUtils::getItemStackTooltip);
        registry.registerValueTooltip(MinMaxBounds.Ints.class, ValueTooltipUtils::getMinMaxBoundsTooltip);
        registry.registerValueTooltip(MinMaxBounds.Doubles.class, ValueTooltipUtils::getMinMaxBoundsTooltip);
        registry.registerValueTooltip(ApplyBonusCount.Formula.class, ValueTooltipUtils::getFormulaTooltip);
        registry.registerValueTooltip(SetAttributesFunction.Modifier.class, ValueTooltipUtils::getModifierTooltip);
        registry.registerValueTooltip(NumberProvider.class, ValueTooltipUtils::getNumberProviderTooltip);
        registry.registerValueTooltip(IntRange.class, ValueTooltipUtils::getIntRangeTooltip);
        registry.registerValueTooltip(StatePropertiesPredicate.PropertyMatcher.class, ValueTooltipUtils::getPropertyMatcherTooltip);
        registry.registerValueTooltip(PlayerPredicate.StatMatcher.class, ValueTooltipUtils::getStatMatcherTooltip);
        registry.registerValueTooltip(LocationPredicate.PositionPredicate.class, ValueTooltipUtils::getPositionPredicateTooltip);
        registry.registerValueTooltip(SetStewEffectFunction.EffectEntry.class, ValueTooltipUtils::getEffectEntryTooltip);
        registry.registerValueTooltip(ListOperation.class, ValueTooltipUtils::getListOperationTooltip);
        registry.registerValueTooltip(Filterable.class, ValueTooltipUtils::getFilterableTooltip);
        registry.registerValueTooltip(ItemFireworkExplosionPredicate.FireworkPredicate.class, ValueTooltipUtils::getFireworkPredicateTooltip);
        registry.registerValueTooltip(ContainerComponentManipulator.class, ValueTooltipUtils::getContainerComponentManipulatorTooltip);
        registry.registerValueTooltip(NbtPathArgument.NbtPath.class, ValueTooltipUtils::getNbtPathTooltip);
        registry.registerValueTooltip(DataComponentPredicate.class, ValueTooltipUtils::getDataComponentPredicateTooltip);
        registry.registerValueTooltip(TypedDataComponent.class, ValueTooltipUtils::getTypedDataComponentTooltip);
        registry.registerValueTooltip(ItemWrittenBookPredicate.PagePredicate.class, ValueTooltipUtils::getPagePredicateTooltip);
        registry.registerValueTooltip(ItemWritableBookPredicate.PagePredicate.class, ValueTooltipUtils::getPagePredicateTooltip);
        registry.registerValueTooltip(ItemAttributeModifiersPredicate.EntryPredicate.class, ValueTooltipUtils::getEntryPredicateTooltip);
        registry.registerValueTooltip(DataComponentPatch.class, ValueTooltipUtils::getDataComponentPatchTooltip);
        registry.registerValueTooltip(FireworkExplosion.class, ValueTooltipUtils::getFireworkExplosionTooltip);
        registry.registerValueTooltip(ItemAttributeModifiers.Entry.class, ValueTooltipUtils::getItemAttributeModifiersEntryTooltip);
        registry.registerValueTooltip(AttributeModifier.class, ValueTooltipUtils::getAttributeModifierTooltip);
        registry.registerValueTooltip(FoodProperties.PossibleEffect.class, ValueTooltipUtils::getPossibleEffectTooltip);
        registry.registerValueTooltip(MobEffectInstance.class, ValueTooltipUtils::getMobEffectInstanceTooltip);
        registry.registerValueTooltip(Tool.Rule.class, ValueTooltipUtils::getRuleTooltip);
        registry.registerValueTooltip(MapDecorations.Entry.class, ValueTooltipUtils::getMapDecorationEntryTooltip);
        registry.registerValueTooltip(DataComponentMap.class, ValueTooltipUtils::getDataComponentMapTooltip);
        registry.registerValueTooltip(SuspiciousStewEffects.Entry.class, ValueTooltipUtils::getSuspiciousStewEffectEntryTooltip);
        registry.registerValueTooltip(GlobalPos.class, ValueTooltipUtils::getGlobalPosTooltip);
        registry.registerValueTooltip(BeehiveBlockEntity.Occupant.class, ValueTooltipUtils::getBeehiveBlockEntityOccupantTooltip);
        registry.registerValueTooltip(com.mojang.authlib.properties.Property.class, ValueTooltipUtils::getAuthPropertyTooltip);
        registry.registerValueTooltip(CollectionCountsPredicate.Entry.class, ValueTooltipUtils::getCollectionCountsPredicateEntryTooltip);
        registry.registerValueTooltip(BannerPatternLayers.class, ValueTooltipUtils::getBannerPatternLayersTooltip);
        registry.registerValueTooltip(BannerPatternLayers.Layer.class, ValueTooltipUtils::getBannerPatternLayerTooltip);
        registry.registerValueTooltip(GameTypePredicate.class, ValueTooltipUtils::getGameTypePredicateTooltip);
        registry.registerValueTooltip(LevelBasedValue.class, ValueTooltipUtils::getLevelBasedValueTooltip);
        registry.registerValueTooltip(IntProvider.class, ValueTooltipUtils::getIntProviderTooltip);
        registry.registerValueTooltip(EntityPredicate.LocationWrapper.class, ValueTooltipUtils::getLocationWrapperTooltip);
        registry.registerValueTooltip(MovementPredicate.class, ValueTooltipUtils::getMovementPredicateTooltip);
        registry.registerValueTooltip(SlotsPredicate.class, ValueTooltipUtils::getSlotPredicateTooltip);
//        registry.registerValueTooltip(HolderSet.class, ValueTooltipUtils::getHolderSetTooltip);
        registry.registerValueTooltip(CollectionPredicate.class, ValueTooltipUtils::getCollectionPredicateTooltip);
        registry.registerValueTooltip(CollectionContentsPredicate.class, ValueTooltipUtils::getCollectionContentsPredicateTooltip);
        registry.registerValueTooltip(CollectionCountsPredicate.class, ValueTooltipUtils::getCollectionCountsPredicateTooltip);

        registry.registerConditionProbability(LootItemRandomChanceCondition.class, ConditionProbabilityUtils::getRandomChanceProbability);
        registry.registerConditionProbability(LootItemRandomChanceWithEnchantedBonusCondition.class, ConditionProbabilityUtils::getRandomChanceWithEnchantedBonusProbability);
        registry.registerConditionProbability(BonusLevelTableCondition.class, ConditionProbabilityUtils::getTableBonusProbability);
        registry.registerConditionProbability(AnyOfCondition.class, ConditionProbabilityUtils::getAnyOfProbability);
        registry.registerConditionProbability(InvertedLootItemCondition.class, ConditionProbabilityUtils::getInvertedProbability);
        registry.registerConditionProbability(ValueCheckCondition.class, ConditionProbabilityUtils::getValueCheckProbability);

        registry.registerCountModifier(SetItemCountFunction.class, TooltipUtils::applySetCount);
        registry.registerCountModifier(ApplyBonusCount.class, TooltipUtils::applyBonus);
        registry.registerCountModifier(LimitCount.class, TooltipUtils::applyLimitCount);
        registry.registerCountModifier(EnchantedCountIncreaseFunction.class, TooltipUtils::applyLootingEnchant);

        registry.registerItemStackModifier(EnchantRandomlyFunction.class, TooltipUtils::applyEnchantRandomlyItemStackModifier);
        registry.registerItemStackModifier(EnchantWithLevelsFunction.class, TooltipUtils::applyEnchantWithLevelsItemStackModifier);
        registry.registerItemStackModifier(SetAttributesFunction.class, TooltipUtils::applySetAttributesItemStackModifier);
        registry.registerItemStackModifier(SetBannerPatternFunction.class, TooltipUtils::applyItemStackModifier);
        registry.registerItemStackModifier(SetNameFunction.class, TooltipUtils::applySetNameItemStackModifier);
        registry.registerItemStackModifier(SetCustomDataFunction.class, TooltipUtils::applyItemStackModifier);
        registry.registerItemStackModifier(SetPotionFunction.class, TooltipUtils::applyItemStackModifier);
        registry.registerItemStackModifier(SetComponentsFunction.class, TooltipUtils::applyItemStackModifier);
        registry.registerItemStackModifier(SetBookCoverFunction.class, TooltipUtils::applyItemStackModifier);
        registry.registerItemStackModifier(SetFireworkExplosionFunction.class, TooltipUtils::applyItemStackModifier);
        registry.registerItemStackModifier(SetFireworksFunction.class, TooltipUtils::applyItemStackModifier);
        registry.registerItemStackModifier(SetWritableBookPagesFunction.class, TooltipUtils::applyItemStackModifier);
        registry.registerItemStackModifier(SetWrittenBookPagesFunction.class, TooltipUtils::applyItemStackModifier);
        registry.registerItemStackModifier(ToggleTooltips.class, TooltipUtils::applyItemStackModifier);
        registry.registerItemStackModifier(SetEnchantmentsFunction.class, TooltipUtils::applySetEnchantmentsItemStackModifier);

        registry.registerConditionUnwrapper(AllOfCondition.class, TooltipUtils::unwrapAllOf);
        registry.registerConditionUnwrapper(ConditionReference.class, TooltipUtils::unwrapConditionReference);

        registry.registerFunctionUnwrapper(FunctionReference.class, TooltipUtils::unwrapFunctionReference);
        registry.registerFunctionUnwrapper(SequenceFunction.class, TooltipUtils::unwrapFunctionSequence);

        registry.registerItemListing(VillagerTrades.DyedArmorForEmeralds.class, TradeUtils::getNode);
        registry.registerItemListing(VillagerTrades.EmeraldForItems.class, TradeUtils::getNode);
        registry.registerItemListing(VillagerTrades.EmeraldsForVillagerTypeItem.class, EmeraldsForVillagerTypeItemNode::new);
        registry.registerItemListing(VillagerTrades.EnchantBookForEmeralds.class, TradeUtils::getNode);
        registry.registerItemListing(VillagerTrades.EnchantedItemForEmeralds.class, TradeUtils::getNode);
        registry.registerItemListing(VillagerTrades.FailureItemListing.class, TradeUtils::getNode);
        registry.registerItemListing(VillagerTrades.ItemsAndEmeraldsToItems.class, TradeUtils::getNode);
        registry.registerItemListing(VillagerTrades.ItemsForEmeralds.class, TradeUtils::getNode);
        registry.registerItemListing(VillagerTrades.SuspiciousStewForEmerald.class, TradeUtils::getNode);
        registry.registerItemListing(VillagerTrades.TippedArrowForItemsAndEmeralds.class, TradeUtils::getNode);
        registry.registerItemListing(VillagerTrades.TreasureMapForEmeralds.class, TradeUtils::getNode);
        registry.registerItemListing(VillagerTrades.TypeSpecificTrade.class, TradeUtils::getNode);

        registerVanillaTrades(registry);
    }

    // Villager#updateTrades picks 2 listings per level, WanderingTrader#updateTrades 5 from its first pool and 1 from its second
    private static void registerVanillaTrades(IServerRegistry registry) {
        boolean tradeRebalance = registry.getServerLevel().enabledFeatures().contains(FeatureFlags.TRADE_REBALANCE);

        for (Map.Entry<ResourceKey<VillagerProfession>, VillagerProfession> entry : BuiltInRegistries.VILLAGER_PROFESSION.entrySet()) {
            registry.registerTrades(entry.getKey().location(), EntityType.VILLAGER, () -> villagerTrades(entry.getValue(), tradeRebalance), (level) -> new TradeLevelInfo(NumberExpr.constant(2)));
        }

        registry.registerTrades(ResourceLocation.withDefaultNamespace("wandering_trader"), EntityType.WANDERING_TRADER, () -> wanderingTraderTrades(tradeRebalance), (level) -> new TradeLevelInfo(NumberExpr.constant(wanderingTraderOffers(tradeRebalance, level))));
    }

    private static Int2ObjectMap<VillagerTrades.ItemListing[]> villagerTrades(VillagerProfession profession, boolean tradeRebalance) {
        if (tradeRebalance) {
            Int2ObjectMap<VillagerTrades.ItemListing[]> itemListings = VillagerTrades.EXPERIMENTAL_TRADES.get(profession);

            if (itemListings != null) {
                return itemListings;
            }
        }

        return VillagerTrades.TRADES.get(profession);
    }

    // the rebalanced wandering trader has no trade levels, only pools with their own pick count - keyed as levels here
    private static Int2ObjectMap<VillagerTrades.ItemListing[]> wanderingTraderTrades(boolean tradeRebalance) {
        if (tradeRebalance) {
            List<org.apache.commons.lang3.tuple.Pair<VillagerTrades.ItemListing[], Integer>> pools = VillagerTrades.EXPERIMENTAL_WANDERING_TRADER_TRADES;
            Int2ObjectMap<VillagerTrades.ItemListing[]> itemListings = new Int2ObjectOpenHashMap<>();

            for (int i = 0; i < pools.size(); i++) {
                itemListings.put(i + 1, pools.get(i).getLeft());
            }

            return itemListings;
        }

        return VillagerTrades.WANDERING_TRADER_TRADES;
    }

    private static int wanderingTraderOffers(boolean tradeRebalance, int level) {
        if (tradeRebalance) {
            List<org.apache.commons.lang3.tuple.Pair<VillagerTrades.ItemListing[], Integer>> pools = VillagerTrades.EXPERIMENTAL_WANDERING_TRADER_TRADES;

            if (level >= 1 && level <= pools.size()) {
                return pools.get(level - 1).getRight();
            }

            return 0;
        }

        return level == 2 ? 1 : 5;
    }

    @NotNull
    private static NumberExpr convertConstant(IServerUtils utils, ConstantValue numberProvider, List<TooltipNode> conditions) {
        return NumberExpr.constant(numberProvider.getFloat(utils.getLootContext()));
    }

    @NotNull
    private static NumberExpr convertUniform(IServerUtils utils, UniformGenerator numberProvider, List<TooltipNode> conditions) {
        return NumberExpr.fn(NumberFunctions.UNIFORM_FLOAT, utils.convertNumber(utils, numberProvider.min(), conditions), utils.convertNumber(utils, numberProvider.max(), conditions));
    }

    @NotNull
    private static NumberExpr convertIntUniform(IServerUtils utils, UniformGenerator numberProvider, List<TooltipNode> conditions) {
        return NumberExpr.uniformInt(utils.convertIntNumber(utils, numberProvider.min(), conditions), utils.convertIntNumber(utils, numberProvider.max(), conditions));
    }

    @NotNull
    private static NumberExpr convertBinomial(IServerUtils utils, BinomialDistributionGenerator numberProvider, List<TooltipNode> conditions) {
        return NumberExpr.binomial(utils.convertIntNumber(utils, numberProvider.n(), conditions), utils.convertNumber(utils, numberProvider.p(), conditions));
    }

    @NotNull
    private static NumberExpr convertScore(IServerUtils utils, ScoreboardValue numberProvider, List<TooltipNode> conditions) {
        return NumberExpr.mul(getScore(numberProvider), NumberExpr.constant(numberProvider.scale()));
    }

    @NotNull
    private static NumberExpr convertIntScore(IServerUtils utils, ScoreboardValue numberProvider, List<TooltipNode> conditions) {
        if (numberProvider.scale() == 1) {
            return getScore(numberProvider);
        }

        return NumberExpr.fn(NumberFunctions.ROUND, convertScore(utils, numberProvider, conditions));
    }

    @NotNull
    private static NumberExpr getScore(ScoreboardValue numberProvider) {
        NumberText target;

        if (numberProvider.target() instanceof ContextScoreboardNameProvider(LootContext.EntityTarget target1)) {
            target = NumberText.key(getTargetKey(target1).singular());
        } else if (numberProvider.target() instanceof FixedScoreboardNameProvider(String name)) {
            target = NumberText.str(name);
        } else {
            target = NumberText.key(CoreLang.Numbers.UNKNOWN.singular());
        }

        return NumberExpr.score(target, numberProvider.score());
    }

    @NotNull
    private static CoreLang.Numbers getTargetKey(LootContext.EntityTarget target) {
        return switch (target) {
            case THIS -> CoreLang.Numbers.TARGET_THIS;
            case ATTACKER -> CoreLang.Numbers.TARGET_KILLER;
            case DIRECT_ATTACKER -> CoreLang.Numbers.TARGET_DIRECT_KILLER;
            case ATTACKING_PLAYER -> CoreLang.Numbers.TARGET_KILLER_PLAYER;
        };
    }

    @NotNull
    private static NumberExpr convertStorage(IServerUtils utils, StorageValue numberProvider, List<TooltipNode> conditions) {
        return new NumberExpr.Var(TooltipUtils.STORAGE, List.of(NumberText.str(numberProvider.storage().toString()), NumberText.str(numberProvider.path().toString())),
                Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY);
    }

    @NotNull
    private static NumberExpr convertIntStorage(IServerUtils utils, StorageValue numberProvider, List<TooltipNode> conditions) {
        return NumberExpr.fn(NumberFunctions.FLOOR, convertStorage(utils, numberProvider, conditions));
    }

    @NotNull
    private static NumberExpr convertEnchantmentLevel(IServerUtils utils, EnchantmentLevelProvider numberProvider, List<TooltipNode> conditions) {
        return utils.convertLevelBasedValue(utils, numberProvider.amount(), TooltipUtils.anyEnchantmentLevel(utils));
    }

    @NotNull
    private static NumberExpr convertLevelConstant(IServerUtils utils, LevelBasedValue.Constant value, NumberExpr level) {
        return NumberExpr.constant(value.value());
    }

    @NotNull
    private static NumberExpr convertLevelLinear(IServerUtils utils, LevelBasedValue.Linear value, NumberExpr level) {
        return NumberExpr.add(NumberExpr.constant(value.base()), NumberExpr.mul(NumberExpr.constant(value.perLevelAboveFirst()), NumberExpr.sub(level, NumberExpr.constant(1))));
    }

    @NotNull
    private static NumberExpr convertLevelsSquared(IServerUtils utils, LevelBasedValue.LevelsSquared value, NumberExpr level) {
        return NumberExpr.add(NumberExpr.fn(NumberFunctions.POW, level, NumberExpr.constant(2)), NumberExpr.constant(value.added()));
    }

    @NotNull
    private static NumberExpr convertLevelFraction(IServerUtils utils, LevelBasedValue.Fraction value, NumberExpr level) {
        return NumberExpr.div(utils.convertLevelBasedValue(utils, value.numerator(), level), utils.convertLevelBasedValue(utils, value.denominator(), level));
    }

    @NotNull
    private static NumberExpr convertLevelClamped(IServerUtils utils, LevelBasedValue.Clamped value, NumberExpr level) {
        return NumberExpr.clamp(utils.convertLevelBasedValue(utils, value.value(), level), NumberExpr.constant(value.min()), NumberExpr.constant(value.max()));
    }

    @NotNull
    private static NumberExpr convertLevelLookup(IServerUtils utils, LevelBasedValue.Lookup value, NumberExpr level) {
        NumberExpr fallback = utils.convertLevelBasedValue(utils, value.fallback(), level);

        if (value.values().isEmpty()) {
            return fallback;
        }

        List<NumberExpr> values = value.values().stream().map(NumberExpr::constant).toList();

        return NumberExpr.lookup(NumberExpr.sub(level, NumberExpr.constant(1)), values, fallback);
    }
}
