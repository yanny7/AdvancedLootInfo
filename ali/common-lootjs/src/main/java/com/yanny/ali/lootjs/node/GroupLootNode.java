package com.yanny.ali.lootjs.node;

import com.almostreliable.lootjs.core.ILootHandler;
import com.almostreliable.lootjs.loot.action.AddLootAction;
import com.almostreliable.lootjs.loot.action.GroupedLootAction;
import com.almostreliable.lootjs.loot.action.WeightedAddLootAction;
import com.yanny.aci.CommonLogUtils;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IClientUtils;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.ListNode;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import com.yanny.ali.lootjs.LootJsPlugin;
import com.yanny.ali.lootjs.Utils;
import com.yanny.ali.lootjs.mixin.MixinCompositeLootAction;
import com.yanny.ali.lootjs.mixin.MixinGroupedLootAction;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

public class GroupLootNode extends ListNode {
    public static final ResourceLocation ID = new ResourceLocation(LootJsPlugin.ID, "grouped_loot");

    private static final Logger LOGGER = CommonLogUtils.getLogger(com.yanny.ali.Utils.MOD_ID);

    private final TooltipNode tooltip;

    public GroupLootNode(List<IDataNode> children, TooltipNode tooltip) {
        children.forEach(this::addChildren);
        this.tooltip = tooltip;
    }

    public GroupLootNode(IClientUtils utils, FriendlyByteBuf buf) {
        super(utils, buf);
        tooltip = utils.getTooltipCache().getNodeById(buf.readVarInt());
    }

    @Override
    public void encodeNode(IServerUtils utils, FriendlyByteBuf buf) {
        buf.writeVarInt(utils.getTooltipCache().getNodeId(tooltip));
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
    public static LootModel.Table getModel(IServerUtils utils, GroupedLootAction lootPool, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        MixinGroupedLootAction action = (MixinGroupedLootAction) lootPool;
        List<TooltipNode> rollConditions = new ArrayList<>();
        LootCount rolls = new LootCount(utils.convertIntNumber(utils, action.getNumberProvider(), rollConditions), rollConditions);
        TooltipNode tooltip = TooltipUtils.getLootPoolTooltip(rolls).build();
        List<ILootHandler> handlers = List.copyOf(((MixinCompositeLootAction) lootPool).getHandlers());
        List<LootItemCondition> groupConditions = new ArrayList<>(conditions);
        List<LootItemFunction> groupFunctions = new ArrayList<>();
        List<LootModel.Pool> pools = new ArrayList<>();

        for (int i = 0; i < handlers.size(); i++) {
            ILootHandler entry = handlers.get(i);

            if (Utils.collectHandler(entry, groupConditions, groupFunctions)) {
                continue;
            }

            List<LootItemFunction> entryFunctions = Stream.concat(Utils.withLaterFunctions(groupFunctions, handlers, i).stream(), functions.stream()).toList();
            List<LootItemCondition> entryConditions = List.copyOf(groupConditions);
            LootModel.Table content = null;

            if (entry instanceof AddLootAction addLootAction) {
                content = AddLootNode.getModel(utils, addLootAction, entryFunctions, entryConditions);
            } else if (entry instanceof WeightedAddLootAction weightedAddLootAction) {
                content = WeightedAddLootNode.getModel(utils, weightedAddLootAction, entryFunctions, entryConditions);
            } else {
                LOGGER.warn("Skipping loot action {} inside a LootJS pool, only added loot is shown there", entry.getClass().getCanonicalName());
            }

            if (content != null) {
                Prob guard = NodeUtils.getProbability(utils, entryConditions.subList(conditions.size(), entryConditions.size()));
                LootModel.SubTable subTable = new LootModel.SubTable(guard, NumberExpr.constant(1), content, null, (chance, node) -> node);

                pools.add(new LootModel.Pool(Prob.ALWAYS, List.of(subTable), (children) -> children.get(0)));
            }
        }

        LootModel.Table group = new LootModel.Table(pools, (children) -> new GroupLootNode(children, tooltip));
        LootModel.SubTable rolled = new LootModel.SubTable(Prob.ALWAYS, NumberExpr.constant(1), group, null, (chance, node) -> node);

        return new LootModel.Table(List.of(new LootModel.Pool(Prob.ALWAYS, rolls, List.of(rolled), (children) -> children.get(0))), (children) -> children.get(0));
    }
}
