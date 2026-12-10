package com.yanny.alicompat.compat.hybridaquatic;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IItemNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Modification;
import com.yanny.ali.api.Prob;
import com.yanny.ali.language.Lang;
import com.yanny.ali.plugin.common.ModelNodeBuilder;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.nodes.LootPoolNode;
import com.yanny.ali.plugin.common.nodes.ReferenceNode;
import com.yanny.ali.plugin.glm.GlobalLootModifierUtils;
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.ali.plugin.glm.LootPage;
import com.yanny.ali.plugin.glm.Verdict;
import com.yanny.ali.plugin.server.GenericTooltipUtils;
import com.yanny.ali.plugin.server.TooltipUtils;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IGlobalLootModifierAccessor;
import com.yanny.alicompat.accessor.IPageResolverAccessor;
import dev.hybridlabs.aquatic.loot.HAGlobalLootModifier;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

public class HAGlobalLootModifierAccessor extends BaseAccessor<HAGlobalLootModifier> implements IGlobalLootModifierAccessor, IPageResolverAccessor {
    @FieldAccessor
    protected LootItemCondition[] conditions;

    public HAGlobalLootModifierAccessor(HAGlobalLootModifier parent) {
        super(parent);
    }

    @Override
    public Optional<IPageLootModifier> getLootModifier(IServerUtils utils) {
        Prob replaced = Prob.constant(1 - parent.getChance());

        return Optional.of(GlobalLootModifierUtils.getLootModifier(utils, parent, Arrays.asList(conditions),
                (page, c) -> List.of(new Modification.Replace(Prob.and(List.of(NodeUtils.getProbability(utils, c), replaced)),
                        (itemStack) -> itemStack.is(parent.getItem_tag()),
                        (original, chance) -> getTablesNode(utils, c, original, chance)))));
    }

    @NotNull
    @Override
    public Verdict test(IServerUtils ignoredUtils, LootPage page) {
        return GlobalLootModifierUtils.testTable(page, parent.getTarget()::equals, true);
    }

    @NotNull
    private IDataNode getTablesNode(IServerUtils utils, List<LootItemCondition> conditions, IDataNode original, LootChance chance) {
        List<LootItemCondition> allConditions = original instanceof IItemNode node ? Stream.concat(conditions.stream(), node.getConditions().stream()).toList() : conditions;
        List<LootModel> tables = parent.getTables().unwrap().stream()
                .map((table) -> NodeUtils.getReferenceModel(utils, table.getData(), Prob.ALWAYS, NumberExpr.constant(table.getWeight().asInt()), List.of(), allConditions,
                        (tableChance, node) -> getTableNode(utils, allConditions, tableChance, node)))
                .map((table) -> scaled(table, chance.chance()))
                .toList();
        LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, tables,
                (children) -> new LootPoolNode(children, TooltipUtils.getLootPoolTooltip(LootCount.of(NumberExpr.constant(1))).build()));

        return ModelNodeBuilder.build(new LootModel.Table(List.of(pool), (pools) -> pools.get(0)));
    }

    @NotNull
    private static LootModel scaled(LootModel model, LootCount factor) {
        if (model instanceof LootModel.Leaf leaf) {
            return new LootModel.Leaf(leaf.guard(), leaf.weight(), leaf.multiplicity(), leaf.item(), leaf.count(), (chance) -> leaf.factory().create(scaled(chance, factor)));
        } else if (model instanceof LootModel.SubTable subTable) {
            return new LootModel.SubTable(subTable.guard(), subTable.weight(), scaled(subTable.table(), factor), subTable.id(),
                    (chance, node) -> subTable.factory().create(scaled(chance, factor), node));
        } else if (model instanceof LootModel.Modified modified) {
            return new LootModel.Modified(modified.guard(), (LootModel.Leaf) scaled(modified.effect(), factor), scaled(modified.original(), factor), modified.factory());
        }

        LootModel.Composite composite = (LootModel.Composite) model;

        return new LootModel.Composite(composite.mode(), composite.guard(), composite.children().stream().map((c) -> scaled(c, factor)).toList(), composite.factory());
    }

    @NotNull
    private static LootModel.Table scaled(LootModel.Table table, LootCount factor) {
        List<LootModel.Pool> pools = table.pools().stream()
                .map((pool) -> new LootModel.Pool(pool.guard(), pool.rolls(), pool.entries().stream().map((e) -> scaled(e, factor)).toList(), pool.factory()))
                .toList();

        return new LootModel.Table(pools, table.factory());
    }

    @NotNull
    private static LootChance scaled(LootChance chance, LootCount factor) {
        LootCount perRoll = chance.perRoll() != null ? scaled(chance.perRoll(), factor) : null;
        LootCount each = chance.each() != null ? scaled(chance.each(), factor) : null;

        return new LootChance(scaled(chance.chance(), factor), perRoll, null, each);
    }

    @NotNull
    private static LootCount scaled(LootCount chance, LootCount factor) {
        List<TooltipNode> conditions = Stream.concat(factor.conditions().stream(), chance.conditions().stream()).toList();

        return new LootCount(product(factor.value(), chance.value().shiftConditions(factor.conditions().size())), conditions);
    }

    @NotNull
    private static NumberExpr product(NumberExpr a, NumberExpr b) {
        if (a instanceof NumberExpr.Cond cond) {
            return NumberExpr.cond(cond.branches().stream().map((branch) -> new NumberExpr.Branch(branch.condition(), product(branch.value(), b))).toList(), product(cond.otherwise(), b));
        } else if (a instanceof NumberExpr.Lookup lookup) {
            return NumberExpr.lookup(lookup.index(), lookup.values().stream().map((v) -> product(v, b)).toList(), lookup.fallback() != null ? product(lookup.fallback(), b) : null);
        } else if (b instanceof NumberExpr.Cond || b instanceof NumberExpr.Lookup) {
            return product(b, a);
        }

        return NumberExpr.mul(a, b);
    }

    @NotNull
    private static IDataNode getTableNode(IServerUtils utils, List<LootItemCondition> conditions, LootChance chance, IDataNode table) {
        TooltipBuilder tooltip = TooltipBuilder.array((b) -> {
            b.add(TooltipBuilder.keyOnly(Lang.Group.ALL));
            b.add(TooltipUtils.getChanceTooltip(chance.chance()));
            b.add(TooltipUtils.getPerRollTooltip(chance));
            b.add(GenericTooltipUtils.getConditionsSectionTooltip(utils, conditions));
        });

        return new ReferenceNode(List.of(table), NodeUtils.toFloat(chance.chance().value()), tooltip.build());
    }
}
