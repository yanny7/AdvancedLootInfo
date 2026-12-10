package com.yanny.alicompat.accessor;

import com.yanny.aci.api.NumberExpr;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IItemNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.Modification;
import com.yanny.ali.plugin.common.NodeUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

public class SmeltingUtils {
    @Nullable
    private static Map<Item, List<SmeltingRecipe>> recipesByItem;

    @NotNull
    public static Optional<ItemStack> smelt(IServerUtils utils, ItemStack itemStack) {
        ServerLevel level = utils.getServerLevel();
        List<SmeltingRecipe> recipes = getRecipesByItem(level).getOrDefault(itemStack.getItem(), List.of());

        if (recipes.isEmpty()) {
            return Optional.empty();
        }

        SingleRecipeInput input = new SingleRecipeInput(itemStack);

        return recipes.stream()
                .filter((recipe) -> recipe.matches(input, level))
                .findFirst()
                .map((recipe) -> recipe.getResultItem(level.registryAccess()))
                .filter((stack) -> !stack.isEmpty());
    }

    public static void clearCache() {
        recipesByItem = null;
    }

    @NotNull
    public static Modification smelted(IServerUtils utils, List<LootItemCondition> conditions, Predicate<ItemStack> target) {
        return new Modification.Replace(NodeUtils.getProbability(utils, conditions), target.and((stack) -> smelt(utils, stack).isPresent()),
                (original, chance) -> smeltedNode(utils, conditions, original, chance));
    }

    @NotNull
    private static IDataNode smeltedNode(IServerUtils utils, List<LootItemCondition> conditions, IDataNode original, LootChance chance) {
        if (!(original instanceof IItemNode node)) {
            return original;
        }

        Optional<ItemStack> result = node.getItem().left().flatMap((stack) -> smelt(utils, stack));

        if (result.isEmpty()) {
            return original;
        }

        ItemStack smelted = result.get();

        return GlmNodeUtils.replacedNode(utils, conditions, original, chance, smelted, NumberExpr.mul(node.getCount(), NumberExpr.constant(smelted.getCount())));
    }

    @NotNull
    private static Map<Item, List<SmeltingRecipe>> getRecipesByItem(ServerLevel level) {
        if (recipesByItem == null) {
            Map<Item, List<SmeltingRecipe>> index = new HashMap<>();

            for (RecipeHolder<SmeltingRecipe> holder : level.getRecipeManager().getAllRecipesFor(RecipeType.SMELTING)) {
                SmeltingRecipe recipe = holder.value();

                recipe.getIngredients().stream()
                        .flatMap((ingredient) -> Arrays.stream(ingredient.getItems()))
                        .map(ItemStack::getItem)
                        .distinct()
                        .forEach((item) -> index.computeIfAbsent(item, (i) -> new ArrayList<>()).add(recipe));
            }

            recipesByItem = index;
        }

        return recipesByItem;
    }
}
