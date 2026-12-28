package com.yanny.ali.plugin.server;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.api.NumberFunctions;
import com.yanny.aci.manager.ManagedRegistry;
import com.yanny.aci.tooltip.TooltipBuilder;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.Utils;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.language.Lang;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantment;


import net.minecraft.world.level.storage.loot.IntLimit;
import net.minecraft.world.level.storage.loot.entries.UniformContainerBase;
import net.minecraft.world.level.storage.loot.entries.NestedLootTable;
import net.minecraft.world.level.storage.loot.functions.*;
import net.minecraft.world.level.storage.loot.predicates.*;
import net.minecraft.world.level.storage.loot.providers.number.floats.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.floats.ContextFloatProvider;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.Serializable;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Stream;

public class TooltipUtils {
    public static final Identifier LUCK = Utils.modLoc("luck");
    public static final Identifier STORAGE = Utils.modLoc("storage");
    public static final Identifier ENVIRONMENT_ATTRIBUTE = Utils.modLoc("environment_attribute");
    public static final Identifier ENCHANTMENT_LEVEL = Utils.modLoc("enchantment_level");
    public static final Identifier MAX_STACK = Utils.modLoc("max_stack");
    private static final Map<EnchantedItem, List<Holder<Enchantment>>> COMPATIBLE_ENCHANTMENTS = new HashMap<>();

    public static void clearCaches() {
        COMPATIBLE_ENCHANTMENTS.clear();
    }

    public static ItemStack getItemStack(IServerUtils utils, ItemStack itemStack, List<LootItemFunction> functions) {
        for (LootItemFunction function : functions) {
            itemStack = utils.applyItemStackModifier(utils, function, itemStack);
        }

        return itemStack;
    }

    @NotNull
    public static NumberExpr getEnchantedBonusChance(IServerUtils utils, LootItemRandomChanceWithEnchantedBonusCondition condition) {
        NumberExpr level = level(condition.enchantment());
        NumberExpr enchanted = utils.convertLevelBasedValue(utils, condition.enchantedChance(), level);

        return NumberExpr.lookup(level, List.of(NumberExpr.constant(condition.unenchantedChance())), enchanted);
    }

    @NotNull
    public static NumberExpr applySetCount(IServerUtils utils, SetItemCountFunction function, NumberExpr count, List<TooltipNode> conditions) {
        NumberExpr value = utils.convertContextInt(utils, function.count, conditions);

        return NumberExpr.max(NumberExpr.constant(0), function.add ? NumberExpr.add(count, value) : value);
    }

    @NotNull
    public static NumberExpr applyBonus(IServerUtils ignoredUtils, ApplyBonusCount function, NumberExpr count, List<TooltipNode> ignoredConditions) {
        NumberExpr level = level(function.enchantment);

        return switch (function.formula) {
            case ApplyBonusCount.OreDrops ignored ->
                    NumberExpr.mul(count, NumberExpr.max(NumberExpr.constant(1), NumberExpr.uniformInt(NumberExpr.constant(0), NumberExpr.add(level, NumberExpr.constant(1)))));
            case ApplyBonusCount.BinomialWithBonusCount(int extraRounds, float probability) ->
                    NumberExpr.add(count, NumberExpr.binomial(NumberExpr.add(level, NumberExpr.constant(extraRounds)), NumberExpr.constant(probability)));
            case ApplyBonusCount.UniformBonusCount(int bonusMultiplier) ->
                    NumberExpr.add(count, NumberExpr.uniformInt(NumberExpr.constant(0), NumberExpr.mul(NumberExpr.constant(bonusMultiplier), level)));
            default -> count;
        };
    }

    @NotNull
    public static NumberExpr applyLimitCount(IServerUtils utils, LimitCount function, NumberExpr count, List<TooltipNode> conditions) {
        return limit(utils, count, function.limit, conditions);
    }

    @NotNull
    public static NumberExpr applyDiscardItem(IServerUtils ignoredUtils, DiscardItem ignoredFunction, NumberExpr ignoredCount, List<TooltipNode> ignoredConditions) {
        return NumberExpr.constant(0);
    }

    @NotNull
    public static NumberExpr applyLootingEnchant(IServerUtils utils, EnchantedCountIncreaseFunction function, NumberExpr count, List<TooltipNode> conditions) {
        NumberExpr level = level(function.enchantment);
        NumberExpr bonus = NumberExpr.fn(NumberFunctions.ROUND, NumberExpr.mul(level, utils.convertContextFloat(utils, function.count, conditions)));
        NumberExpr result = NumberExpr.add(count, bonus);

        if (function.limit > 0) {
            return NumberExpr.lookup(level, List.of(count), NumberExpr.min(result, NumberExpr.constant(function.limit)));
        }

        return result;
    }

