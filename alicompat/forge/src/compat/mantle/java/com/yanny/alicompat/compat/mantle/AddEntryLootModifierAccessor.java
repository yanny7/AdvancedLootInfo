package com.yanny.alicompat.compat.mantle;

import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Modification;
import com.yanny.ali.api.Prob;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.glm.GlobalLootModifierUtils;
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IGlobalLootModifierAccessor;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import slimeknights.mantle.loot.AddEntryLootModifier;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public class AddEntryLootModifierAccessor extends BaseAccessor<AddEntryLootModifier> implements IGlobalLootModifierAccessor {
    @FieldAccessor
    private LootPoolEntryContainer entry;

    @FieldAccessor
    private LootItemFunction[] functions;

    @FieldAccessor
    protected LootItemCondition[] conditions;

    public AddEntryLootModifierAccessor(AddEntryLootModifier parent) {
        super(parent);
    }

    public Optional<IPageLootModifier> getLootModifier(IServerUtils utils) {
        List<LootItemCondition> conditionList = Arrays.asList(conditions);

        return Optional.of(GlobalLootModifierUtils.getLootModifier(utils, parent, conditionList,
                (page, c) -> List.of(new Modification.Add(NodeUtils.getProbability(utils, c), getEntryModel(utils, c)))));
    }

    @NotNull
    private LootModel.Table getEntryModel(IServerUtils utils, List<LootItemCondition> conditions) {
        LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, List.of(utils.expandEntry(utils, entry, Arrays.asList(functions), conditions)), (children) -> children.get(0));

        return new LootModel.Table(List.of(pool), (pools) -> pools.get(0));
    }
}
