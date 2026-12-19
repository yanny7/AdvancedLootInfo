package com.yanny.ali.rei.compatibility.rei;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yanny.aci.api.Rect;
import com.yanny.aci.compatibility.GuiGraphics;
import com.yanny.aci.tooltip.TooltipLine;
import com.yanny.ali.compatibility.common.EntityStorage;
import com.yanny.ali.compatibility.common.GenericUtils;
import com.yanny.ali.configuration.LootCategory;
import com.yanny.ali.manager.PluginManager;
import com.yanny.ali.plugin.client.TooltipUtils;
import me.shedaniel.math.Point;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.AbstractRenderer;
import me.shedaniel.rei.api.client.gui.Renderer;
import me.shedaniel.rei.api.client.gui.widgets.Tooltip;
import me.shedaniel.rei.api.client.gui.widgets.Widget;
import me.shedaniel.rei.api.client.gui.widgets.Widgets;
import me.shedaniel.rei.api.common.category.CategoryIdentifier;
import me.shedaniel.rei.api.common.util.EntryStacks;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;

import java.util.LinkedList;
import java.util.List;

public class ReiEntityCategory extends ReiBaseCategory<ReiEntityDisplay, EntityType<?>> {
    private static final int WIDGET_SIZE = 36;
    private static final int TEXT_OFFSET = 10;

    private final CategoryIdentifier<ReiEntityDisplay> identifier;
    private final Component title;
    private final ItemStack icon;

    public ReiEntityCategory(CategoryIdentifier<ReiEntityDisplay> identifier, Component title, LootCategory<EntityType<?>> lootCategory) {
        super(lootCategory);
        this.identifier = identifier;
        this.title = title;
        this.icon = lootCategory.getIcon().getDefaultInstance();
    }

    @Override
    public List<Widget> setupDisplay(ReiEntityDisplay display, Rectangle bounds) {
        List<Widget> widgets = new LinkedList<>();
        Rect rect = new Rect(0, 0, WIDGET_SIZE, WIDGET_SIZE);
        SpawnEggItem spawnEgg = SpawnEggItem.byId(display.getEntityType());
        PreparedWidgets prepared = prepareWidgets(display, bounds, TEXT_OFFSET + WIDGET_SIZE + PADDING);
        Rectangle innerBounds = prepared.innerBounds();
        Rectangle fullBounds = prepared.fullBounds();
        List<Widget> innerWidgets = new LinkedList<>(prepared.widgets());

        if (spawnEgg != null) {
            innerWidgets.add(Widgets.createSlot(new Point(innerBounds.getX() + 1, innerBounds.getY() + TEXT_OFFSET + 1)).entry(EntryStacks.of(spawnEgg)).markInput());
        }

        Rectangle entityBounds = new Rectangle(innerBounds.getCenterX() - WIDGET_SIZE / 2, TEXT_OFFSET, WIDGET_SIZE, WIDGET_SIZE);
        List<TooltipLine> spawnTooltip = GenericUtils.getSpawnTooltip(display.getLootData(), display.getEntityType());

        innerWidgets.add(Widgets.wrapRenderer(entityBounds, new AbstractRenderer() {
            @Override
            public void render(PoseStack pose, Rectangle bounds1, int mouseX, int mouseY, float delta) {
                GuiGraphics graphics = new GuiGraphics(pose);
                Level level = Minecraft.getInstance().level;

                if (level != null) {
                    Entity entity = EntityStorage.getEntity(PluginManager.getInstance().commonRegistry, display.getEntityType(), level, display.getVariant());

                    graphics.pose().pushPose();
                    graphics.pose().translate(bounds1.getX(), bounds1.getY(), 0);
                    GenericUtils.renderEntity(entity, rect, CATEGORY_WIDTH, graphics, mouseX + innerBounds.width / 2, mouseY);
                    GenericUtils.renderSpawnInfoIcon(display.getLootData(), display.getEntityType(), rect, graphics);
                    graphics.pose().popPose();
                }
            }
        }));
        innerWidgets.add(Widgets.createTooltip((point) -> entityBounds.contains(point) && !spawnTooltip.isEmpty() ? Tooltip.from(Tooltip.entry(TooltipUtils.createTooltip(spawnTooltip))) : null));
        Rect nameRect = GenericUtils.getCenteredTextRect(display.getEntityType().getDescription(), innerBounds.getCenterX(), 0);
        Rectangle nameBounds = new Rectangle(nameRect.x(), nameRect.y(), nameRect.width(), nameRect.height());

        innerWidgets.add(Widgets.createLabel(new Point(innerBounds.getCenterX(), 0), display.getEntityType().getDescription()).centered().noShadow().color(0));
        innerWidgets.add(Widgets.createTooltip((point) -> nameBounds.contains(point) ? Tooltip.from(Tooltip.entry(TooltipUtils.createTooltip(GenericUtils.getEntityNameTooltip(display.getEntityType())))) : null));
        fullBounds.move(bounds.getCenterX() - fullBounds.width / 2, bounds.y + PADDING);
        widgets.add(Widgets.createCategoryBase(fullBounds));
        widgets.add(Widgets.withTranslate(
                new ReiScrollWidget(new Rect(0, 0, fullBounds.width - 2 * PADDING, fullBounds.height - 2 * PADDING), prepared.contentWidth(), innerBounds.height, innerWidgets),
                fullBounds.x + PADDING,
                fullBounds.y + PADDING,
                0
        ));
        return widgets;
    }

    @Override
    public CategoryIdentifier<ReiEntityDisplay> getCategoryIdentifier() {
        return identifier;
    }

    @Override
    public Component getTitle() {
        return title;
    }

    @Override
    public Renderer getIcon() {
        return EntryStacks.of(icon);
    }
}
