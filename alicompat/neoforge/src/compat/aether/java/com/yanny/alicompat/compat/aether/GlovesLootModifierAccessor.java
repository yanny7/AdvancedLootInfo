package com.yanny.alicompat.compat.aether;

import com.aetherteam.aether.loot.modifiers.GlovesLootModifier;
import com.yanny.aci.api.NumberExpr;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.Modification;
import com.yanny.ali.api.Prob;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.glm.GlobalLootModifierUtils;
import com.yanny.ali.plugin.glm.IPageLootModifier;
import com.yanny.alicompat.accessor.BaseAccessor;
import com.yanny.alicompat.accessor.FieldAccessor;
import com.yanny.alicompat.accessor.GlmNodeUtils;
import com.yanny.alicompat.accessor.IGlobalLootModifierAccessor;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

public class GlovesLootModifierAccessor extends BaseAccessor<GlovesLootModifier> implements IGlobalLootModifierAccessor {
    private static final float GLOVES_CHANCE = 0.25F;

    @FieldAccessor
    protected LootItemCondition[] conditions;

    public GlovesLootModifierAccessor(GlovesLootModifier parent) {
        super(parent);
    }

    @NotNull
    @Override
    public Optional<IPageLootModifier> getLootModifier(IServerUtils utils) {
        List<LootItemCondition> conditionList = Arrays.asList(conditions);

        return Optional.of(GlobalLootModifierUtils.getLootModifier(utils, parent, conditionList,
                (page, c) -> List.of(new Modification.Replace(NodeUtils.getProbability(utils, c), Prob.constant(GLOVES_CHANCE),
                        (itemStack) -> itemStack.getItem() instanceof ArmorItem armorItem && armorItem.getMaterial().equals(parent.armorMaterial),
                        (original, chance) -> GlmNodeUtils.replacedNode(utils, AetherNodeUtils.withChance(c, GLOVES_CHANCE), original, chance, parent.glovesStack, NumberExpr.constant(1))))));
    }
}