    @NotNull
    public static NumberExpr limit(IServerUtils utils, NumberExpr value, IntLimit range, List<TooltipNode> conditions) {
        NumberExpr min = range.min.map((m) -> utils.convertContextInt(utils, m, conditions)).orElse(null);
        NumberExpr max = range.max.map((m) -> utils.convertContextInt(utils, m, conditions)).orElse(null);

        if (min != null && max != null) {
            return NumberExpr.clamp(value, min, max);
        } else if (min != null) {
            return NumberExpr.max(value, min);
        } else if (max != null) {
            return NumberExpr.min(value, max);
        }

        return value;
    }

    @NotNull
    public static NumberExpr anyEnchantmentLevel(IServerUtils utils) {
        int maxLevel = utils.getServerLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).listElements()
                .mapToInt((holder) -> holder.value().getMaxLevel())
                .max()
                .orElse(1);

        return new NumberExpr.Var(ENCHANTMENT_LEVEL, List.of(), 1, maxLevel);
    }

    @NotNull
    public static NumberExpr level(Holder<Enchantment> enchantment) {
        String id = enchantment.unwrapKey().map((key) -> key.identifier().toString()).orElse("?");

        return NumberExpr.level(id, enchantment.value().getMaxLevel());
    }

    @NotNull
    public static NumberExpr conditional(IServerUtils utils, NumberExpr original, NumberExpr modified, Holder<LootItemCondition> predicate, List<TooltipNode> conditions) {
        List<LootItemCondition> predicates = predicate.isBound() ? List.of(predicate.value()) : List.of();
        OptionalDouble probability = randomProbability(utils, predicates);

        if (probability.isPresent()) {
            return weighted(probability.getAsDouble(), modified, original);
        }

        return NumberExpr.cond(List.of(new NumberExpr.Branch(addConditionTooltip(utils, predicates, conditions), modified)), original);
    }

    @NotNull
    public static OptionalDouble randomProbability(IServerUtils utils, List<LootItemCondition> predicates) {
        List<LootItemCondition> leaves = predicates.stream().flatMap((c) -> utils.unwrapCondition(utils, c).stream()).toList();

        if (!leaves.stream().allMatch(TooltipUtils::isConstantRandomChance)) {
            return OptionalDouble.empty();
        }

        double probability = 1;

        for (LootItemCondition leaf : leaves) {
            probability *= ((ConstantValue) ((LootItemRandomChanceCondition) leaf).chance().value()).value();
        }

        return OptionalDouble.of(probability);
    }

    @NotNull
    public static NumberExpr weighted(double probability, NumberExpr passed, NumberExpr failed) {
        if (probability >= 1) {
            return passed;
        } else if (probability <= 0) {
            return failed;
        }

        return NumberExpr.weighted(List.of(new NumberExpr.WeightedEntry(probability, passed), new NumberExpr.WeightedEntry(1 - probability, failed)));
    }

    public static int addConditionTooltip(IServerUtils utils, List<LootItemCondition> predicates, List<TooltipNode> conditions) {
        TooltipNode condition;

        if (predicates.size() == 1) {
            condition = utils.getConditionTooltip(utils, predicates.get(0)).build();
        } else {
            condition = TooltipBuilder.array((b) -> predicates.forEach((p) -> b.add(utils.getConditionTooltip(utils, p)))).build();
        }

        if (condition == TooltipNode.empty()) {
            return -1;
        }

        conditions.add(condition);
        return conditions.size() - 1;
    }

    public static boolean isConditional(LootItemConditionalFunction function) {
        return function.condition.isPresent();
    }

    private static boolean isConstantRandomChance(LootItemCondition condition) {
        return condition instanceof LootItemRandomChanceCondition(Holder<ContextFloatProvider> chance) && chance.isBound() && chance.value() instanceof ConstantValue;
    }

    @NotNull
    public static NumberExpr rolls(IServerUtils utils, Holder<ContextIntProvider> rolls, Holder<ContextFloatProvider> bonusRolls, List<TooltipNode> conditions) {
        return luckBased(utils.convertContextInt(utils, rolls, conditions), utils.convertContextFloat(utils, bonusRolls, conditions));
    }

    @NotNull
    public static TooltipBuilder getNumberTooltip(IServerUtils utils, Holder<ContextFloatProvider> provider) {
        return getNumberTooltip((c) -> utils.convertContextFloat(utils, provider, c));
    }

    @NotNull
    public static TooltipBuilder getIntNumberTooltip(IServerUtils utils, Holder<ContextIntProvider> provider) {
        return getNumberTooltip((c) -> utils.convertContextInt(utils, provider, c));
    }

    @NotNull
    public static NumberExpr luckBased(NumberExpr base, NumberExpr bonus) {
        if (bonus instanceof NumberExpr.Const(double value) && value == 0) {
            return base;
        }

        return NumberExpr.max(NumberExpr.constant(0), NumberExpr.add(base, NumberExpr.fn(NumberFunctions.FLOOR, NumberExpr.mul(bonus, luck()))));
    }

    @NotNull
    public static NumberExpr.Var luck() {
        return new NumberExpr.Var(LUCK, List.of(), -1, 4);
    }

    @NotNull
    public static NumberExpr.Var maxStack() {
        return new NumberExpr.Var(MAX_STACK, List.of(), 1, Double.POSITIVE_INFINITY);
    }

    @NotNull
    public static List<LootItemCondition> unwrapAllOf(IServerUtils ignoredUtils, AllOfCondition condition) {
        return condition.terms.stream().filter(Holder::isBound).map(Holder::value).toList();
    }

    @Nullable
    public static List<LootItemFunction> unwrapFunctionSequence(IServerUtils ignoredUtils, SequenceFunction function) {
        if (isConditional(function)) {
            return null;
        }

        return function.functions.stream().filter(Holder::isBound).map(Holder::value).toList();
    }

    @NotNull
    public static ItemStack applyEnchantRandomlyItemStackModifier(IServerUtils utils, EnchantRandomlyFunction function, ItemStack itemStack) {
        if (function.condition.isEmpty()) {
            boolean isBook = itemStack.is(Items.BOOK);
            boolean compatible = !isBook && function.onlyCompatible;
            List<Holder<Enchantment>> candidates = compatible ? getCompatibleEnchantments(utils, function, itemStack) : getEnchantments(utils, function).toList();

            if (!candidates.isEmpty()) {
                Holder<Enchantment> first = candidates.getFirst();

                if (isBook) {
                    itemStack = Items.ENCHANTED_BOOK.getDefaultInstance();
                }

                if (candidates.size() == 1 && first.value().getMinLevel() == first.value().getMaxLevel()) {
                    itemStack.enchant(first, first.value().getMaxLevel());
                } else if (!isBook) {
                    itemStack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
                }
            }
        }

        return itemStack;
    }

    @NotNull
    public static ItemStack applyEnchantWithLevelsItemStackModifier(IServerUtils ignoredUtils, EnchantWithLevelsFunction function, ItemStack itemStack) {
        if (itemStack.isEnchantable() && function.condition.isEmpty()) {
            if (itemStack.is(Items.BOOK)) {
                itemStack = Items.ENCHANTED_BOOK.getDefaultInstance();
            } else {
                itemStack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            }
        }

        return itemStack;
    }

    public static ItemStack applySetAttributesItemStackModifier(IServerUtils ignoredUtils, SetAttributesFunction function, ItemStack itemStack) {
        if (function.condition.isEmpty()) {
            if (function.replace) {
                itemStack.set(DataComponents.ATTRIBUTE_MODIFIERS, updateModifiers(function.modifiers, ItemAttributeModifiers.EMPTY));
            } else {
                itemStack.update(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY, (modifiers) -> updateModifiers(function.modifiers, modifiers));
            }
        }

        return itemStack;
    }

    public static ItemStack applySetNameItemStackModifier(IServerUtils ignoredUtils, SetNameFunction function, ItemStack itemStack) {
        if (function.condition.isEmpty() && function.name.isPresent()) {
            itemStack.set(function.target.component(), function.name.get());
        }

        return itemStack;
    }

    @NotNull
    public static ItemStack applySetEnchantmentsItemStackModifier(IServerUtils ignoredUtils, SetEnchantmentsFunction function, ItemStack itemStack) {
        if (itemStack.isEnchantable() && function.condition.isEmpty()) {
            if (itemStack.is(Items.BOOK)) {
                itemStack = Items.ENCHANTED_BOOK.getDefaultInstance();
            } else {
                itemStack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            }
        }

        return itemStack;
    }

    public static ItemStack applyItemStackModifier(IServerUtils ignoredUtils, LootItemFunction function, ItemStack itemStack) {
        if (function instanceof LootItemConditionalFunction conditional && conditional.condition.isPresent()) {
            return itemStack;
        }

        itemStack = function.apply(itemStack, null);
        return itemStack;
    }

    public static void addObjectFields(IServerUtils utils, TooltipBuilder tooltip, Object object, Class<?> baseClass) {
        if (object.getClass().isEnum()) {
            return;
        }

        List<Field> fields = TooltipUtils.getAllFields(object.getClass(), baseClass);
        List<Field> names = fields.stream().filter((f) -> !Modifier.isStatic(f.getModifiers())).toList();

        names.forEach((f) -> {
            if (f.isSynthetic()) {
                return;
            }

            String key = f.getName();
            Object obj;

            try {
                f.setAccessible(true);
                obj = f.get(object);
            } catch (Throwable e) {
                tooltip.add(TooltipBuilder.error(String.format("[%s]", ManagedRegistry.shortClassName(f.getType()))).rawKey(key));
                return;
            }

            TooltipBuilder builder = utils.getValueTooltip(utils, obj);

            if (builder.hasKey()) {
                tooltip.add(TooltipBuilder.array((b) -> b.add(builder).rawKey(key)));
            } else {
                tooltip.add(builder.rawKey(key));
            }
        });
    }

    public static TooltipBuilder getJsonTooltip(IServerUtils utils, JsonElement element) {
        if (element.isJsonObject()) {
            return TooltipBuilder.array((b) -> element.getAsJsonObject().asMap().forEach((key, e) -> b.add(getElementTooltip(utils, e).rawKey(key))));
        }

        return getElementTooltip(utils, element);
    }

    @NotNull
    public static <T, U extends Comparable<? super U>> Comparator<Holder<T>> comparingHolder(Function<? super T, ? extends U> keyExtractor) {
        Objects.requireNonNull(keyExtractor);
        return (Comparator<Holder<T>> & Serializable) (h1, h2) -> keyExtractor.apply(h1.value()).compareTo(keyExtractor.apply(h2.value()));
    }

    @NotNull
    public static TooltipBuilder getLootTableTooltip() {
        return TooltipBuilder.keyOnly(Lang.Group.ALL);
    }

    @NotNull
    public static TooltipBuilder getReferenceTooltip(NestedLootTable entry, LootChance chance) {
        return TooltipBuilder.array((b) -> {
            b.add(TooltipBuilder.keyOnly(Lang.Group.ALL));
            b.add(getQualityTooltip(entry.quality));
            b.add(getChanceTooltip(chance.chance()));
            b.add(getPerRollTooltip(chance));
        });
    }

    @NotNull
    public static TooltipBuilder getLootPoolTooltip(LootCount rolls) {
        return TooltipBuilder.array((b) -> {
            b.add(TooltipBuilder.keyOnly(Lang.Group.RANDOM));
            b.add(getRolls(rolls));
        });
    }

    @NotNull
    public static TooltipBuilder getAlternativesTooltip() {
        return TooltipBuilder.keyOnly(Lang.Group.ALTERNATIVES);
    }

    @NotNull
    public static TooltipBuilder getDynamicTooltip(IServerUtils utils, int quality, LootChance chance, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return TooltipBuilder.array((b) -> {
            b.add(TooltipBuilder.keyOnly(Lang.Group.DYNAMIC));
            b.add(getQualityTooltip(quality));
            b.add(getChanceTooltip(chance.chance()));
            b.add(getPerRollTooltip(chance));
            b.add(GenericTooltipUtils.getConditionsSectionTooltip(utils, conditions));
            b.add(GenericTooltipUtils.getFunctionsSectionTooltip(utils, functions));
        });
    }

    @NotNull
    public static TooltipBuilder getGroupTooltip() {
        return TooltipBuilder.keyOnly(Lang.Group.ALL);
    }

    @NotNull
    public static TooltipBuilder getSequentialTooltip() {
        return TooltipBuilder.keyOnly(Lang.Group.SEQUENCE);
    }

    @NotNull
    public static TooltipBuilder getEmptyTooltip(IServerUtils utils, int quality, LootChance chance, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return TooltipBuilder.array((b) -> {
            b.add(TooltipBuilder.keyOnly(Lang.Group.EMPTY));
            b.add(getQualityTooltip(quality));
            b.add(getChanceTooltip(chance.chance()));
            b.add(getPerRollTooltip(chance));
            b.add(GenericTooltipUtils.getConditionsSectionTooltip(utils, conditions));
            b.add(GenericTooltipUtils.getFunctionsSectionTooltip(utils, functions));
        });
    }

    @NotNull
    public static TooltipBuilder getTooltip(IServerUtils utils, int quality, LootChance chance, LootCount count, List<LootItemFunction> functions,
                                            List<LootItemCondition> conditions) {
        return TooltipBuilder.array((b) -> {
            b.add(getQualityTooltip(quality));

            if (chance.each() != null) {
                b.add(getPercentTooltip(chance.chance(), Lang.Description.CHANCE));
                b.add(getPercentTooltip(chance.each(), Lang.Description.CHANCE_PER_ITEM));
            } else {
                b.add(getChanceTooltip(chance.chance()));
            }

            NumberExpr average = chance.average() != null ? mergedAverage(count, chance.average()) : null;

            b.add(getPerRollTooltip(chance));
            b.add(getCountTooltip(count).rolls(chance.rolls()).average(average));

            if (average == null) {
                b.add(getAverageTooltip(chance));
            }

            b.add(GenericTooltipUtils.getConditionsSectionTooltip(utils, conditions));
            b.add(GenericTooltipUtils.getFunctionsSectionTooltip(utils, functions));
        });
    }

    @NotNull
    public static TooltipBuilder getWeightTooltip(int weight) {
        if (weight != UniformContainerBase.DEFAULT_WEIGHT) {
            return TooltipBuilder.value(weight).key(Lang.Value.WEIGHT);
        }

        return TooltipBuilder.empty();
    }

    @NotNull
    public static TooltipBuilder getQualityTooltip(int quality) {
        if (quality != UniformContainerBase.DEFAULT_QUALITY) {
            return TooltipBuilder.value(quality).key(Lang.Description.QUALITY);
        }

        return TooltipBuilder.empty();
    }

    @NotNull
    public static TooltipBuilder getChanceTooltip(LootCount chance) {
        if (chance.value() instanceof NumberExpr.Const(double value) && value > 0.9999999) {
            return TooltipBuilder.empty();
        }

        return getPercentTooltip(chance, Lang.Description.CHANCE);
    }

    @NotNull
    public static TooltipBuilder getPerRollTooltip(LootChance chance) {
        if (chance.perRoll() == null) {
            return TooltipBuilder.empty();
        }

        return getPercentTooltip(chance.perRoll(), Lang.Description.CHANCE_PER_ROLL).isAdvancedTooltip();
    }

    @NotNull
    public static TooltipBuilder getAverageTooltip(LootChance chance) {
        if (chance.average() == null) {
            return TooltipBuilder.empty();
        }

        TooltipBuilder builder = TooltipBuilder.number(chance.average().value(), chance.average().conditions());

        return (chance.average().tabulated() ? builder.tabulated() : builder).key(Lang.Description.AVERAGE);
    }

    @NotNull
    private static TooltipBuilder getPercentTooltip(LootCount chance, Lang.Description key) {
        TooltipBuilder builder = TooltipBuilder.percent(chance.value());

        chance.conditions().forEach(builder::add);
        return (chance.tabulated() ? builder.tabulated() : builder).key(key);
    }

    @NotNull
    public static TooltipBuilder getCountTooltip(LootCount count) {
        TooltipBuilder builder = TooltipBuilder.number(count.value());

        count.conditions().forEach(builder::add);
        return builder.key(Lang.Description.COUNT);
    }

    @Nullable
    private static NumberExpr mergedAverage(LootCount count, LootCount average) {
        if (!(count.value() instanceof NumberExpr.Cond c)) {
            return average.value() instanceof NumberExpr.Cond ? null : average.value();
        }
        if (!(average.value() instanceof NumberExpr.Cond a) || c.branches().stream().anyMatch((b) -> b.condition() < 0)) {
            return null;
        }

        List<NumberExpr.Branch> branches = new ArrayList<>();
        Set<NumberExpr.Branch> matched = new HashSet<>();

        for (NumberExpr.Branch branch : c.branches()) {
            TooltipNode condition = count.conditions().get(branch.condition());
            NumberExpr value = a.otherwise();

            for (NumberExpr.Branch other : a.branches()) {
                if (average.conditions().get(other.condition()).equals(condition)) {
                    value = other.value();
                    matched.add(other);
                    break;
                }
            }

            branches.add(new NumberExpr.Branch(branch.condition(), value));
        }

        return matched.size() == a.branches().size() ? new NumberExpr.Cond(branches, a.otherwise()) : null;
    }

    @NotNull
    public static LootCount collectConditions(Function<List<TooltipNode>, NumberExpr> conversion) {
        List<TooltipNode> conditions = new ArrayList<>();
        NumberExpr value = conversion.apply(conditions);

        return new LootCount(value, conditions);
    }

    @NotNull
    public static TooltipBuilder getNumberTooltip(LootCount number) {
        return TooltipBuilder.number(number.value(), number.conditions());
    }

    @NotNull
    public static TooltipBuilder getNumberTooltip(Function<List<TooltipNode>, NumberExpr> conversion) {
        return getNumberTooltip(collectConditions(conversion));
    }

    @NotNull
    public static TooltipBuilder getPercentTooltip(Function<List<TooltipNode>, NumberExpr> conversion) {
        LootCount number = collectConditions(conversion);
        TooltipBuilder builder = TooltipBuilder.percent(number.value());

        number.conditions().forEach(builder::add);
        return builder;
    }

    @NotNull
    public static TooltipBuilder getRolls(LootCount rolls) {
        return TooltipBuilder.number(rolls.value(), rolls.conditions()).key(Lang.Description.ROLLS);
    }

    @NotNull
    private static Stream<Holder<Enchantment>> getEnchantments(IServerUtils utils, EnchantRandomlyFunction function) {
        return function.options.map(HolderSet::stream)
                .orElseGet(() -> utils.lookupProvider().lookupOrThrow(Registries.ENCHANTMENT).listElements().map(Function.identity()));
    }

    @NotNull
    private static List<Holder<Enchantment>> getCompatibleEnchantments(IServerUtils utils, EnchantRandomlyFunction function, ItemStack itemStack) {
        return COMPATIBLE_ENCHANTMENTS.computeIfAbsent(new EnchantedItem(itemStack.getItem(), function.options),
                (k) -> getEnchantments(utils, function).filter((ref) -> ref.value().canEnchant(itemStack)).toList());
    }

    private static TooltipBuilder getElementTooltip(IServerUtils utils, JsonElement element) {
        if (element.isJsonObject()) {
            return TooltipBuilder.array((b) -> element.getAsJsonObject().asMap().forEach((key, e) -> b.add(getElementTooltip(utils, e).rawKey(key))));
        } else if (element.isJsonArray()) {
            return TooltipBuilder.array((b) -> element.getAsJsonArray().forEach((e) -> b.add(getElementTooltip(utils, e))));
        } else if (element.isJsonPrimitive()) {
            JsonPrimitive jsonPrimitive = element.getAsJsonPrimitive();

            if (jsonPrimitive.isBoolean()) {
                return utils.getValueTooltip(utils, jsonPrimitive.getAsBoolean());
            } else if (jsonPrimitive.isString()) {
                return utils.getValueTooltip(utils, jsonPrimitive.getAsString());
            } else if (jsonPrimitive.isNumber()) {
                return utils.getValueTooltip(utils, jsonPrimitive.getAsNumber());
            }
        }

        return TooltipBuilder.empty();
    }

    @NotNull
    private static List<Field> getAllFields(Class<?> clazz, Class<?> baseClass) {
        List<Field> fields = new ArrayList<>();
        Class<?> currentClass = clazz;

        while (currentClass != null && currentClass != baseClass && currentClass != Object.class) {
            Field[] declaredFields = currentClass.getDeclaredFields();

            Collections.addAll(fields, declaredFields);
            currentClass = currentClass.getSuperclass();
        }

        return fields;
    }

    private static ItemAttributeModifiers updateModifiers(List<SetAttributesFunction.Modifier> modifiers, ItemAttributeModifiers itemAttributeModifiers) {
        for (SetAttributesFunction.Modifier modifier : modifiers) {
            Identifier id = modifier.id();

            if (modifier.slots().size() == 1 && modifier.amount().isBound() && modifier.amount().value() instanceof ConstantValue value) {
                EquipmentSlotGroup equipmentSlot = Util.getRandom(modifier.slots(), RandomSource.create());

                itemAttributeModifiers = itemAttributeModifiers.withModifierAdded(modifier.attribute(), new AttributeModifier(id, value.value(), modifier.operation()), equipmentSlot);
            }
        }

        return itemAttributeModifiers;
    }

    private record EnchantedItem(Item item, Optional<HolderSet<Enchantment>> options) {
    }
}
