package com.yanny.ali.emi.compatibility;

import com.yanny.aci.CommonLogUtils;
import com.yanny.ali.Utils;
import com.yanny.ali.compatibility.common.GenericUtils;
import com.yanny.ali.configuration.AliConfig;
import com.yanny.ali.configuration.LootCategory;
import com.yanny.ali.emi.compatibility.emi.EmiBlockLoot;
import com.yanny.ali.emi.compatibility.emi.EmiEntityLoot;
import com.yanny.ali.emi.compatibility.emi.EmiGameplayLoot;
import com.yanny.ali.emi.compatibility.emi.EmiTradeLoot;
import com.yanny.ali.manager.AliClientRegistry;
import com.yanny.ali.manager.AliCommonRegistry;
import com.yanny.ali.manager.PluginManager;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.runtime.EmiHidden;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collector;
import java.util.stream.Collectors;

@EmiEntrypoint
public class EmiCompatibility implements EmiPlugin {
    private static final Logger LOGGER = CommonLogUtils.getLogger(Utils.MOD_ID);

    @Override
    public void register(EmiRegistry emiRegistry) {
        GenericUtils.register(emiRegistry, this::registerData);
    }

    private void registerData(EmiRegistry registry, byte[] fullCompressedData) {
        AliClientRegistry clientRegistry = PluginManager.getInstance().clientRegistry;
        AliCommonRegistry commonRegistry = PluginManager.getInstance().commonRegistry;
        AliConfig config = commonRegistry.getConfiguration();
        ClientLevel level = Minecraft.getInstance().level;

        LOGGER.info("Adding loot information to EMI");

        if (level != null) {
            Map<LootCategory<Block>, EmiRecipeCategory> blockCategories = config.blockCategories.stream().collect(getCollector());
            Map<LootCategory<EntityType<?>>, EmiRecipeCategory> entityCategories = config.entityCategories.stream().collect(getCollector());
            Map<LootCategory<ResourceLocation>, EmiRecipeCategory> gameplayCategories = config.gameplayCategories.stream().collect(getCollector());
            Map<LootCategory<ResourceLocation>, EmiRecipeCategory> tradeCategories = config.tradeCategories.stream().collect(getCollector());

            blockCategories.values().forEach(registry::addCategory);
            entityCategories.values().forEach(registry::addCategory);
            gameplayCategories.values().forEach(registry::addCategory);
            tradeCategories.values().forEach(registry::addCategory);

            Set<EmiRecipeCategory> withCatalysts = new HashSet<>();
            Set<ResourceLocation> entityRecipeIds = new HashSet<>();

            GenericUtils.processData(
                    clientRegistry,
                    level.registryAccess(),
                    fullCompressedData,
                    EmiCompatibility::isVisible,
                    (node, location, block, outputs) ->
                            addRecipe(registry, withCatalysts, blockCategories, block, (category) -> new EmiBlockLoot(category, block, node, outputs)),
                    (node, location, entity, outputs) -> {
                        ResourceLocation id = entityRecipeIds.add(location) ? location : entityRecipeId(location, entity);

                        addRecipe(registry, withCatalysts, entityCategories, entity, (category) -> new EmiEntityLoot(category, id, location, entity, node, outputs));
                    },
                    (node, location, outputs) ->
                            addRecipe(registry, withCatalysts, gameplayCategories, location, (category) -> new EmiGameplayLoot(category, location, node, outputs)),
                    (trade) ->
                            addRecipe(registry, withCatalysts, tradeCategories, trade.id(), (category) -> new EmiTradeLoot(category, trade))
            );
        } else {
            LOGGER.warn("EMI integration was not loaded! Level is null!");
        }
    }

    /**
     * Mirrors {@code EmiStackList#bakeFiltered}, which is what decides whether the player can see a stack at all:
     * {@code isDisabled} covers datapack/plugin-disabled stacks, {@code isHidden} the ones hidden in the EMI UI.
     */
    private static boolean isVisible(ItemStack stack) {
        EmiStack emiStack = EmiStack.of(stack);
        return emiStack.isEmpty() || (!EmiHidden.isDisabled(emiStack) && !EmiHidden.isHidden(emiStack));
    }

    @NotNull
    private static ResourceLocation entityRecipeId(ResourceLocation location, EntityType<?> entity) {
        ResourceLocation entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity);

        return ResourceLocation.fromNamespaceAndPath(location.getNamespace(), location.getPath() + "/" + entityId.getNamespace() + "/" + entityId.getPath());
    }

    private static <T, U extends EmiRecipe> void addRecipe(EmiRegistry registry, Set<EmiRecipeCategory> withCatalysts, Map<LootCategory<T>, EmiRecipeCategory> categories, T object, Function<EmiRecipeCategory, U> supplier) {
        Map.Entry<LootCategory<T>, EmiRecipeCategory> category = null;

        for (Map.Entry<LootCategory<T>, EmiRecipeCategory> entry : categories.entrySet()) {
            if (entry.getKey().validate(object)) {
                if (entry.getKey().isHidden()) {
                    return;
                }

                category = entry;
                break;
            }
        }

        if (category != null) {
            try {
                registry.addRecipe(supplier.apply(category.getValue()));
            } catch (Throwable e) {
                LOGGER.error("Failed to add EMI recipe for {} in category {}", object, category.getKey().getKey(), e);
                return;
            }

            if (withCatalysts.add(category.getValue())) {
                for (Ingredient catalyst : category.getKey().getCatalysts()) {
                    registry.addWorkstation(category.getValue(), EmiIngredient.of(catalyst));
                }
            }
        }
    }

    @NotNull
    private static  <T> Collector<LootCategory<T>, ?, Map<LootCategory<T>, EmiRecipeCategory>> getCollector() {
        return Collectors.toMap(
                (r) -> r,
                (r) -> new EmiRecipeCategory(r.getKey(), EmiStack.of(r.getIcon())),
                (e, r) -> e,
                LinkedHashMap::new
        );
    }
}
