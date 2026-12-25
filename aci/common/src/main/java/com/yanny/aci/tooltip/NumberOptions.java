package com.yanny.aci.tooltip;

import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;

public record NumberOptions(boolean showFormulas, boolean showCharts, Locale locale, boolean showMostLikely) {
    public static final NumberOptions DEFAULT = new NumberOptions(false, false, Locale.ROOT);

    public NumberOptions(boolean showFormulas, boolean showCharts, Locale locale) {
        this(showFormulas, showCharts, locale, true);
    }

    @NotNull
    public static NumberOptions client(boolean showCharts) {
        return client(showCharts, true);
    }

    @NotNull
    public static NumberOptions client(boolean showCharts, boolean showMostLikely) {
        Minecraft minecraft = Minecraft.getInstance();
        String[] code = minecraft.getLanguageManager().getSelected().getCode().split("_", 2);
        Locale locale = code.length == 2 ? new Locale(code[0], code[1]) : new Locale(code[0]);

        return new NumberOptions(minecraft.options.advancedItemTooltips, showCharts, locale, showMostLikely);
    }
}
