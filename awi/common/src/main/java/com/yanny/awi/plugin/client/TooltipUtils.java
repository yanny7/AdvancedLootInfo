package com.yanny.awi.plugin.client;

import com.yanny.aci.compatibility.ScrollableTooltip;
import com.yanny.aci.tooltip.NumberOptions;
import com.yanny.aci.tooltip.TooltipLine;
import com.yanny.aci.tooltip.TooltipStyle;
import com.yanny.awi.Utils;
import com.yanny.awi.manager.AwiClientRegistry;
import com.yanny.awi.manager.PluginManager;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public class TooltipUtils {
    @NotNull
    public static TooltipStyle getStyle() {
        AwiClientRegistry registry = PluginManager.getInstance().clientRegistry;

        if (registry == null) {
            return TooltipStyle.DEFAULT;
        }

        return registry.getConfiguration().tooltipColors.resolve(Utils.MOD_ID);
    }

    @NotNull
    public static NumberOptions getNumberOptions() {
        AwiClientRegistry registry = PluginManager.getInstance().clientRegistry;

        if (registry == null) {
            return NumberOptions.client(false);
        }

        return NumberOptions.client(registry.getConfiguration().showCharts);
    }

    @NotNull
    public static ScrollableTooltip createTooltip(List<TooltipLine> lines) {
        AwiClientRegistry registry = PluginManager.getInstance().clientRegistry;

        return new ScrollableTooltip(lines, registry == null || !registry.getConfiguration().disableTooltipScrolling);
    }
}
