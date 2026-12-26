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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.storage.loot.IntRange;
import net.minecraft.world.level.storage.loot.LootDataId;
import net.minecraft.world.level.storage.loot.LootDataManager;
import net.minecraft.world.level.storage.loot.LootDataType;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.entries.LootTableReference;
import net.minecraft.world.level.storage.loot.functions.*;
import net.minecraft.world.level.storage.loot.predicates.*;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.NumberProvider;
import net.minecraft.world.level.storage.loot.providers.number.NumberProviders;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class TooltipUtils {
    public static final ResourceLocation LUCK = Utils.modLoc("luck");
    public static final ResourceLocation MAX_STACK = Utils.modLoc("max_stack");
    private static final Map<EnchantedItem, List<Enchantment>> APPLICABLE_ENCHANTMENTS = new HashMap<>();

    public static void clearCaches() {
        APPLICABLE_ENCHANTMENTS.clear();
    }

    public static ItemStack getItemStack(IServerUtils utils, ItemStack itemStack, List<LootItemFunction> functions) {
        for (LootItemFunction function : functions) {
            itemStack = utils.applyItemStackModifier(utils, function, itemStack);
        }

        return itemStack;
    }

    @NotNull
    public static NumberExpr applySetCount(IServerUtils utils, SetItemCountFunction function, NumberExpr count, List<TooltipNode> conditions) {
        NumberExpr value = utils.convertIntNumber(utils, function.value, conditions);

        return NumberExpr.min(NumberExpr.max(NumberExpr.constant(0), function.add ? NumberExpr.add(count, value) : value), maxStack());
    }

    @NotNull
    public static NumberExpr applyBonus(IServerUtils ignoredUtils, ApplyBonusCount function, NumberExpr count, List<TooltipNode> ignoredConditions) {
        NumberExpr level = level(function.enchantment);

        if (function.formula instanceof ApplyBonusCount.OreDrops) {
            return NumberExpr.mul(count, NumberExpr.max(NumberExpr.constant(1), NumberExpr.uniformInt(NumberExpr.constant(0), NumberExpr.add(level, NumberExpr.constant(1)))));
        } else if (function.formula instanceof ApplyBonusCount.BinomialWithBonusCount formula) {
            return NumberExpr.add(count, NumberExpr.binomial(NumberExpr.add(level, NumberExpr.constant(formula.extraRounds)), NumberExpr.constant(formula.probability)));
        } else if (function.formula instanceof ApplyBonusCount.UniformBonusCount formula) {
            return NumberExpr.add(count, NumberExpr.uniformInt(NumberExpr.constant(0), NumberExpr.mul(NumberExpr.constant(formula.bonusMultiplier), level)));
        }

        return count;
    }

    @NotNull
    public static NumberExpr applyLimitCount(IServerUtils utils, LimitCount function, NumberExpr count, List<TooltipNode> conditions) {
        return limit(utils, count, function.limiter, conditions);
    }

    @NotNull
    public static NumberExpr applyLootingEnchant(IServerUtils utils, LootingEnchantFunction function, NumberExpr count, List<TooltipNode> conditions) {
        NumberExpr level = level(Enchantments.MOB_LOOTING);
        NumberExpr bonus = NumberExpr.fn(NumberFunctions.ROUND, NumberExpr.mul(level, utils.convertNumber(utils, function.value, conditions)));
        NumberExpr result = NumberExpr.add(count, bonus);

        if (function.limit > 0) {
            return NumberExpr.lookup(level, List.of(count), NumberExpr.min(result, NumberExpr.constant(function.limit)));
        }

        return result;
    }

    @NotNull
    public static NumberExpr limit(IServerUtils utils, NumberExpr value, IntRange range, List<TooltipNode> conditions) {
        NumberExpr min = range.min != null ? utils.convertIntNumber(utils, range.min, conditions) : null;
        NumberExpr max = range.max != null ? utils.convertIntNumber(utils, range.max, conditions) : null;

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
    public static NumberExpr level(Enchantment enchantment) {
        return NumberExpr.level(String.valueOf(BuiltInRegistries.ENCHANTMENT.getKey(enchantment)), enchantment.getMaxLevel());
    }

    @NotNull
    public static NumberExpr conditional(IServerUtils utils, NumberExpr original, NumberExpr modified, List<LootItemCondition> predicates, List<TooltipNode> conditions) {
        OptionalDouble probability = randomProbability(utils, predicates);

        if (probability.isPresent()) {
            return weighted(probability.getAsDouble(), modified, original);
        }

        return NumberExpr.cond(List.of(new NumberExpr.Branch(addConditionTooltip(utils, predicates, conditions), modified)), original);
    }

    @NotNull
    public static OptionalDouble randomProbability(IServerUtils utils, List<LootItemCondition> predicates) {
        List<LootItemCondition> leaves = predicates.stream().flatMap((c) -> utils.unwrapCondition(utils, c).stream()).toList();

        if (!leaves.stream().allMatch(LootItemRandomChanceCondition.class::isInstance)) {
            return OptionalDouble.empty();
        }

        double probability = 1;

        for (LootItemCondition leaf : leaves) {
            probability *= ((LootItemRandomChanceCondition) leaf).probability;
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
        return function.predicates.length != 0;
    }

    @NotNull
    public static NumberExpr rolls(IServerUtils utils, NumberProvider rolls, NumberProvider bonusRolls, List<TooltipNode> conditions) {
        return luckBased(utils.convertIntNumber(utils, rolls, conditions), utils.convertNumber(utils, bonusRolls, conditions));
    }

    @NotNull
    public static TooltipBuilder getNumberTooltip(IServerUtils utils, NumberProvider provider) {
        List<TooltipNode> conditions = new ArrayList<>();

        return TooltipBuilder.number(utils.convertNumber(utils, provider, conditions), conditions);
    }

    @NotNull
    public static TooltipBuilder getIntNumberTooltip(IServerUtils utils, NumberProvider provider) {
        List<TooltipNode> conditions = new ArrayList<>();

        return TooltipBuilder.number(utils.convertIntNumber(utils, provider, conditions), conditions);
    }

    @NotNull
    public static NumberExpr luckBased(NumberExpr base, NumberExpr bonus) {
        if (bonus instanceof NumberExpr.Const c && c.value() == 0) {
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
        return Arrays.asList(condition.terms);
    }

    @NotNull
    public static List<LootItemCondition> unwrapCompositePredicate(IServerUtils ignoredUtils, LootDataManager.CompositePredicate condition) {
        return Arrays.asList(condition.terms);
    }

    @Unmodifiable
    @Nullable
    public static List<LootItemCondition> unwrapConditionReference(IServerUtils utils, ConditionReference condition) {
        LootItemCondition referenced = utils.getServerLevel().getServer().getLootData().getElement(new LootDataId<>(LootDataType.PREDICATE, condition.name));
        return referenced != null ? Collections.singletonList(referenced) : null;
    }

    @NotNull
    public static List<LootItemFunction> unwrapFunctionSequence(IServerUtils ignoredUtils, LootDataManager.FunctionSequence function) {
        return Arrays.asList(function.functions);
    }

    @Unmodifiable
    @Nullable
    public static List<LootItemFunction> unwrapFunctionReference(IServerUtils utils, FunctionReference function) {
        if (isConditional(function)) {
            return null;
        }

        LootItemFunction referenced = utils.getServerLevel().getServer().getLootData().getElement(new LootDataId<>(LootDataType.MODIFIER, function.name));
        return referenced != null ? Collections.singletonList(referenced) : null;
    }

    @NotNull
    public static ItemStack applyEnchantRandomlyItemStackModifier(IServerUtils ignoredUtils, EnchantRandomlyFunction function, ItemStack itemStack) {
        if (function.predicates.length == 0) {
            List<Enchantment> enchantments = function.enchantments;

            if (enchantments.isEmpty()) {
                enchantments = getApplicableEnchantments(itemStack);
            }

            if (enchantments.size() == 1 && enchantments.get(0).getMinLevel() == enchantments.get(0).getMaxLevel()) {
                itemStack.enchant(enchantments.get(0), enchantments.get(0).getMaxLevel());
            } else if (itemStack.is(Items.BOOK)) {
                itemStack = Items.ENCHANTED_BOOK.getDefaultInstance();
            }
        }

        return itemStack;
    }

    @NotNull
    public static ItemStack applyEnchantWithLevelsItemStackModifier(IServerUtils ignoredUtils, EnchantWithLevelsFunction function, ItemStack itemStack) {
        if (function.predicates.length == 0) {
            if (itemStack.is(Items.BOOK)) {
                itemStack = Items.ENCHANTED_BOOK.getDefaultInstance();
            }
        }

        return itemStack;
    }

    public static ItemStack applySetAttributesItemStackModifier(IServerUtils ignoredUtils, SetAttributesFunction function, ItemStack itemStack) {
        if (function.predicates.length == 0) {
            for (int i = 0; i < function.modifiers.size(); i++) {
                SetAttributesFunction.Modifier modifier = function.modifiers.get(i);
                UUID id = modifier.id;

                if (id == null) {
                    id = UUID.nameUUIDFromBytes(String.format("%s/%s/%d", BuiltInRegistries.ATTRIBUTE.getKey(modifier.attribute), modifier.name, i).getBytes(StandardCharsets.UTF_8));
                }

                if (modifier.slots.length == 1 && modifier.amount.getType() == NumberProviders.CONSTANT) {
                    ConstantValue value = (ConstantValue) modifier.amount;

                    itemStack.addAttributeModifier(modifier.attribute, new AttributeModifier(id, modifier.name, value.getFloat(null), modifier.operation), modifier.slots[0]);
                }
            }
        }

        return itemStack;
    }

    public static ItemStack applySetNameItemStackModifier(IServerUtils ignoredUtils, SetNameFunction function, ItemStack itemStack) {
        if (function.predicates.length == 0) {
            itemStack.setHoverName(function.name);
        }

        return itemStack;
    }

    public static ItemStack applyItemStackModifier(IServerUtils ignoredUtils, LootItemFunction function, ItemStack itemStack) {
        if (function instanceof LootItemConditionalFunction conditional && conditional.predicates.length > 0) {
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
    public static TooltipBuilder getLootTableTooltip() {
        return TooltipBuilder.keyOnly(Lang.Group.ALL);
    }

    @NotNull
    public static TooltipBuilder getReferenceTooltip(LootTableReference entry, LootChance chance) {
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
        if (weight != LootPoolSingletonContainer.DEFAULT_WEIGHT) {
            return TooltipBuilder.value(weight).key(Lang.Value.WEIGHT);
        }

        return TooltipBuilder.empty();
    }

    @NotNull
    public static TooltipBuilder getQualityTooltip(int quality) {
        if (quality != LootPoolSingletonContainer.DEFAULT_QUALITY) {
            return TooltipBuilder.value(quality).key(Lang.Description.QUALITY);
        }

        return TooltipBuilder.empty();
    }

    @NotNull
    public static TooltipBuilder getChanceTooltip(LootCount chance) {
        if (chance.value() instanceof NumberExpr.Const c && c.value() > 0.9999999) {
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
    public static TooltipBuilder getRolls(LootCount rolls) {
        return TooltipBuilder.number(rolls.value(), rolls.conditions()).key(Lang.Description.ROLLS);
    }

    @NotNull
    private static List<Enchantment> getApplicableEnchantments(ItemStack itemStack) {
        CompoundTag tag = itemStack.getTag();
        EnchantedItem key = new EnchantedItem(itemStack.getItem(), tag != null ? tag.copy() : null);

        return APPLICABLE_ENCHANTMENTS.computeIfAbsent(key, (k) -> BuiltInRegistries.ENCHANTMENT.stream()
                .filter(Enchantment::isDiscoverable)
                .filter((enchantment) -> itemStack.is(Items.BOOK) || enchantment.canEnchant(itemStack))
                .toList());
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

    private record EnchantedItem(Item item, @Nullable CompoundTag tag) {
    }
}
