package com.yanny.ali.lootjs.widget;

import com.yanny.aci.api.IWidget;
import com.yanny.aci.api.RelativeRect;
import com.yanny.aci.api.WidgetDirection;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IWidgetUtils;
import com.yanny.ali.lootjs.node.IngredientNode;
import org.jetbrains.annotations.NotNull;

public class IngredientWidget implements IWidget {
    private final RelativeRect bounds;

    public IngredientWidget(IWidgetUtils utils, IDataNode entry, RelativeRect rect, int ignoredMaxWidth) {
        utils.addSlotWidget(((IngredientNode) entry).nodes(), rect);
        bounds = rect;
        bounds.setDimensions(18, 18);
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
}
