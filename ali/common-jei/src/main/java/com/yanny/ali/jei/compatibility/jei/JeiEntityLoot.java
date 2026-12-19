package com.yanny.ali.jei.compatibility.jei;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yanny.aci.api.IWidget;
import com.yanny.aci.api.NumberInterval;
import com.yanny.aci.api.Rect;
import com.yanny.aci.api.RelativeRect;
import com.yanny.aci.compatibility.GuiGraphics;
import com.yanny.aci.tooltip.TooltipLine;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IWidgetUtils;
import com.yanny.ali.compatibility.common.EntityLootType;
import com.yanny.ali.compatibility.common.EntityStorage;
import com.yanny.ali.compatibility.common.GenericUtils;
import com.yanny.ali.configuration.LootCategory;
import com.yanny.ali.manager.PluginManager;
import com.yanny.ali.platform.Services;
import com.yanny.ali.plugin.client.TooltipUtils;
import com.yanny.ali.plugin.client.widget.LootTableWidget;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.gui.widgets.IRecipeWidget;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import oshi.util.tuples.Pair;

import java.util.LinkedList;
import java.util.List;

public class JeiEntityLoot extends JeiBaseLoot<EntityLootType, EntityType<?>> {
    public JeiEntityLoot(IGuiHelper guiHelper, RecipeType<RecipeHolder<EntityLootType>> recipeType, LootCategory<EntityType<?>> lootCategory, Component title, IDrawable icon) {
        super(guiHelper, recipeType, lootCategory, title, icon);
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, RecipeHolder<EntityLootType> recipe, IFocusGroup iFocusGroup) {
        super.setRecipe(builder, recipe, iFocusGroup);

        SpawnEggItem spawnEgg = Services.getPlatform().getSpawnEggItem(recipe.type().entityType());

        if (spawnEgg != null) {
            builder.addSlot(RecipeIngredientRole.CATALYST).setPosition(1, 1).setStandardSlotBackground().setSlotName("spawn_egg").addItemLike(spawnEgg);
        }
    }

    @Override
    Pair<List<IRecipeWidget>, List<IRecipeSlotDrawable>> getWidgets(IRecipeExtrasBuilder builder, EntityLootType recipe) {
        List<IRecipeWidget> widgets = new LinkedList<>();
        List<IRecipeSlotDrawable> slotDrawables = new LinkedList<>();

        builder.getRecipeSlots().findSlotByName("spawn_egg").ifPresent((slotDrawable -> {
            widgets.add(new JeiLootSlotWidget(slotDrawable, CATEGORY_WIDTH / 2 - 9, 0, NumberInterval.point(1)));
            slotDrawables.add(slotDrawable);
        }));
        widgets.add(createTextWidget(recipe.entityType().getDescription(), CATEGORY_WIDTH / 2, 0, true));
        widgets.add(new IRecipeWidget() {
            private static final int WIDGET_SIZE = 36;
            final Rect rect = new Rect((CATEGORY_WIDTH - WIDGET_SIZE) / 2, 10, WIDGET_SIZE, WIDGET_SIZE);
            final Rect nameRect = GenericUtils.getCenteredTextRect(recipe.entityType().getDescription(), CATEGORY_WIDTH / 2, 0);
            final Rect2i position = new Rect2i(0, 0, 0, 0);

            @Override
            public void drawWidget(PoseStack pose, double mouseX, double mouseY) {
                GuiGraphics guiGraphics = new GuiGraphics(pose);
                Level level = Minecraft.getInstance().level;

                if (level != null) {
                    Entity entity = EntityStorage.getEntity(PluginManager.getInstance().commonRegistry, recipe.entityType(), level, recipe.variant());
                    GenericUtils.renderEntity(entity, rect, CATEGORY_WIDTH, guiGraphics, (int) mouseX, (int) mouseY);
                    GenericUtils.renderSpawnInfoIcon(recipe.entry(), recipe.entityType(), rect, guiGraphics);
                }
            }

            @Override
            public void getTooltip(ITooltipBuilder tooltip, double mouseX, double mouseY) {
                if (rect.contains((int) mouseX, (int) mouseY)) {
                    List<TooltipLine> spawnTooltip = GenericUtils.getSpawnTooltip(recipe.entry(), recipe.entityType());

                    if (!spawnTooltip.isEmpty()) {
                        tooltip.add(TooltipUtils.createTooltip(spawnTooltip));
                    }
                } else if (nameRect.contains((int) mouseX, (int) mouseY)) {
                    tooltip.add(TooltipUtils.createTooltip(GenericUtils.getEntityNameTooltip(recipe.entityType())));
                }
            }

            @NotNull
            @Override
            public Rect2i getArea() {
                return position;
            }
        });

        return new Pair<>(widgets, slotDrawables);
    }

    @Override
    int getYOffset(EntityLootType recipe) {
        return 48;
    }

    @Override
    IWidget getRootWidget(IWidgetUtils utils, IDataNode entry, RelativeRect rect, int maxWidth) {
        return new LootTableWidget(utils, entry, rect, maxWidth);
    }
}
