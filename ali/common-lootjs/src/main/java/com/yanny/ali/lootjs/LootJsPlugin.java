package com.yanny.ali.lootjs;

import com.almostreliable.lootjs.core.*;
import com.almostreliable.lootjs.loot.condition.*;
import com.yanny.aci.CommonLogUtils;
import com.yanny.ali.api.*;
import com.yanny.ali.lootjs.mixin.MixinAbstractLootModification;
import com.yanny.ali.lootjs.mixin.MixinLootModificationsAPI;
import com.yanny.ali.lootjs.modifier.ConditionalFunction;
import com.yanny.ali.lootjs.modifier.CustomPlayerFunction;
import com.yanny.ali.lootjs.modifier.DropExperienceFunction;
import com.yanny.ali.lootjs.modifier.ExplodeFunction;
import com.yanny.ali.lootjs.modifier.LightningStrikeFunction;
import com.yanny.ali.lootjs.modifier.ModifiedItemFunction;
import com.yanny.ali.lootjs.node.*;
import com.yanny.ali.lootjs.server.LootJsConditionTooltipUtils;
import com.yanny.ali.lootjs.server.LootJsFunctionTooltipUtils;
import com.yanny.ali.lootjs.server.LootJsGenericTooltipUtils;
import com.yanny.ali.lootjs.widget.*;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;

@AliEntrypoint
public class LootJsPlugin implements IPlugin {
    public static final String ID = "lootjs";

    private static final Logger LOGGER = CommonLogUtils.getLogger(com.yanny.ali.Utils.MOD_ID);

    @NotNull
    @Override
    public String getModId() {
        return "lootjs";
    }

    @NotNull
    public static List<ILootModifier<?>> registerModifiers(IServerUtils utils) {
        List<ILootModifier<?>> modifiers = new ArrayList<>();
        List<ILootAction> actions = MixinLootModificationsAPI.getActions();

        for (ILootAction action : actions) {
            if (action instanceof AbstractLootModification lootModification) {
                try {
                    if (lootModification instanceof LootModificationByBlock byBlock) {
                        modifiers.add(new BlockLootModifier(utils, byBlock));
                    } else if (lootModification instanceof LootModificationByEntity byEntity) {
                        modifiers.add(new EntityLootModifier(utils, byEntity));
                    } else if (lootModification instanceof LootModificationByTable byTable) {
                        modifiers.add(new TableLootModifier(utils, byTable));
                    } else if (lootModification instanceof LootModificationByType byType) {
                        modifiers.add(new TypeLootModifier(utils, byType));
                    } else {
                        LOGGER.error("Skipping unexpected modification type {}", lootModification.getClass().getCanonicalName());
                    }
                } catch (Throwable e) {
                    LOGGER.error("Failed to process loot modification {}: {}", lootModification instanceof MixinAbstractLootModification named ? named.getName() : lootModification.getClass().getName(), e.getMessage(), e);
                }
            } else {
                LOGGER.error("Unexpected action type {}", action.getClass().getCanonicalName());
            }
        }

        return modifiers;
    }

    @Override
    public void registerClient(IClientRegistry registry) {
        registry.registerDataNode(AddLootNode.ID, AddLootNode::new);
        registry.registerDataNode(WeightedAddLootNode.ID, WeightedAddLootNode::new);
        registry.registerDataNode(ItemStackNode.ID, ItemStackNode::new);
        registry.registerDataNode(ItemTagNode.ID, ItemTagNode::new);
        registry.registerDataNode(IngredientNode.ID, IngredientNode::new);
        registry.registerDataNode(GroupLootNode.ID, GroupLootNode::new);

        registry.registerWidget(AddLootNode.ID, AddLootWidget::new);
        registry.registerWidget(WeightedAddLootNode.ID, WeightedAddLootWidget::new);
        registry.registerWidget(ItemStackNode.ID, ItemStackWidget::new);
        registry.registerWidget(ItemTagNode.ID, ItemTagWidget::new);
        registry.registerWidget(IngredientNode.ID, IngredientWidget::new);
        registry.registerWidget(GroupLootNode.ID, GroupedLootWidget::new);
    }

