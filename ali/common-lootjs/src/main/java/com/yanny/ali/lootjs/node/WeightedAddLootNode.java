package com.yanny.ali.lootjs.node;

import com.almostreliable.lootjs.core.LootEntry;
import com.almostreliable.lootjs.loot.action.WeightedAddLootAction;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IClientUtils;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.ListNode;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import com.yanny.ali.language.Lang;
import com.yanny.ali.lootjs.LootJsPlugin;
import com.yanny.ali.lootjs.Utils;
import com.yanny.ali.lootjs.mixin.MixinWeightedAddLootAction;
import com.yanny.ali.lootjs.mixin.MixinWeightedRandomList;
import com.yanny.ali.plugin.server.LootCount;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.random.WeightedEntry;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

public class WeightedAddLootNode extends ListNode {
    public static final ResourceLocation ID = new ResourceLocation(LootJsPlugin.ID, "weighted_add_loot");

    private final TooltipNode tooltip;

    public WeightedAddLootNode(List<IDataNode> children, TooltipNode tooltip) {
        children.forEach(this::addChildren);
        this.tooltip = tooltip;
    }

    public WeightedAddLootNode(IClientUtils utils, FriendlyByteBuf buf) {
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
    public static LootModel.Table getModel(IServerUtils utils, WeightedAddLootAction lootAction, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        MixinWeightedAddLootAction action = (MixinWeightedAddLootAction) lootAction;
        //noinspection unchecked
        MixinWeightedRandomList<WeightedEntry.Wrapper<LootEntry>> weightedList = (MixinWeightedRandomList<WeightedEntry.Wrapper<LootEntry>>) action.getWeightedRandomList();
        List<LootModel> entries = new ArrayList<>();

        for (WeightedEntry.Wrapper<LootEntry> wrapper : weightedList.getAliItems()) {
            LootEntry entry = wrapper.getData();
            Prob own = Utils.getEntryProbability(utils, entry);
            NumberExpr weight = NumberExpr.constant(entry.getWeight());
            LootModel.Leaf leaf = Utils.getEntryLeaf(utils, entry, own, weight, functions, conditions);

            if (own.equals(Prob.ALWAYS)) {
                entries.add(leaf);
            } else {
                LootModel.Leaf failed = new LootModel.Leaf(Prob.ALWAYS, weight, 1, null, (chance, each) -> null);

                entries.add(new LootModel.Composite(LootModel.Mode.FIRST, Prob.ALWAYS, List.of(leaf, failed), (children) -> children.get(0)));
            }
        }

        TooltipNode tooltip = getTooltip(utils, action);
        LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, entries, (children) -> new WeightedAddLootNode(children, tooltip));

        return new LootModel.Table(List.of(pool), (pools) -> pools.get(0));
    }

    @NotNull
    public static TooltipNode getTooltip(IServerUtils utils, MixinWeightedAddLootAction action) {
        List<TooltipNode> rollConditions = new ArrayList<>();
        NumberExpr rolls = utils.convertIntNumber(utils, action.getNumberProvider(), rollConditions);

        return TooltipBuilder.array((b) -> {
            b.add(TooltipBuilder.keyOnly(Lang.Group.RANDOM));
            b.add(TooltipUtils.getRolls(new LootCount(rolls, rollConditions)));
            b.add(TooltipBuilder.value(action.getAllowDuplicateLoot()).build(Lang.Value.ALLOW_DUPLICATE_LOOT));
        }).build();
    }
}
