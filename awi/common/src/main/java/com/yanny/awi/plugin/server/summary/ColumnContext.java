package com.yanny.awi.plugin.server.summary;

import net.minecraft.world.level.levelgen.VerticalAnchor;

public record ColumnContext(int minY, int height, int seaLevel) {
    public int resolveY(VerticalAnchor anchor) {
        return anchor.resolveY(new VerticalAnchor.Context(minY, height, seaLevel));
    }
}
