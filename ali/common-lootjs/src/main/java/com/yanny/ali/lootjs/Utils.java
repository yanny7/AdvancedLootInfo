package com.yanny.ali.lootjs;

import com.almostreliable.lootjs.core.LootType;
import com.almostreliable.lootjs.core.entry.LootEntry;
import com.mojang.datafixers.util.Either;
import com.mojang.logging.LogUtils;
import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.tooltip.TooltipNode;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IServerUtils;
import com.yanny.ali.api.LootChance;
import com.yanny.ali.api.LootCount;
import com.yanny.ali.api.LootModel;
import com.yanny.ali.api.Prob;
import com.yanny.ali.lootjs.node.ItemStackNode;
import com.yanny.ali.lootjs.node.ItemTagNode;
import com.yanny.ali.plugin.common.NodeUtils;
import com.yanny.ali.plugin.common.chance.ChanceEvaluator;
import com.yanny.ali.plugin.common.nodes.EmptyNode;
import com.yanny.ali.plugin.common.nodes.MissingNode;
import com.yanny.ali.plugin.server.MissingTooltipUtils;
import com.yanny.ali.plugin.server.TooltipUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.entries.LootPoolEntryContainer;
import net.minecraft.world.level.storage.loot.entries.LootPoolSingletonContainer;
import net.minecraft.world.level.storage.loot.entries.TagEntry;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

public class Utils {
    private static final Logger LOGGER = LogUtils.getLogger();

    @NotNull
    public static <T> List<T> getCapturedInstances(Predicate<?> predicate, Class<T> requiredType) {
        List<T> instances = new ArrayList<>();

        try {
            Field[] fields = predicate.getClass().getDeclaredFields();

            for (Field field : fields) {
                field.setAccessible(true);
                Object entry = field.get(predicate);

                if (requiredType.isInstance(entry)) {
                    instances.add(requiredType.cast(entry));
                }
            }
        } catch (IllegalAccessException e) {
            LOGGER.warn("Error while accessing field: {}", e.getMessage(), e);
        } catch (SecurityException e) {
            LOGGER.warn("Security error while accessing field: {}", e.getMessage(), e);
        }

        return instances;
    }

    @NotNull
    public static Predicate<Identifier> typePredicate(IServerUtils utils, LootType type) {
        return (location) -> {
            LootTable table = utils.getLootTable(Either.left(location));

            if (table == null || table.getParamSet() == LootContextParamSets.ALL_PARAMS) {
                return matchesPath(type, location.getPath());
            }

            return type == LootType.getLootType(table.getParamSet());
        };
    }

    @NotNull
    public static IDataNode getEntry(IServerUtils utils, LootEntry entry, LootChance chance, List<LootItemFunction> functions, List<LootItemCondition> conditions, @Nullable NumberExpr preservedCount) {
        LootPoolEntryContainer vanillaEntry = entry.getVanillaEntry();

        switch (vanillaEntry) {
            case LootItem lootItem -> {
                List<LootItemCondition> allConditions = NodeUtils.getAllConditions(utils, lootItem, conditions);
                List<LootItemFunction> allFunctions = NodeUtils.getAllFunctions(utils, lootItem, functions);
                ItemStack stack = lootItem.item.value().getDefaultInstance();

                if (stack.isEmpty()) {
                    return getEmptyNode(utils, chance, allFunctions, allConditions);
                }

                return new ItemStackNode(utils, stack, chance, allFunctions, allConditions, preservedCount);
            }
            case TagEntry tagEntry -> {
                List<LootItemCondition> allConditions = NodeUtils.getAllConditions(utils, tagEntry, conditions);
                List<LootItemFunction> allFunctions = NodeUtils.getAllFunctions(utils, tagEntry, functions);

                return new ItemTagNode(utils, tagEntry.tag, chance, allFunctions, allConditions, preservedCount);
            }
            default -> {
                if (utils.expandEntry(utils, vanillaEntry, functions, conditions) instanceof LootModel.Leaf leaf) {
                    return leaf.factory().create(chance);
                }

                LOGGER.warn("Unsupported replacement loot entry {}", vanillaEntry.getClass().getCanonicalName());
                return new MissingNode(MissingTooltipUtils.getMissingEntryTooltip(utils, vanillaEntry).build());
            }
        }
    }

    @NotNull
    public static LootCount getEntryChance(IServerUtils utils, LootEntry entry) {
        LootModel.Leaf leaf = new LootModel.Leaf(NodeUtils.getProbability(utils, entry.getVanillaEntry().conditions), NumberExpr.constant(1), 1, null, null, (chance) -> null);
        LootModel.Pool pool = new LootModel.Pool(Prob.ALWAYS, List.of(leaf), List::getFirst);

        return ChanceEvaluator.evaluate(new LootModel.Table(List.of(pool), List::getFirst)).chance(leaf).chance();
    }

    @Nullable
    public static Either<ItemStack, TagKey<? extends ItemLike>> getEntryItem(LootEntry entry) {
        return switch (entry.getVanillaEntry()) {
            case LootItem lootItem -> Either.left(lootItem.item.value().getDefaultInstance());
            case TagEntry tagEntry -> Either.right(tagEntry.tag);
            default -> null;
        };
    }

    @NotNull
    public static LootChance scaled(LootChance chance, LootCount factor) {
        LootCount perRoll = chance.perRoll() != null ? scaled(chance.perRoll(), factor) : null;

        return new LootChance(scaled(chance.chance(), factor), perRoll, null, null);
    }

    @NotNull
    public static LootCount scaled(LootCount chance, LootCount factor) {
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
    private static IDataNode getEmptyNode(IServerUtils utils, LootChance chance, List<LootItemFunction> functions, List<LootItemCondition> conditions) {
        return new EmptyNode(NodeUtils.toFloat(chance.chance().value()), TooltipUtils.getEmptyTooltip(utils, LootPoolSingletonContainer.DEFAULT_QUALITY, chance, functions, conditions).build());
    }

    private static boolean matchesPath(LootType type, String path) {
        return switch (type) {
            case UNKNOWN, VAULT, ADVANCEMENT_REWARD, ADVANCEMENT_ENTITY, ADVANCEMENT_LOCATION,
                 COMMAND, SELECTOR -> false;
            case BLOCK, BLOCK_USE -> path.startsWith("blocks/");
            case CHEST -> path.startsWith("chests/");
            case FISHING -> path.startsWith("gameplay/fishing");
            case ENTITY -> path.startsWith("entities/");
            case EQUIPMENT -> path.startsWith("equipment/");
            case ARCHAEOLOGY -> path.startsWith("archaeology/");
            case GIFT -> path.endsWith("_gift");
            case PIGLIN_BARTER -> path.endsWith("_bartering");
            case SHEARING -> path.startsWith("shearing/");
            case GENERIC -> true;
        };
    }
}
