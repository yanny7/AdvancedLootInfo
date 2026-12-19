package com.yanny.ali.emi.compatibility.emi;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yanny.aci.api.IWidget;
import com.yanny.aci.api.Rect;
import com.yanny.aci.api.RelativeRect;
import com.yanny.aci.compatibility.GuiGraphics;
import com.yanny.aci.tooltip.TooltipLine;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IWidgetUtils;
import com.yanny.ali.compatibility.common.EntityStorage;
import com.yanny.ali.compatibility.common.GenericUtils;
import com.yanny.ali.manager.PluginManager;
import com.yanny.ali.platform.Services;
import com.yanny.ali.plugin.client.TooltipUtils;
import com.yanny.ali.plugin.client.widget.LootTableWidget;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;

import java.util.Collections;
import java.util.LinkedList;
import java.util.List;

public class EmiEntityLoot extends EmiBaseLoot {
    private final EntityType<?> entityType;
    private final ResourceLocation variant;
    private final IDataNode lootTable;

    public EmiEntityLoot(EmiRecipeCategory category, ResourceLocation id, ResourceLocation variant, EntityType<?> entityType, IDataNode lootTable, List<ItemStack> outputs) {
        super(category, id, lootTable, 0, 48, Collections.emptyList(), outputs);
        this.entityType = entityType;
        this.variant = variant;
        this.lootTable = lootTable;

        SpawnEggItem spawnEgg = Services.getPlatform().getSpawnEggItem(entityType);

        if (spawnEgg != null) {
            catalysts = List.of(EmiStack.of(spawnEgg));
        }
    }

    @Override
    protected int getHeaderHeight() {
        return 48;
    }

    @Override
    protected List<Widget> getAdditionalWidgets(WidgetHolder widgetHolder) {
        List<Widget> widgets = new LinkedList<>();
        ClientLevel level = Minecraft.getInstance().level;

        if (level != null) {
            int length = Minecraft.getInstance().font.width(entityType.getDescription());

            widgets.add(new Widget() {
                private static final int WIDGET_SIZE = 36;
                final Bounds bounds = new Bounds((CATEGORY_WIDTH - WIDGET_SIZE) / 2, 10, WIDGET_SIZE, WIDGET_SIZE);
                final Rect rect = new Rect(bounds.x(), bounds.y(), bounds.width(), bounds.height());

                @Override
                public Bounds getBounds() {
                    return bounds;
                }

                @Override
                public void render(PoseStack pose, int mouseX, int mouseY, float delta) {
                    GuiGraphics guiGraphics = new GuiGraphics(pose);
                    Level level = Minecraft.getInstance().level;

                    if (level != null) {
                        Entity entity = EntityStorage.getEntity(PluginManager.getInstance().commonRegistry, entityType, level, variant);
                        GenericUtils.renderEntity(entity, rect, CATEGORY_WIDTH, guiGraphics, mouseX, mouseY);
                        GenericUtils.renderSpawnInfoIcon(lootTable, entityType, rect, guiGraphics);
                    }
                }

                @Override
                public List<ClientTooltipComponent> getTooltip(int mouseX, int mouseY) {
                    List<TooltipLine> spawnTooltip = GenericUtils.getSpawnTooltip(lootTable, entityType);

                    return spawnTooltip.isEmpty() ? List.of() : List.of(TooltipUtils.createTooltip(spawnTooltip));
                }
            });
            widgets.add(new TextWidget(entityType.getDescription().getVisualOrderText(), (CATEGORY_WIDTH - length) / 2, 0, 0, false) {
                @Override
                public List<ClientTooltipComponent> getTooltip(int mouseX, int mouseY) {
                    return List.of(TooltipUtils.createTooltip(GenericUtils.getEntityNameTooltip(entityType)));
                }
            });
        }

        catalysts.forEach((catalyst) -> widgets.add(new SlotWidget(catalyst, 0, 0)));
        return widgets;
    }

    @Override
    IWidget getRootWidget(IWidgetUtils utils, IDataNode entry, RelativeRect rect, int maxWidth) {
        return new LootTableWidget(utils, entry, rect, maxWidth);
    }
}
