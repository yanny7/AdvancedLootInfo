package com.yanny.awi.jei.compatibility;

import com.yanny.aci.CommonLogUtils;
import com.yanny.awi.Utils;
import com.yanny.awi.api.IDataNode;
import com.yanny.awi.compatibility.BlockGeneration;
import com.yanny.awi.compatibility.GenericUtils;
import com.yanny.awi.jei.compatibility.jei.JeiBiomeLoot;
import com.yanny.awi.jei.compatibility.jei.JeiBlockGenerationCategory;
import com.yanny.awi.jei.compatibility.jei.RecipeHolder;
import com.yanny.awi.language.Lang;
import com.yanny.awi.manager.AwiClientRegistry;
import com.yanny.awi.manager.PluginManager;
import com.yanny.awi.plugin.common.nodes.BiomeNode;
import com.yanny.awi.plugin.common.nodes.LevelStemNode;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.runtime.IIngredientVisibility;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@JeiPlugin
public class JeiCompatibility implements IModPlugin {
    private static final Logger LOGGER = CommonLogUtils.getLogger(Utils.MOD_ID);

    private static final Map<IRecipeCategory<RecipeHolder>, List<RecipeHolder>> dimensions = new HashMap<>();
    private static final List<BlockGeneration.Page> blockGeneration = new ArrayList<>();
    private static final RecipeType<BlockGeneration.Page> BLOCK_GENERATION = new RecipeType<>(Utils.modLoc("block_generation"), BlockGeneration.Page.class);

    @Override
    public void onRuntimeUnavailable() {
        dimensions.clear();
        blockGeneration.clear();
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        dimensions.clear();
        blockGeneration.clear();

        GenericUtils.register(registration, this::registerData);
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        dimensions.forEach((category, recipes) -> registration.addRecipes(category.getRecipeType(), recipes));

        if (!blockGeneration.isEmpty()) {
            registration.addRecipes(BLOCK_GENERATION, blockGeneration);
        }
    }

    private void registerData(IRecipeCategoryRegistration registration, byte[] fullCompressedData) {
        AwiClientRegistry clientRegistry = PluginManager.getInstance().clientRegistry;
        ClientLevel level = Minecraft.getInstance().level;
        IGuiHelper guiHelper = registration.getJeiHelpers().getGuiHelper();
        IIngredientVisibility ingredientVisibility = registration.getJeiHelpers().getIngredientVisibility();

        LOGGER.info("Adding worldgen information to JEI");

        if (level != null) {
            Map<ResourceLocation, LevelStemNode> worldgenData = GenericUtils.decompressWorldgenData(clientRegistry, fullCompressedData, level.registryAccess());

            GenericUtils.pruneHiddenBlocks(worldgenData, (block) -> isVisible(ingredientVisibility, block));

            worldgenData.forEach((key, levelNode) -> {
                RecipeType<RecipeHolder> type = new RecipeType<>(key, RecipeHolder.class);
                Component title = GenericUtils.getFormattedCategoryTitle(key);
                IRecipeCategory<RecipeHolder> category = new JeiBiomeLoot(guiHelper, type, title, guiHelper.createDrawableItemLike(GenericUtils.getCategoryIcon(clientRegistry, key)));
                List<RecipeHolder> recipes = new ArrayList<>();

                registration.addRecipeCategories(category);

                for (IDataNode biomeNode : levelNode.nodes()) {
                    List<Block> blocks = GenericUtils.collectBlocks(biomeNode);
                    recipes.add(new RecipeHolder(biomeNode, ((BiomeNode) biomeNode).getBiomeId(), blocks));
                }

                dimensions.put(category, recipes);
            });

            registration.addRecipeCategories(new JeiBlockGenerationCategory(BLOCK_GENERATION, Component.translatable(Lang.BlockGeneration.TITLE.singular()),
                    guiHelper.createDrawableItemLike(Items.GRASS_BLOCK)));
            blockGeneration.addAll(BlockGeneration.build(worldgenData));
        }
    }

    /**
     * {@link IIngredientVisibility} already accounts for both JEI's own blacklist and the ingredients the player
     * hid at runtime. Blocks with no item form yield an empty stack JEI cannot classify - those are kept, the
     * biome tree draws them as a block model.
     */
    private static boolean isVisible(IIngredientVisibility ingredientVisibility, Block block) {
        ItemStack stack = new ItemStack(block);
        return stack.isEmpty() || ingredientVisibility.isIngredientVisible(VanillaTypes.ITEM_STACK, stack);
    }

    @NotNull
    @Override
    public ResourceLocation getPluginUid() {
        return Utils.modLoc("jei_plugin");
    }
}