    @Override
    public void registerServer(IServerRegistry registry) {
        registry.registerConditionTooltip(AndCondition.class, LootJsConditionTooltipUtils::andConditionTooltip);
        registry.registerConditionTooltip(AnyBiomeCheck.class, LootJsConditionTooltipUtils::anyBiomeCheckTooltip);
        registry.registerConditionTooltip(AnyDimension.class, LootJsConditionTooltipUtils::anyDimensionTooltip);
        registry.registerConditionTooltip(AnyStructure.class, LootJsConditionTooltipUtils::anyStructureTooltip);
        registry.registerConditionTooltip(BiomeCheck.class, LootJsConditionTooltipUtils::biomeCheckTooltip);
        registry.registerConditionTooltip(ContainsLootCondition.class, LootJsConditionTooltipUtils::containsLootConditionTooltip);
        registry.registerConditionTooltip(CustomParamPredicate.class, LootJsConditionTooltipUtils::customParamPredicateTooltip);
        registry.registerConditionTooltip(IsLightLevel.class, LootJsConditionTooltipUtils::isLightLevelTooltip);
        registry.registerConditionTooltip(LootItemConditionWrapper.class, LootJsConditionTooltipUtils::lootItemConditionWrapperTooltip);
        registry.registerConditionTooltip(MainHandTableBonus.class, LootJsConditionTooltipUtils::mainHandTableBonusTooltip);
        registry.registerConditionTooltip(MatchEquipmentSlot.class, LootJsConditionTooltipUtils::getMatchEquipmentSlotTooltip);
        registry.registerConditionTooltip(MatchKillerDistance.class, LootJsConditionTooltipUtils::matchKillerDistanceTooltip);
        registry.registerConditionTooltip(MatchPlayer.class, LootJsConditionTooltipUtils::matchPlayerTooltip);
        registry.registerConditionTooltip(NotCondition.class, LootJsConditionTooltipUtils::notConditionTooltip);
        registry.registerConditionTooltip(OrCondition.class, LootJsConditionTooltipUtils::orConditionTooltip);
        registry.registerConditionTooltip(PlayerParamPredicate.class, LootJsConditionTooltipUtils::playerParamPredicateTooltip);
        registry.registerConditionTooltip(WrappedDamageSourceCondition.class, LootJsConditionTooltipUtils::wrapperDamageSourceConditionTooltip);

        registry.registerFunctionTooltip(ConditionalFunction.class, LootJsFunctionTooltipUtils::conditionalTooltip);
        registry.registerFunctionTooltip(CustomPlayerFunction.class, LootJsFunctionTooltipUtils::customPlayerTooltip);
        registry.registerFunctionTooltip(DropExperienceFunction.class, LootJsFunctionTooltipUtils::dropExperienceTooltip);
        registry.registerFunctionTooltip(ExplodeFunction.class, LootJsFunctionTooltipUtils::explodeTooltip);
        registry.registerFunctionTooltip(LightningStrikeFunction.class, LootJsFunctionTooltipUtils::lightningStrikeTooltip);
        registry.registerFunctionTooltip(ModifiedItemFunction.class, LootJsFunctionTooltipUtils::modifiedItemTooltip);

        registry.registerValueTooltip(AnyStructure.StructureLocator.class, LootJsGenericTooltipUtils::getStructureLocatorTooltip);

        registry.registerConditionProbability(MainHandTableBonus.class, Utils::getMainHandTableBonusProbability);
        registry.registerConditionProbability(LootItemConditionWrapper.class, Utils::getLootItemConditionWrapperProbability);
        registry.registerConditionProbability(NotCondition.class, Utils::getNotProbability);
        registry.registerConditionProbability(OrCondition.class, Utils::getOrProbability);

        registry.registerCountModifier(ConditionalFunction.class, Utils::applyConditionalFunction);

        registry.registerConditionUnwrapper(AndCondition.class, Utils::unwrapAndCondition);

        registry.registerLootModifiers(LootJsPlugin::registerModifiers);
    }
}
