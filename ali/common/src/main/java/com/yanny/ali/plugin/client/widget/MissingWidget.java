package com.yanny.ali.plugin.client.widget;

import com.yanny.aci.api.IWidget;
import com.yanny.aci.api.RelativeRect;
import com.yanny.aci.api.WidgetDirection;
import com.yanny.aci.compatibility.GuiGraphics;
import com.yanny.aci.tooltip.CoreTooltipUtils;
import com.yanny.aci.tooltip.TooltipLine;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IWidgetUtils;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.client.TooltipUtils;
import com.yanny.ali.plugin.client.WidgetUtils;
import com.yanny.ali.plugin.common.nodes.MissingReferenceNode;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class MissingWidget implements IWidget {
    private final List<TooltipLine> components;
    private final RelativeRect bounds;
    private final IWidget widget;

    public MissingWidget(IWidgetUtils ignoredUtils, IDataNode entry, RelativeRect rect, int ignoredMaxWidth) {
        bounds = rect;
        bounds.setDimensions(18, 18);
        components = new ArrayList<>();
        widget = WidgetUtils.getMissingWidget(rect);

        if (!(entry instanceof MissingReferenceNode)) {
            components.add(TooltipLine.text(Component.translatable(Lang.Group.MISSING.singular())));
        }

        components.addAll(CoreTooltipUtils.toLines(entry.getTooltip(), 0, false, TooltipUtils.getStyle(), TooltipUtils.getNumberOptions()));
    }

    public MissingWidget(RelativeRect rect) {
        bounds = rect;
        bounds.setDimensions(18, 18);
        components = List.of(TooltipLine.text(Component.translatable(Lang.Group.MISSING.singular())));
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
        return components;
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        widget.render(guiGraphics, mouseX, mouseY);
    }
}
