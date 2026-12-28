package com.yanny.ali.plugin.client.widget;

import com.yanny.aci.api.IWidget;
import com.yanny.aci.api.RelativeRect;
import com.yanny.aci.api.WidgetDirection;
import com.yanny.aci.tooltip.CoreTooltipUtils;
import com.yanny.aci.tooltip.TooltipLine;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IWidgetUtils;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.client.TooltipUtils;
import com.yanny.ali.plugin.client.WidgetUtils;
import com.yanny.ali.plugin.common.nodes.MissingReferenceNode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class MissingWidget implements IWidget {
    private final List<TooltipNode> tooltips;
    private final boolean isUnsupported;
    private final RelativeRect bounds;
    private final IWidget widget;

    public MissingWidget(IWidgetUtils ignoredUtils, IDataNode entry, RelativeRect rect, int ignoredMaxWidth) {
        bounds = rect;
        bounds.setDimensions(18, 18);
        tooltips = List.of(entry.getTooltip());
        isUnsupported = !(entry instanceof MissingReferenceNode);
        widget = WidgetUtils.getMissingWidget(rect);
    }

    public MissingWidget(RelativeRect rect) {
        bounds = rect;
        bounds.setDimensions(18, 18);
        tooltips = List.of();
        isUnsupported = true;
        widget = WidgetUtils.getMissingWidget(rect);
    }

    @NotNull
    @Override
    public RelativeRect getRect() {
        return bounds;
    }

    @NotNull
    @Override
    public WidgetDirection getDirection() {
        return WidgetDirection.HORIZONTAL;
    }

    @NotNull
    @Override
    public List<TooltipLine> getTooltipLines(int mouseX, int mouseY) {
        List<TooltipLine> lines = new ArrayList<>();

        if (isUnsupported) {
            lines.add(TooltipLine.text(Component.translatable(Lang.Group.MISSING.singular())));
        }

        lines.addAll(CoreTooltipUtils.toLines(tooltips, 0, Minecraft.getInstance().options.advancedItemTooltips, TooltipUtils.getStyle(), TooltipUtils.getNumberOptions()));
        return lines;
    }

    @Override
    public void render(GuiGraphicsExtractor guiGraphics, int mouseX, int mouseY) {
        widget.render(guiGraphics, mouseX, mouseY);
    }
}
