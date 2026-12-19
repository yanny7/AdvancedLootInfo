package com.yanny.ali.plugin.common.nodes;

import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.Utils;
import com.yanny.ali.api.IClientUtils;
import com.yanny.ali.api.IServerUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class EntityLootTableNode extends LootTableNode {
    public static final ResourceLocation ID = Utils.modLoc("entity_loot_table");

    private final List<Owner> owners;

    public EntityLootTableNode(LootTableNode node, List<Owner> owners) {
        super(node.nodes(), node.getTooltip());
        this.owners = List.copyOf(owners);
    }

    public EntityLootTableNode(IClientUtils utils, RegistryFriendlyByteBuf buf) {
        super(utils, buf);

        int count = buf.readVarInt();
        List<Owner> owners = new ArrayList<>(count);

        for (int i = 0; i < count; i++) {
            EntityType<?> entityType = BuiltInRegistries.ENTITY_TYPE.get(buf.readResourceLocation());

            owners.add(new Owner(entityType, utils.getTooltipCache().getNodeById(buf.readVarInt())));
        }

        this.owners = List.copyOf(owners);
    }

    @Override
    public void encodeNode(IServerUtils utils, RegistryFriendlyByteBuf buf) {
        super.encodeNode(utils, buf);
        buf.writeVarInt(owners.size());

        for (Owner owner : owners) {
            buf.writeResourceLocation(BuiltInRegistries.ENTITY_TYPE.getKey(owner.entityType()));
            buf.writeVarInt(utils.getTooltipCache().getNodeId(owner.infoTooltip()));
        }
    }

    @NotNull
    public List<Owner> getOwners() {
        return owners;
    }

    @NotNull
    @Override
    public ResourceLocation getId() {
        return ID;
    }

    public record Owner(EntityType<?> entityType, TooltipNode infoTooltip) {
    }
}
