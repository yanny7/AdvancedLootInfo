package com.yanny.ali.plugin.glm;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.yanny.aci.CommonLogUtils;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.language.CoreLang;
import com.yanny.aci.tooltip.CoreTooltipUtils;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.Utils;
import com.yanny.ali.api.IOperation;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Modification;
import com.yanny.ali.api.Prob;
import com.yanny.ali.plugin.common.nodes.GlobalLootModifierNode;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.advancements.critereon.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.PredicateManager;
import net.minecraft.world.level.storage.loot.parameters.LootContextParam;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSet;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.AlternativeLootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.DamageSourceCondition;
import net.minecraft.world.level.storage.loot.predicates.InvertedLootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemBlockStatePropertyCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.LootItemEntityPropertyCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public class GlobalLootModifierUtils {
    private static final Logger LOGGER = CommonLogUtils.getLogger(Utils.MOD_ID);
    private static final String CONDITIONS_KEY = "conditions";
    private static final Map<IGlobalLootModifierWrapper, Optional<TooltipNode>> SERIALIZED_TOOLTIPS = Collections.synchronizedMap(new IdentityHashMap<>());

    @NotNull
    public static IPageLootModifier getLootModifier(IServerUtils utils, @Nullable Object modifier, List<LootItemCondition> conditions,
                                                    BiFunction<LootPage, List<LootItemCondition>, List<IOperation>> operationSupplier) {
        return getLootModifier(utils, modifier, conditions, operationSupplier, (page, c) -> List.of());
    }

    @NotNull
    public static IPageLootModifier getModifyingLootModifier(IServerUtils utils, @Nullable Object modifier, List<LootItemCondition> conditions,
                                                             BiFunction<LootPage, List<LootItemCondition>, List<Modification>> modificationSupplier) {
        return getLootModifier(utils, modifier, conditions, (page, c) -> List.of(), modificationSupplier);
    }

    @NotNull
    private static IPageLootModifier getLootModifier(IServerUtils utils, @Nullable Object modifier, List<LootItemCondition> conditions,
                                                     BiFunction<LootPage, List<LootItemCondition>, List<IOperation>> operationSupplier,
                                                     BiFunction<LootPage, List<LootItemCondition>, List<Modification>> modificationSupplier) {
        List<Object> terms = Stream.concat(Stream.ofNullable(modifier), conditions.stream()).toList();
        int conditionOffset = terms.size() - conditions.size();
        // evaluation order is mutated by every test, so a modifier must not be tested from several threads at once
        int[] order = IntStream.range(0, terms.size()).toArray();

        return new IPageLootModifier() {
            @NotNull
            @Override
            public PageMatch test(LootPage page) {
                boolean[] explained = new boolean[conditions.size()];
                int explainedCount = 0;
                Match result = Match.UNKNOWN;

                for (int i = 0; i < order.length; i++) {
                    int index = order[i];
                    Verdict verdict = utils.testPage(utils, terms.get(index), page);

                    if (verdict.match() == Match.NO) {
                        System.arraycopy(order, 0, order, 1, i);
                        order[0] = index;
                        return PageMatch.NO;
                    } else if (verdict.match() == Match.YES) {
                        result = Match.YES;
                    }

                    if (index >= conditionOffset && verdict.explained()) {
                        explained[index - conditionOffset] = true;
                        explainedCount++;
                    }
                }

                return new PageMatch(result, getUnexplained(conditions, explained, explainedCount));
            }

            @NotNull
            @Override
            public List<IOperation> getOperations(LootPage page, PageMatch match) {
                return operationSupplier.apply(page, match.unexplained());
            }

            @NotNull
            @Override
            public List<Modification> getModifications(LootPage page, PageMatch match) {
                return modificationSupplier.apply(page, match.unexplained());
            }
        };
    }

    public static Optional<IPageLootModifier> getMissingGlobalLootModifier(IServerUtils utils, IGlobalLootModifierWrapper modifier) {
        if (modifier.isLootModifier()) {
            return Optional.of(new AutoDetected(getModifyingLootModifier(utils, modifier.getLootModifier(), modifier.getConditions(), (page, conditions) -> {
                TooltipNode fields = SERIALIZED_TOOLTIPS.computeIfAbsent(modifier, (m) -> getSerializedTooltip(utils, m)).orElseGet(() -> {
                    TooltipBuilder fieldsTooltip = utils.getValueTooltip(utils, modifier.getName()).add(CoreTooltipUtils.getClassTooltip(modifier.getLootModifier().getClass()));

                    TooltipUtils.addObjectFields(utils, fieldsTooltip, modifier.getLootModifier(), modifier.getLootModifierClass());
                    return fieldsTooltip.build(CoreLang.Utils.AUTO_DETECTED);
                });
                TooltipBuilder tooltip = TooltipBuilder.array((b) -> {
                    b.add(fields);
                    b.add(utils.getValueTooltip(utils, conditions));
                });
                GlobalLootModifierNode node = new GlobalLootModifierNode(tooltip.build());
                LootModel.Leaf leaf = new LootModel.Leaf(Prob.ALWAYS, NumberExpr.constant(1), 1, null, (chance, each) -> node);
                LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, List.of(leaf), (children) -> children.get(0));

                return List.of(new Modification.Add(Prob.ALWAYS, new LootModel.Table(List.of(pool), (pools) -> pools.get(0))));
            })));
        }

        return Optional.empty();
    }

    public static void clearCaches() {
        SERIALIZED_TOOLTIPS.clear();
    }

    @NotNull
    public static Verdict testPage(IServerUtils utils, Object value, LootPage page, @Nullable IPageResolver<Object> resolver,
                                   List<ILootContextPreparer> preparers, Function<ResourceLocation, LootItemCondition> predicates) {
        if (resolver != null) {
            Verdict verdict = resolver.test(utils, value, page);

            if (verdict != null) {
                return verdict;
            }
        }

        if (value instanceof PredicateManager.CompositePredicate allOf) {
            return testAllOf(utils, allOf.terms, page);
        } else if (value instanceof AlternativeLootItemCondition anyOf) {
            return testAnyOf(utils, anyOf.terms, page);
        } else if (value instanceof InvertedLootItemCondition inverted) {
            return invert(utils.testPage(utils, inverted.term, page));
        } else if (value instanceof LootItemCondition condition) {
            return LootContextProbe.probe(utils, condition, page, preparers, predicates);
        }

        return Verdict.UNKNOWN;
    }

    @NotNull
    public static ParamState getParamState(LootPage page, LootContextParam<?> param) {
        LootContextParamSet paramSet = page.paramSet();

        if (paramSet == LootContextParamSets.ALL_PARAMS) {
            return ParamState.GENERIC;
        } else if (!paramSet.isAllowed(param)) {
            return ParamState.DISALLOWED;
        }

        return paramSet.getRequired().contains(param) ? ParamState.REQUIRED : ParamState.OPTIONAL;
    }

    @NotNull
    public static Verdict testBlocks(LootPage page, Predicate<Block> matcher, boolean explained) {
        long matching = page.blocks().stream().filter(matcher).count();

        if (matching == 0) {
            return Verdict.NO;
        }

        return Verdict.yes(explained && matching == page.blocks().size());
    }

    @NotNull
    public static Verdict testEntityTypes(LootPage page, Predicate<EntityType<?>> matcher, boolean explained) {
        long matching = page.entityTypes().stream().filter(matcher).count();

        if (matching == 0) {
            return Verdict.NO;
        }

        return Verdict.yes(explained && matching == page.entityTypes().size());
    }

    @NotNull
    public static Verdict testTable(LootPage page, Predicate<ResourceLocation> matcher, boolean explained) {
        return matcher.test(page.tableId()) ? Verdict.yes(explained) : Verdict.NO;
    }

    @Nullable
    public static Verdict testBlockStateProperty(IServerUtils ignoredUtils, LootItemBlockStatePropertyCondition condition, LootPage page) {
        if (page.blocks().isEmpty()) {
            return null;
        }

        return testBlocks(page, condition.block::equals, condition.properties.properties.isEmpty());
    }

    @NotNull
    public static Verdict testEntityProperty(IServerUtils utils, LootItemEntityPropertyCondition condition, LootPage page) {
        EntityPredicate predicate = condition.predicate;

        if (predicate == EntityPredicate.ANY) {
            return Verdict.yes(true);
        } else if (utils.getParamState(page, condition.entityTarget.getParam()) == ParamState.DISALLOWED) {
            return Verdict.NO;
        } else if (condition.entityTarget != LootContext.EntityTarget.THIS || page.entityTypes().isEmpty()) {
            return Verdict.UNKNOWN;
        }

        List<Verdict> parts = new ArrayList<>();

        if (predicate.entityType != EntityTypePredicate.ANY) {
            parts.add(testEntityTypes(page, predicate.entityType::matches, true));
        }

        if (predicate.subPredicate != EntitySubPredicate.ANY) {
            parts.add(Objects.requireNonNullElse(utils.testEntitySubPredicate(utils, predicate.subPredicate, page), Verdict.UNKNOWN));
        }

        if (hasUntestableParts(predicate)) {
            parts.add(Verdict.UNKNOWN);
        }

        return combineParts(parts);
    }

    @Nullable
    public static Verdict testDamageSource(IServerUtils utils, DamageSourceCondition ignoredCondition, LootPage page) {
        return utils.getParamState(page, LootContextParams.DAMAGE_SOURCE) == ParamState.DISALLOWED ? Verdict.NO : null;
    }

    @NotNull
    private static Optional<TooltipNode> getSerializedTooltip(IServerUtils utils, IGlobalLootModifierWrapper modifier) {
        try {
            TooltipBuilder tooltip = utils.getValueTooltip(utils, modifier.getName()).add(CoreTooltipUtils.getClassTooltip(modifier.getLootModifier().getClass()));
            JsonElement json = modifier.serialize();

            if (json instanceof JsonObject object && object.has(CONDITIONS_KEY)) {
                JsonObject copy = object.deepCopy();

                copy.remove(CONDITIONS_KEY);
                json = copy;
            }

            tooltip.add(TooltipUtils.getJsonTooltip(utils, json));
            return Optional.of(tooltip.build(CoreLang.Utils.AUTO_DETECTED));
        } catch (Throwable e) {
            if (utils.getConfiguration().logMoreStatistics) {
                LOGGER.warn("Failed to get GLM info from serialized data for {}", modifier.getName(), e);
            }

            return Optional.empty();
        }
    }

    @NotNull
    private static List<LootItemCondition> getUnexplained(List<LootItemCondition> conditions, boolean[] explained, int explainedCount) {
        if (explainedCount == 0) {
            return conditions;
        } else if (explainedCount == conditions.size()) {
            return List.of();
        }

        List<LootItemCondition> unexplained = new ArrayList<>(conditions.size() - explainedCount);

        for (int i = 0; i < conditions.size(); i++) {
            if (!explained[i]) {
                unexplained.add(conditions.get(i));
            }
        }

        return unexplained;
    }

    @NotNull
    private static Verdict testAllOf(IServerUtils utils, LootItemCondition[] terms, LootPage page) {
        boolean allYes = true;
        boolean explained = true;

        for (LootItemCondition term : terms) {
            Verdict verdict = utils.testPage(utils, term, page);

            if (verdict.match() == Match.NO) {
                return Verdict.NO;
            }

            allYes &= verdict.match() == Match.YES;
            explained &= verdict.explained();
        }

        return allYes ? Verdict.yes(explained) : Verdict.UNKNOWN;
    }

    @NotNull
    private static Verdict testAnyOf(IServerUtils utils, LootItemCondition[] terms, LootPage page) {
        boolean anyYes = false;
        boolean allNo = true;
        boolean explained = true;

        for (LootItemCondition term : terms) {
            Verdict verdict = utils.testPage(utils, term, page);

            anyYes |= verdict.match() == Match.YES;
            allNo &= verdict.match() == Match.NO;
            explained &= verdict.explained();
        }

        if (anyYes) {
            return Verdict.yes(explained);
        }

        return allNo ? Verdict.NO : Verdict.UNKNOWN;
    }

    @NotNull
    private static Verdict invert(Verdict verdict) {
        return switch (verdict.match()) {
            case YES -> verdict.explained() ? Verdict.NO : Verdict.UNKNOWN;
            case NO -> Verdict.yes(false);
            case UNKNOWN -> Verdict.UNKNOWN;
        };
    }

    @NotNull
    private static Verdict combineParts(List<Verdict> parts) {
        boolean anyYes = false;
        boolean explained = true;

        for (Verdict part : parts) {
            if (part.match() == Match.NO) {
                return Verdict.NO;
            }

            anyYes |= part.match() == Match.YES;
            explained &= part.explained();
        }

        if (anyYes || parts.isEmpty()) {
            return Verdict.yes(explained);
        }

        return Verdict.UNKNOWN;
    }

    private static boolean hasUntestableParts(EntityPredicate predicate) {
        return predicate.distanceToPlayer != DistancePredicate.ANY
                || predicate.location != LocationPredicate.ANY
                || predicate.steppingOnLocation != LocationPredicate.ANY
                || predicate.effects != MobEffectsPredicate.ANY
                || predicate.nbt != NbtPredicate.ANY
                || predicate.flags != EntityFlagsPredicate.ANY
                || predicate.equipment != EntityEquipmentPredicate.ANY
                || predicate.vehicle != EntityPredicate.ANY
                || predicate.passenger != EntityPredicate.ANY
                || predicate.targetedEntity != EntityPredicate.ANY
                || predicate.team != null;
    }

    private record AutoDetected(IPageLootModifier delegate) implements IPageLootModifier {
        @NotNull
        @Override
        public PageMatch test(LootPage page) {
            return delegate.test(page);
        }

        @NotNull
        @Override
        public List<IOperation> getOperations(LootPage page, PageMatch match) {
            return delegate.getOperations(page, match);
        }

        @NotNull
        @Override
        public List<Modification> getModifications(LootPage page, PageMatch match) {
            return delegate.getModifications(page, match);
        }

        @Override
        public boolean isAutoDetected() {
            return true;
        }
    }
}
