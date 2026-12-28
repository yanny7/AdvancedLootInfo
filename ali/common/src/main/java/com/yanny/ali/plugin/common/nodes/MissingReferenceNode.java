package com.yanny.ali.plugin.common.nodes;

import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.Utils;
import com.yanny.ali.api.IClientUtils;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;

public class MissingReferenceNode extends MissingNode {
    public static final Identifier ID = Utils.modLoc("missing_reference");

    public MissingReferenceNode(TooltipNode tooltip) {
        super(tooltip);
    }

    public MissingReferenceNode(IClientUtils utils, RegistryFriendlyByteBuf buf) {
        super(utils, buf);
    }

    @NotNull
    @Override
    public Identifier getId() {
        return ID;
    }
}
