package com.yanny.ali.lootjs.node;

import com.almostreliable.lootjs.core.LootEntry;
import com.almostreliable.lootjs.loot.action.AddLootAction;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IClientUtils;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.ListNode;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import com.yanny.ali.lootjs.LootJsPlugin;
import com.yanny.ali.lootjs.Utils;
import com.yanny.ali.lootjs.mixin.MixinAddLootAction;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class AddLootNode extends ListNode {
    public static final ResourceLocation ID = new ResourceLocation(LootJsPlugin.ID, "add_loot");

    private final TooltipNode tooltip;
    private final AddLootAction.AddType addType;

    public AddLootNode(List<IDataNode> children, AddLootAction.AddType addType) {
        children.forEach(this::addChildren);
        this.addType = addType;
        tooltip = switch (addType) {
            case DEFAULT -> TooltipUtils.getGroupTooltip().build();
            case SEQUENCE -> TooltipUtils.getSequentialTooltip().build();
            case ALTERNATIVES -> TooltipUtils.getAlternativesTooltip().build();
        };
    }

    public AddLootNode(IClientUtils utils, FriendlyByteBuf buf) {
        super(utils, buf);
        tooltip = utils.getTooltipCache().getNodeById(buf.readVarInt());
        addType = buf.readEnum(AddLootAction.AddType.class);
    }

    public AddLootAction.AddType getAddType() {
        return addType;
    }

    @Override
    public void encodeNode(IServerUtils utils, FriendlyByteBuf buf) {
        buf.writeVarInt(utils.getTooltipCache().getNodeId(tooltip));
        buf.writeEnum(addType);
    }

    @NotNull
    @Override
    public TooltipNode getTooltip() {
        return tooltip;
    }

    @NotNull
    @Override
    public ResourceLocation getId() {
        return ID;
    }

    @NotNull
    public static LootModel.Table getModel(IServerUtils utils, AddLootAction lootAction, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        MixinAddLootAction action = (MixinAddLootAction) lootAction;
        AddLootAction.AddType addType = action.getType();
        List<LootModel.Pool> pools = new ArrayList<>();
        List<Prob> earlier = new ArrayList<>();

        for (LootEntry entry : action.getEntries()) {
            Prob own = Utils.getEntryProbability(utils, entry);
            List<Prob> terms = new ArrayList<>();

            if (addType == AddLootAction.AddType.SEQUENCE) {
                terms.addAll(earlier);
            } else if (addType == AddLootAction.AddType.ALTERNATIVES) {
                earlier.forEach((p) -> terms.add(Prob.not(p)));
            }

            terms.add(own);
            earlier.add(own);

            LootModel.Leaf leaf = Utils.getEntryLeaf(utils, entry, Prob.and(terms), NumberExpr.constant(1), functions, conditions);

            pools.add(new LootModel.Pool(Prob.ALWAYS, List.of(leaf), (children) -> children.get(0)));
        }

        return new LootModel.Table(pools, (children) -> new AddLootNode(children, addType));
    }
}
