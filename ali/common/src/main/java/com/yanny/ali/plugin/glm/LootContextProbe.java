package com.yanny.ali.plugin.glm;

import com.yanny.ali.Utils;
import com.yanny.ali.api.IServerUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParam;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.AbstractMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

final class LootContextProbe {
    private static final Trap TRAP = new Trap();
    private static final ResourceLocation UNKNOWN_TABLE = Utils.modLoc("unknown_table");

    @NotNull
    static Verdict probe(IServerUtils utils, LootItemCondition condition, LootPage page, List<ILootContextPreparer> preparers, Function<ResourceLocation, LootItemCondition> predicates) {
        try {
            ParamMap params = new ParamMap(page);
            ProbeContext context = createContext(utils, page, params, preparers, predicates);
            boolean result = condition.test(context);

            if (context.levelRead) {
                return Verdict.UNKNOWN;
            }

            if (result) {
                return !params.read && passesOnUnknownTable(utils, condition, page, preparers, predicates) ? Verdict.ALWAYS : Verdict.yes(true);
            }

            return params.disallowedRead ? Verdict.WEAK_NO : Verdict.NO;
        } catch (Throwable e) {
            return Verdict.UNKNOWN;
        }
    }

    private static boolean passesOnUnknownTable(IServerUtils utils, LootItemCondition condition, LootPage page, List<ILootContextPreparer> preparers, Function<ResourceLocation, LootItemCondition> predicates) {
        LootPage other = new LootPage(UNKNOWN_TABLE, page.paramSet(), page.blocks(), page.entityTypes(), page.samples());

        try {
            return condition.test(createContext(utils, other, new ParamMap(other), preparers, predicates));
        } catch (Throwable e) {
            return false;
        }
    }

    @NotNull
    private static ProbeContext createContext(IServerUtils utils, LootPage page, ParamMap params, List<ILootContextPreparer> preparers, Function<ResourceLocation, LootItemCondition> predicates) {
        ProbeContext context = new ProbeContext(predicates);

        context.params = params;

        for (ILootContextPreparer preparer : preparers) {
            preparer.prepare(utils, context, page);
        }

        return context;
    }

    private LootContextProbe() {}

    private static final class Trap extends Error {
        private Trap() {
            super(null, null, false, false);
        }
    }

    private static final class ProbeContext extends LootContext {
        private boolean levelRead;

        private ProbeContext(Function<ResourceLocation, LootItemCondition> predicates) {
            //noinspection DataFlowIssue
            super(TrapRandom.INSTANCE, 0F, null, (id) -> LootTable.EMPTY, predicates, Map.of(), Map.of());
        }

        @Override
        public ServerLevel getLevel() {
            levelRead = true;
            return super.getLevel();
        }
    }

    private static final class ParamMap extends AbstractMap<LootContextParam<?>, Object> {
        private final LootPage page;
        private boolean read;
        private boolean disallowedRead;

        private ParamMap(LootPage page) {
            this.page = page;
        }

        @Override
        public boolean containsKey(Object key) {
            read = true;

            return switch (GlobalLootModifierUtils.getParamState(page, (LootContextParam<?>) key)) {
                case DISALLOWED -> {
                    disallowedRead = true;
                    yield false;
                }
                case REQUIRED -> true;
                case OPTIONAL, GENERIC -> throw TRAP;
            };
        }

        @Override
        public Object get(Object key) {
            read = true;

            if (GlobalLootModifierUtils.getParamState(page, (LootContextParam<?>) key) == ParamState.DISALLOWED) {
                disallowedRead = true;
                return null;
            }

            throw TRAP;
        }

        @NotNull
        @Override
        public Set<Entry<LootContextParam<?>, Object>> entrySet() {
            throw TRAP;
        }
    }

    private static final class TrapRandom implements RandomSource {
        private static final TrapRandom INSTANCE = new TrapRandom();

        @NotNull
        @Override
        public RandomSource fork() {
            throw TRAP;
        }

        @NotNull
        @Override
        public PositionalRandomFactory forkPositional() {
            throw TRAP;
        }

        @Override
        public void setSeed(long seed) {
            throw TRAP;
        }

        @Override
        public int nextInt() {
            throw TRAP;
        }

        @Override
        public int nextInt(int bound) {
            throw TRAP;
        }

        @Override
        public long nextLong() {
            throw TRAP;
        }

        @Override
        public boolean nextBoolean() {
            throw TRAP;
        }

        @Override
        public float nextFloat() {
            throw TRAP;
        }

        @Override
        public double nextDouble() {
            throw TRAP;
        }

        @Override
        public double nextGaussian() {
            throw TRAP;
        }
    }
}
