package com.yanny.ali.plugin.glm;

import com.yanny.ali.api.IServerUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootDataResolver;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParam;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import org.jetbrains.annotations.NotNull;

import java.util.AbstractMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class LootContextProbe {
    private static final Trap TRAP = new Trap();

    @NotNull
    static Verdict probe(IServerUtils utils, LootItemCondition condition, LootPage page, List<ILootContextPreparer> preparers, LootDataResolver lootData) {
        try {
            ParamMap params = new ParamMap(page);
            ProbeContext context = new ProbeContext(params, lootData);

            for (ILootContextPreparer preparer : preparers) {
                preparer.prepare(utils, context, page);
            }

            boolean result = condition.test(context);

            if (context.levelRead) {
                return Verdict.UNKNOWN;
            }

            if (result) {
                return Verdict.yes(true);
            }

            return params.disallowedRead ? Verdict.WEAK_NO : Verdict.NO;
        } catch (Throwable e) {
            return Verdict.UNKNOWN;
        }
    }

    private LootContextProbe() {}

    private static final class Trap extends Error {
        private Trap() {
            super(null, null, false, false);
        }
    }

    private static final class ProbeContext extends LootContext {
        private boolean levelRead;

        private ProbeContext(ParamMap params, LootDataResolver lootData) {
            //noinspection DataFlowIssue
            super(new LootParams(null, params, Map.of(), 0F), TrapRandom.INSTANCE, lootData);
        }

        @Override
        public ServerLevel getLevel() {
            levelRead = true;
            return super.getLevel();
        }
    }

    private static final class ParamMap extends AbstractMap<LootContextParam<?>, Object> {
        private final LootPage page;
        private boolean disallowedRead;

        private ParamMap(LootPage page) {
            this.page = page;
        }

        @Override
        public boolean containsKey(Object key) {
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
