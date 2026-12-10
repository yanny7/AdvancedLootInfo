package com.yanny.alicompat.compat.aether;

import com.aetherteam.aether.AetherTags;
import com.aetherteam.aether.loot.modifiers.DoubleDropsModifier;
import com.yanny.aci.api.NumberExpr;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.plugin.glm.GlobalLootModifierUtils;
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.IGlobalLootModifierAccessor;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public class DoubleDropsModifierAccessor extends BaseAccessor<DoubleDropsModifier> implements IGlobalLootModifierAccessor {
    @FieldAccessor
    protected LootItemCondition[] conditions;

    public DoubleDropsModifierAccessor(DoubleDropsModifier parent) {
        super(parent);
    }

    @NotNull
    @Override
    public Optional<IPageLootModifier> getLootModifier(IServerUtils utils) {
        List<LootItemCondition> conditionList = Arrays.asList(conditions);

        return Optional.of(GlobalLootModifierUtils.getLootModifier(utils, parent, conditionList,
                (page, c) -> List.of(AetherNodeUtils.counted(utils, c, (itemStack) -> !itemStack.is(AetherTags.Items.NO_SKYROOT_DOUBLE_DROPS),
                        (count) -> NumberExpr.mul(count, NumberExpr.constant(2))))));
    }
}
