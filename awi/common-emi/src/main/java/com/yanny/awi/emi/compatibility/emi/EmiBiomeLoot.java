package com.yanny.awi.emi.compatibility.emi;

import com.mojang.blaze3d.vertex.PoseStack;
import com.yanny.aci.api.IWidget;
import com.yanny.aci.api.RelativeRect;
import com.yanny.aci.compatibility.GuiGraphics;
import com.yanny.aci.tooltip.TooltipLine;
import com.yanny.awi.api.IDataNode;
import com.yanny.awi.api.IWidgetUtils;
import com.yanny.awi.compatibility.GenericUtils;
import com.yanny.awi.plugin.client.TooltipUtils;
import com.yanny.awi.plugin.client.widget.BiomeWidget;
import com.yanny.awi.plugin.common.nodes.BiomeNode;
import dev.emi.emi.api.recipe.EmiRecipeCategory;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.SlotWidget;
import dev.emi.emi.api.widget.TextWidget;
import dev.emi.emi.api.widget.Widget;
import dev.emi.emi.api.widget.WidgetHolder;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

import java.util.LinkedList;
import java.util.List;

public class EmiBiomeLoot extends EmiBaseLoot {
    private static final int TITLE_HEIGHT = 10;

    private final ResourceLocation biome;
    private final IDataNode biomeNode;
    private final int headerHeight;

    public EmiBiomeLoot(EmiRecipeCategory category, ResourceLocation id, IDataNode biomeNode, List<Block> outputs) {
        super(category, id, biomeNode, 0, computeHeaderHeight(biomeNode), GenericUtils.getSpawnEggs(biomeNode), outputs);
        biome = ((BiomeNode) biomeNode).getBiomeId();
        this.biomeNode = biomeNode;
        headerHeight = computeHeaderHeight(biomeNode);
    }

    @Override
    protected int getHeaderHeight() {
        return headerHeight;
    }

    @Override
    protected List<Widget> getAdditionalWidgets(WidgetHolder widgetHolder) {
        List<Widget> widgets = new LinkedList<>();

        widgets.add(new TextWidget(GenericUtils.getBiomeTitle(biome).getVisualOrderText(), 0, 0, 0, false));

        for (GenericUtils.SpawnSlot slot : GenericUtils.getSpawnSlots(biomeNode, CATEGORY_WIDTH, TITLE_HEIGHT)) {
            if (slot.egg() != null) {
                SlotWidget widget = new SlotWidget(EmiStack.of(slot.egg()), slot.x(), slot.y()) {
                    @Override
                    protected void addSlotTooltip(List<ClientTooltipComponent> list) {
                        List<TooltipLine> conditions = slot.getConditions();

                        if (!conditions.isEmpty()) {
                            list.add(TooltipUtils.createTooltip(conditions));
                        }

                        super.addSlotTooltip(list);
                    }
                };

                widget.recipeContext(this);
                widgets.add(widget);
            } else {
                widgets.add(new SlotWidget(EmiStack.EMPTY, slot.x(), slot.y()) {
                    @Override
                    public void drawOverlay(PoseStack pose, int mouseX, int mouseY, float delta) {
                        GuiGraphics draw = new GuiGraphics(pose);
                        GenericUtils.renderUnknownSpawnEgg(draw, slot.x(), slot.y());
                        super.drawOverlay(pose, mouseX, mouseY, delta);
                    }

                    @Override
                    public List<ClientTooltipComponent> getTooltip(int mouseX, int mouseY) {
                        return List.of(TooltipUtils.createTooltip(slot.getTooltip()));
                    }
                });
            }
        }

        return widgets;
    }

    @Override
    IWidget getRootWidget(IWidgetUtils utils, IDataNode entry, RelativeRect rect, int maxWidth) {
        return new BiomeWidget(utils, entry, rect, maxWidth);
    }

    private static int computeHeaderHeight(IDataNode biomeNode) {
        return TITLE_HEIGHT + GenericUtils.getSpawnSlotsHeight(biomeNode, CATEGORY_WIDTH);
    }
}
