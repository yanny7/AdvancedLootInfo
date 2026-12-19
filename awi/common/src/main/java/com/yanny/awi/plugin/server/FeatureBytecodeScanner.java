package com.yanny.awi.plugin.server;

import com.yanny.aci.CommonLogUtils;
import com.yanny.awi.Utils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelWriter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.material.FluidState;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LookupSwitchInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TableSwitchInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;
import org.slf4j.Logger;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Statically discovers the blocks and block tags a {@link Feature} places directly in its {@code place()} method,
 * without ever running world generation.
 *
 * <p>ASM data-flow (sink tracking): only {@link BlockState}/{@link Block} values that flow as an argument into a
 * block-placing sink ({@code LevelWriter#setBlock} / {@code Feature#setBlock}) are collected, so blocks that are
 * merely read or checked are not reported. Nothing is matched by method/field/class NAME - sinks and value types are
 * identified via assignability of real {@link Class} objects, and concrete blocks are resolved by reflectively
 * reading the referenced static field's value.
 *
 * <p>The value flowing into a sink is followed backwards across local variables, method parameters, {@code CHECKCAST}
 * plus the receiver and arguments of the producing call, lambda and method-reference bodies, the return value of a
 * called helper and {@code final} instance fields. Method lookup walks the class hierarchy in both directions, and an
 * abstract call that is not a self-call is dispatched to the block classes implementing it ({@link #queueImplementors}).
 *
 * <p>{@link ScanResult#configConditionalBlocks()} is the subset of the result whose every placement is reached only
 * through a test on the {@code FeatureConfiguration}, so whether those blocks are placed at all depends on which
 * configuration the feature is used with.
 */
public final class FeatureBytecodeScanner {
    private static final Logger LOGGER = CommonLogUtils.getLogger(Utils.MOD_ID);
    // Fabric production (intermediary) names every Minecraft class net/minecraft/class_NNNN; tests never run with it
    private static final String INTERMEDIARY_PREFIX = "net/minecraft/class_";
    // Runaway guard, not a tuning knob: lowering it silently drops blocks rather than failing.
    private static final int MAX_METHODS = 1000;
    private static final int MAX_RESOLVE_DEPTH = 12;
    private static final int MAX_NESTED_RESOLUTIONS = 32;
    private static final String BUDGET_CUT = "";
    // Keeps abstract dispatch off the wide base types, which are implemented by every block in the game.
    private static final int MAX_IMPLEMENTORS = 4;

    private static final String CONSTRUCTOR = "<init>";

    private static final Map<Class<?>, ScanResult> RESULT_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Optional<ClassNode>> CLASS_NODE_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Optional<Class<?>>> CLASS_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Set<String>> IMPLEMENTOR_CACHE = new ConcurrentHashMap<>();
    private static final Map<MethodNode, Optional<Frame<SourceValue>[]>> FRAME_CACHE = new ConcurrentHashMap<>();
    private static final Map<MethodNode, Set<AbstractInsnNode>> REACHABLE_CACHE = new ConcurrentHashMap<>();

    // Runtime name+descriptor of Feature#place(FeaturePlaceContext), resolved reflectively (mapping-agnostic).
    private static final String PLACE_NAME;
    private static final String PLACE_DESC;

    private static final Set<String> SINKS = new HashSet<>();

    static {
        Method place = null;

        for (Method m : Feature.class.getDeclaredMethods()) {
            if (Modifier.isAbstract(m.getModifiers()) && m.getParameterCount() == 1
                    && m.getParameterTypes()[0] == FeaturePlaceContext.class && m.getReturnType() == boolean.class) {
                place = m;
                break;
            }
        }

        PLACE_NAME = place != null ? place.getName() : null;
        PLACE_DESC = place != null ? Type.getMethodDescriptor(place) : null;

        for (Method m : LevelWriter.class.getDeclaredMethods()) {
            if (takes(m, BlockState.class)) {
                SINKS.add(m.getName() + Type.getMethodDescriptor(m));
            }
        }

        for (Method m : Level.class.getDeclaredMethods()) {
            if (Arrays.equals(m.getParameterTypes(), new Class<?>[]{BlockPos.class, BlockState.class}) && m.getReturnType() == boolean.class) {
                SINKS.add(m.getName() + Type.getMethodDescriptor(m));
            }
        }

        for (Method m : Feature.class.getDeclaredMethods()) {
            if (takes(m, BlockState.class) && takes(m, LevelWriter.class)) {
                SINKS.add(m.getName() + Type.getMethodDescriptor(m));
            }
        }
    }

    private static boolean takes(Method method, Class<?> type) {
        return Arrays.stream(method.getParameterTypes()).anyMatch(type::isAssignableFrom);
    }

    /** Callee method key -> parameter position -> what its call sites were seen passing in. One scan's worth. */
    private final Map<String, Map<Integer, Candidates>> parameterCandidates = new HashMap<>();

    /** Callee method key -> parameter position -> the lambdas its call sites were seen passing in. */
    private final Map<String, Map<Integer, Set<Functional>>> functionalArguments = new HashMap<>();

    /** Method key -> blocks its return value can be, so a helper's body is only walked once. */
    private final Map<String, Candidates> returnedValues = new HashMap<>();

    /** Field key -> blocks its constructors assign to it. */
    private final Map<String, Candidates> instanceFieldValues = new HashMap<>();

    /** Return values and fields currently being resolved, so a cyclic helper cannot recurse forever. */
    private final Set<String> inProgress = new HashSet<>();

    /** Keys met again in {@link #inProgress}, or {@link #BUDGET_CUT}: a result that saw one not its own is partial. */
    private final List<String> cuts = new ArrayList<>();

    /** Callee method key -> boolean parameter positions its call sites were seen passing a config-derived value into. */
    private final Map<String, Set<Integer>> configTaintedParameters = new HashMap<>();

    /** Method keys reached from a call site that only runs when a config-dependent test passed. */
    private final Set<String> reachedGuarded = new HashSet<>();

    /** Method keys reached from a call site that runs regardless of any config-dependent test. */
    private final Set<String> reachedUnguarded = new HashSet<>();

    private String rootPkg;

    private Class<?> scannedClass;

    /** Key of the method being analyzed, so a parameter can be matched against {@link #parameterCandidates}. */
    private String currentMethodKey;

    private String currentOwner;

    /** Instructions of the method being analyzed that survive {@link #reachableInstructions}. */
    private Set<AbstractInsnNode> currentReachable;

    /** Instructions of the method being analyzed that only run when a config-dependent test passed. */
    private Set<AbstractInsnNode> currentConfigGuarded;

    /** Whether the method being analyzed was itself reached only through a config-dependent test. */
    private boolean currentEnteredGuarded;

    /** Whether the method being analyzed is also reached on a path with no config-dependent test. */
    private boolean currentEnteredUnguarded;

    /** Helper bodies walked for their return value, out of the same {@link #MAX_METHODS} budget shape as the main walk. */
    private int analyzedReturns;

    private FeatureBytecodeScanner() {}

    /**
     * Scans one feature class for the blocks and block tags it places. Needs no running server, and a tag is reported
     * as the tag itself - resolving it into members is the display's job
     * ({@link com.yanny.awi.plugin.common.nodes.BlockNode}).
     */
    public static ScanResult scan(Class<?> featureClass) {
        if (PLACE_NAME == null) {
            return ScanResult.EMPTY;
        }

        return RESULT_CACHE.computeIfAbsent(featureClass, (cls) -> {
            try {
                return new FeatureBytecodeScanner().doScan(cls);
            } catch (Throwable t) {
                LOGGER.warn("Bytecode scan failed for {}", cls.getName(), t);
                return ScanResult.EMPTY;
            }
        });
    }

    /**
     * Drops every cached scan result and the intermediate ASM/class caches. Must be called once the worldgen scan is
     * done - the caches retain the {@link ClassNode} graph of every visited class.
     */
    public static void clearCaches() {
        RESULT_CACHE.clear();
        CLASS_NODE_CACHE.clear();
        CLASS_CACHE.clear();
        IMPLEMENTOR_CACHE.clear();
        FRAME_CACHE.clear();
        REACHABLE_CACHE.clear();
    }

    /**
     * Walks the feature twice: the first walk only learns the interprocedural facts, the second attributes with
     * cleared reach flags and the facts the first one learned.
     */
    private ScanResult doScan(Class<?> featureClass) {
        ClassLoader cl = featureClass.getClassLoader();
        MethodRef root = new MethodRef(Type.getInternalName(featureClass), PLACE_NAME, PLACE_DESC);

        rootPkg = rootPackage(Type.getInternalName(featureClass));
        scannedClass = featureClass;

        walk(cl, featureClass, root);
        reachedGuarded.clear();
        reachedUnguarded.clear();

        ScanResult result = walk(cl, featureClass, root);

        if (result.methodLimitReached()) {
            LOGGER.warn("Bytecode scan of {} hit its limit of {} methods or {} nested helpers, some of its blocks may be missing", featureClass.getName(), MAX_METHODS, MAX_NESTED_RESOLUTIONS);
        }

        return result;
    }

    private ScanResult walk(ClassLoader cl, Class<?> featureClass, MethodRef root) {
        Candidates guarded = Candidates.create();
        Candidates unguarded = Candidates.create();
        Set<String> visited = new HashSet<>();
        Deque<MethodRef> worklist = new ArrayDeque<>();
        int analyzed = 0;

        reachedUnguarded.add(root.key());
        worklist.add(root);

        while (!worklist.isEmpty() && analyzed < MAX_METHODS) {
            MethodRef ref = worklist.poll();

            if (!visited.add(ref.key())) {
                continue;
            }

            Declaration declaration = declaration(cl, ref.owner, ref.name, ref.desc);

            // An abstract declaration is dispatched at runtime. A feature calling itself has the scanned class as
            // its receiver, so the body to analyze is the override there.
            if (declaration != null && declaration.isAbstract() && isSubclass(cl, featureClass, ref.owner)) {
                Declaration override = declaration(cl, Type.getInternalName(featureClass), ref.name, ref.desc);

                declaration = override != null && !override.isAbstract() ? override : declaration;
            }

            // Not a self-call, so the only implementors that can be enumerated are the registered blocks.
            if (declaration != null && declaration.isAbstract()) {
                queueImplementors(cl, ref, worklist, visited);
            }

            if (declaration == null || declaration.isAbstract()
                    || (declaration.method().access & Opcodes.ACC_NATIVE) != 0
                    || declaration.method().instructions.size() == 0) {
                continue;
            }

            analyzed++;
            // Keyed by the reference, not the declaring class, so it matches what a call site records for it.
            currentMethodKey = ref.key();
            currentOwner = declaration.owner().name;
            currentEnteredGuarded = reachedGuarded.contains(ref.key());
            // Absent information counts as unguarded, so a block is only reported as conditional on positive evidence.
            currentEnteredUnguarded = reachedUnguarded.contains(ref.key()) || !currentEnteredGuarded;
            analyzeMethod(cl, declaration.owner(), declaration.method(), guarded, unguarded, worklist, visited);
        }

        // Only a still-pending, not-yet-visited method means the budget actually cut the walk short.
        boolean truncated = worklist.stream().anyMatch((pending) -> !visited.contains(pending.key())) || cuts.contains(BUDGET_CUT);

        Set<Block> blocks = new HashSet<>(unguarded.blocks());
        Set<TagKey<Block>> tags = new HashSet<>(unguarded.tags());
        Set<Block> conditionalBlocks = new HashSet<>(guarded.blocks());

        blocks.addAll(guarded.blocks());
        tags.addAll(guarded.tags());
        conditionalBlocks.removeAll(unguarded.blocks());

        return new ScanResult(sortBlocks(blocks), sortBlocks(conditionalBlocks), sortTags(tags), analyzed, truncated);
    }

    private static Set<Block> sortBlocks(Set<Block> blocks) {
        return blocks.stream()
                .sorted(Comparator.comparing((block) -> BuiltInRegistries.BLOCK.getKey(block).toString()))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static Set<TagKey<Block>> sortTags(Set<TagKey<Block>> tags) {
        return tags.stream()
                .sorted(Comparator.comparing((tag) -> tag.location().toString()))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private void analyzeMethod(ClassLoader cl, ClassNode owner, MethodNode method, Candidates guarded, Candidates unguarded,
                               Deque<MethodRef> worklist, Set<String> visited) {
        Frame<SourceValue>[] frames = frames(owner, method);

        if (frames == null) {
            return;
        }

        currentReachable = reachable(cl, method);
        currentConfigGuarded = configGuardedInstructions(cl, method, frames);

        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (!currentReachable.contains(insn)) {
                continue;
            }

            boolean siteGuarded = isConfigGuarded(insn);
            boolean siteUnguarded = !currentConfigGuarded.contains(insn) && currentEnteredUnguarded;

            // A lambda/method reference body is a separate (usually synthetic) method reachable only through the
            // bootstrap handle.
            if (insn instanceof InvokeDynamicInsnNode indy) {
                queueBootstrapTargets(indy, siteGuarded, siteUnguarded, worklist, visited);
                continue;
            }

            if (!(insn instanceof MethodInsnNode call)) {
                continue;
            }

            int index = method.instructions.indexOf(call);
            Frame<SourceValue> frame = index >= 0 && index < frames.length ? frames[index] : null;

            if (frame == null) {
                continue;
            }

            MethodRef callee = callee(cl, call, frame, method);
            boolean sink = isSink(cl, call);

            // Transitive follow into feature/block/level-gen code and the mod's own package.
            if (!sink && shouldRecurse(callee.owner)) {
                markReached(callee, siteGuarded, siteUnguarded, worklist, visited);
                bindArguments(cl, callee, call, frame, frames, method, worklist, visited);
                recordFunctionalArguments(callee, call, frame, worklist, visited);
                recordConfigTaint(cl, callee, call, frame, frames, method, worklist, visited);
            }

            // Not gated on shouldRecurse: the call handing a lambda its values is usually a JDK one (Optional#ifPresent).
            bindLambdaParameters(cl, call, frame, frames, method, worklist, visited);
            bindFunctionalCandidates(cl, call, frame, frames, method, worklist, visited);

            if (!sink) {
                continue;
            }

            Type[] args = Type.getArgumentTypes(call.desc);

            for (int i = 0; i < args.length; i++) {
                Class<?> argClass = loadClass(cl, args[i].getInternalName());

                if (argClass != null && BlockState.class.isAssignableFrom(argClass)) {
                    SourceValue value = argValue(frame, call, i);

                    if (value != null) {
                        // Resolved per sink, so the blocks this placement contributes can be attributed to whether
                        // the placement itself is config-dependent.
                        Candidates placed = Candidates.create();

                        resolve(value, frames, method, cl, placed, new HashSet<>(), 0);

                        if (siteGuarded) {
                            guarded.addAll(placed);
                        }

                        if (siteUnguarded) {
                            unguarded.addAll(placed);
                        }
                    }
                }
            }
        }
    }

    private boolean isSink(ClassLoader cl, MethodInsnNode call) {
        Class<?> owner = loadClass(cl, call.owner);

        if (owner == null || !(LevelWriter.class.isAssignableFrom(owner) || Feature.class.isAssignableFrom(owner))) {
            return false;
        }

        if (SINKS.contains(call.name + call.desc)) {
            return true;
        }

        return Feature.class.isAssignableFrom(owner) && !shouldRecurse(call.owner) && Arrays.stream(Type.getArgumentTypes(call.desc))
                .map((type) -> loadClass(cl, type.getInternalName()))
                .anyMatch((type) -> type != null && LevelWriter.class.isAssignableFrom(type));
    }

    private MethodRef callee(ClassLoader cl, MethodInsnNode call, Frame<SourceValue> frame, MethodNode method) {
        MethodRef declared = new MethodRef(call.owner, call.name, call.desc);

        if (call.getOpcode() == Opcodes.INVOKESTATIC || call.getOpcode() == Opcodes.INVOKESPECIAL
                || (method.access & Opcodes.ACC_STATIC) != 0 || !isSubclass(cl, scannedClass, call.owner) || !inScannedHierarchy(cl, currentOwner)
                || !isThis(receiverValue(frame, call))) {
            return declared;
        }

        String scannedName = Type.getInternalName(scannedClass);
        Declaration base = declaration(cl, call.owner, call.name, call.desc);
        Declaration override = declaration(cl, scannedName, call.name, call.desc);

        if (override == null || override.isAbstract()) {
            return declared;
        }

        if (base != null && (base.owner() == override.owner() || (base.method().access & Opcodes.ACC_PRIVATE) != 0)) {
            return declared;
        }

        return new MethodRef(scannedName, call.name, call.desc);
    }

    private boolean inScannedHierarchy(ClassLoader cl, String internalName) {
        return internalName != null && (internalName.equals(Type.getInternalName(scannedClass)) || isSubclass(cl, scannedClass, internalName));
    }

    private static boolean isThis(SourceValue value) {
        return value != null && !value.insns.isEmpty() && value.insns.stream()
                .allMatch((insn) -> insn instanceof VarInsnNode local && local.getOpcode() == Opcodes.ALOAD && local.var == 0);
    }

    /** Whether an instruction only runs when a config-dependent test passed, locally or on the way into this method. */
    private boolean isConfigGuarded(AbstractInsnNode insn) {
        return currentConfigGuarded.contains(insn) || currentEnteredGuarded;
    }

    /** Records how a callee was reached, re-queueing it when that grows. */
    private void markReached(MethodRef callee, boolean siteGuarded, boolean siteUnguarded, Deque<MethodRef> worklist,
                             Set<String> visited) {
        boolean grown = siteGuarded && reachedGuarded.add(callee.key());

        grown |= siteUnguarded && reachedUnguarded.add(callee.key());

        if (!visited.contains(callee.key())) {
            worklist.add(callee);
        } else if (grown) {
            visited.remove(callee.key());
            worklist.add(callee);
        }
    }

    /**
     * Records, per callee parameter, what a call site passes in - the caller half of the interprocedural link;
     * {@link #addParameterCandidates} is the callee half and materializes these only for a parameter that actually
     * flows into a sink. A callee already analyzed without them is dropped from {@code visited} and re-queued; the
     * candidate sets only ever grow, so that terminates.
     */
    private void bindArguments(ClassLoader cl, MethodRef callee, MethodInsnNode call, Frame<SourceValue> frame, Frame<SourceValue>[] frames,
                               MethodNode method, Deque<MethodRef> worklist, Set<String> visited) {
        Type[] args = Type.getArgumentTypes(call.desc);

        for (int i = 0; i < args.length; i++) {
            Class<?> argClass = loadClass(cl, args[i].getInternalName());

            if (argClass == null || !carriesBlocks(argClass)) {
                continue;
            }

            Candidates resolved = Candidates.create();

            resolve(argValue(frame, call, i), frames, method, cl, resolved, new HashSet<>(), 0);

            if (resolved.isEmpty()) {
                continue;
            }

            recordCandidates(callee, i, resolved, worklist, visited);
        }
    }

    /**
     * Binds the parameters a lambda receives from the call it is handed to, rather than from a capture - in
     * {@code ...ifPresent(block -> level.setBlock(pos, block.defaultBlockState(), 2))} the placed block is the
     * {@code Consumer}'s own argument and comes out of the receiver the lambda is applied to.
     *
     * <p>The receiver is only resolved once a lambda is actually found among the arguments, and the result is bound
     * only to parameters that can carry a block.
     */
    private void bindLambdaParameters(ClassLoader cl, MethodInsnNode call, Frame<SourceValue> frame, Frame<SourceValue>[] frames,
                                      MethodNode method, Deque<MethodRef> worklist, Set<String> visited) {
        if (call.getOpcode() == Opcodes.INVOKESTATIC) {
            return;
        }

        Type[] args = Type.getArgumentTypes(call.desc);
        Candidates fromReceiver = null;

        for (int i = 0; i < args.length; i++) {
            SourceValue value = argValue(frame, call, i);

            if (value == null) {
                continue;
            }

            for (AbstractInsnNode producer : value.insns) {
                if (!(producer instanceof InvokeDynamicInsnNode indy)) {
                    continue;
                }

                if (fromReceiver == null) {
                    fromReceiver = Candidates.create();
                    resolve(receiverValue(frame, call), frames, method, cl, fromReceiver, new HashSet<>(), 0);
                }

                if (!fromReceiver.isEmpty()) {
                    bindFunctionalParameters(cl, indy, fromReceiver, worklist, visited);
                }
            }
        }
    }

    /**
     * Records which lambdas a call site hands to which callee parameter - the caller half of the lambda-argument link,
     * for a lambda that gets its values from inside the callee rather than from the receiver
     * {@link #bindLambdaParameters} looks at. Re-queued on growth, like {@link #recordCandidates}.
     */
    private void recordFunctionalArguments(MethodRef callee, MethodInsnNode call, Frame<SourceValue> frame, Deque<MethodRef> worklist,
                                           Set<String> visited) {
        Type[] args = Type.getArgumentTypes(call.desc);

        for (int i = 0; i < args.length; i++) {
            SourceValue value = argValue(frame, call, i);

            if (value == null) {
                continue;
            }

            for (AbstractInsnNode producer : value.insns) {
                if (!(producer instanceof InvokeDynamicInsnNode indy)) {
                    continue;
                }

                int captured = Type.getArgumentTypes(indy.desc).length;

                for (Object arg : indy.bsmArgs) {
                    if (!(arg instanceof Handle handle) || handle.getTag() < Opcodes.H_INVOKEVIRTUAL
                            || !shouldRecurse(handle.getOwner())) {
                        continue;
                    }

                    Set<Functional> known = functionalArguments.computeIfAbsent(callee.key(), (key) -> new HashMap<>())
                            .computeIfAbsent(i, (index) -> new HashSet<>());

                    if (known.add(new Functional(handle, captured)) && visited.remove(callee.key())) {
                        worklist.add(callee);
                    }
                }
            }
        }
    }

    /**
     * Callee half of the lambda-argument link: a call on a parameter that holds a lambda feeds the lambda's body. The
     * binding is positional - the {@code n}-th argument of {@code consumer.accept(...)} is the {@code n}-th value the
     * body receives from the functional interface.
     *
     * <p>Argument types are not filtered by {@link #carriesBlocks} here, unlike everywhere else: a functional
     * interface's descriptor is erased, so the implementation method's own parameter type is what decides.
     */
    private void bindFunctionalCandidates(ClassLoader cl, MethodInsnNode call, Frame<SourceValue> frame, Frame<SourceValue>[] frames,
                                          MethodNode method, Deque<MethodRef> worklist, Set<String> visited) {
        Map<Integer, Set<Functional>> known = currentMethodKey != null ? functionalArguments.get(currentMethodKey) : null;

        if (known == null || call.getOpcode() == Opcodes.INVOKESTATIC) {
            return;
        }

        SourceValue receiver = receiverValue(frame, call);
        Set<Functional> functionals = new HashSet<>();

        if (receiver != null) {
            for (AbstractInsnNode producer : receiver.insns) {
                if (producer instanceof VarInsnNode local && local.getOpcode() == Opcodes.ALOAD) {
                    functionals.addAll(known.getOrDefault(parameterIndex(method, local.var), Set.of()));
                }
            }
        }

        if (functionals.isEmpty()) {
            return;
        }

        Type[] args = Type.getArgumentTypes(call.desc);

        for (int i = 0; i < args.length; i++) {
            Candidates resolved = Candidates.create();

            resolve(argValue(frame, call, i), frames, method, cl, resolved, new HashSet<>(), 0);

            if (resolved.isEmpty()) {
                continue;
            }

            for (Functional functional : functionals) {
                bindFunctionalArgument(cl, functional, i, resolved, worklist, visited);
            }
        }
    }

    /** Binds one positional functional argument to the matching parameter of a lambda body. */
    private void bindFunctionalArgument(ClassLoader cl, Functional functional, int argIndex, Candidates candidates,
                                        Deque<MethodRef> worklist, Set<String> visited) {
        Handle handle = functional.handle();
        Type[] implArgs = Type.getArgumentTypes(handle.getDesc());
        int index = functional.firstFunctionalParameter() + argIndex;

        if (index < 0 || index >= implArgs.length) {
            return;
        }

        Class<?> type = loadClass(cl, implArgs[index].getInternalName());

        if (type != null && carriesBlocks(type)) {
            recordCandidates(new MethodRef(handle.getOwner(), handle.getName(), handle.getDesc()), index, candidates,
                    worklist, visited);
        }
    }

    /**
     * Binds {@code candidates} to the parameters of a lambda body that come from the functional interface. An
     * {@code INVOKEDYNAMIC} consumes exactly the captured values off the stack, so the implementation method's
     * parameters start with the captures and the functional arguments make up the rest.
     */
    private void bindFunctionalParameters(ClassLoader cl, InvokeDynamicInsnNode indy, Candidates candidates,
                                          Deque<MethodRef> worklist, Set<String> visited) {
        int captured = Type.getArgumentTypes(indy.desc).length;

        for (Object arg : indy.bsmArgs) {
            if (!(arg instanceof Handle handle) || handle.getTag() < Opcodes.H_INVOKEVIRTUAL
                    || !shouldRecurse(handle.getOwner())) {
                continue;
            }

            Type[] implArgs = Type.getArgumentTypes(handle.getDesc());
            int first = Math.max(new Functional(handle, captured).firstFunctionalParameter(), 0);

            for (int i = first; i < implArgs.length; i++) {
                Class<?> type = loadClass(cl, implArgs[i].getInternalName());

                if (type != null && carriesBlocks(type)) {
                    recordCandidates(new MethodRef(handle.getOwner(), handle.getName(), handle.getDesc()), i, candidates,
                            worklist, visited);
                }
            }
        }
    }

    /** Adds call-site values to a callee parameter, re-queueing the callee if it was already analyzed without them. */
    private void recordCandidates(MethodRef callee, int parameter, Candidates candidates, Deque<MethodRef> worklist, Set<String> visited) {
        Candidates known = parameterCandidates.computeIfAbsent(callee.key(), (key) -> new HashMap<>())
                .computeIfAbsent(parameter, (index) -> Candidates.create());

        if (known.addAll(candidates) && visited.remove(callee.key())) {
            worklist.add(callee);
        }
    }

    /** Callee half of the interprocedural link: a parameter resolves to whatever its call sites were seen passing in. */
    private void addParameterCandidates(VarInsnNode local, MethodNode method, Candidates out) {
        Map<Integer, Candidates> known = currentMethodKey != null ? parameterCandidates.get(currentMethodKey) : null;

        if (local.getOpcode() != Opcodes.ALOAD || known == null) {
            return;
        }

        Candidates candidates = known.get(parameterIndex(method, local.var));

        if (candidates != null) {
            out.addAll(candidates);
        }
    }

    /** Maps a local variable slot back to its parameter position, or {@code -1} if the slot is not a parameter. */
    private static int parameterIndex(MethodNode method, int slot) {
        Type[] args = Type.getArgumentTypes(method.desc);
        int current = (method.access & Opcodes.ACC_STATIC) != 0 ? 0 : 1;

        for (int i = 0; i < args.length; i++) {
            if (current == slot) {
                return i;
            }

            current += args[i].getSize();
        }

        return -1;
    }

    /** Types that can carry a concrete block into a placement, and are therefore worth following. */
    private static boolean carriesBlocks(Class<?> type) {
        return Block.class.isAssignableFrom(type) || BlockState.class.isAssignableFrom(type)
                || TagKey.class.isAssignableFrom(type);
    }

    /**
     * Queues the implementation methods referenced by an {@code INVOKEDYNAMIC}'s bootstrap arguments. Covers
     * {@code LambdaMetafactory} without depending on it: any method handle among the arguments is a body worth
     * analyzing.
     */
    private void queueBootstrapTargets(InvokeDynamicInsnNode indy, boolean siteGuarded, boolean siteUnguarded,
                                       Deque<MethodRef> worklist, Set<String> visited) {
        for (Object arg : indy.bsmArgs) {
            // Tags below H_INVOKEVIRTUAL are field handles, whose descriptor would never match a method.
            if (arg instanceof Handle handle && handle.getTag() >= Opcodes.H_INVOKEVIRTUAL
                    && shouldRecurse(handle.getOwner())) {
                // Guardedness is taken from where the lambda is created, not from where it is invoked.
                markReached(new MethodRef(handle.getOwner(), handle.getName(), handle.getDesc()), siteGuarded,
                        siteUnguarded, worklist, visited);
            }
        }
    }

    /**
     * Resolves a stack value (producer instructions) to concrete blocks and block tags, following
     * defaultBlockState()/setValue() chains.
     */
    private void resolve(SourceValue value, Frame<SourceValue>[] frames, MethodNode method, ClassLoader cl,
                         Candidates out, Set<AbstractInsnNode> guard, int depth) {
        if (value == null || depth > MAX_RESOLVE_DEPTH) {
            return;
        }

        for (AbstractInsnNode producer : value.insns) {
                // The analyzer merges both branches of a dead flag test into one stack value, so the dead half has
                // to be dropped here too.
            if (currentReachable != null && !currentReachable.contains(producer)) {
                continue;
            }

            if (!guard.add(producer)) {
                continue;
            }

            if (producer instanceof FieldInsnNode field && producer.getOpcode() == Opcodes.GETSTATIC) {
                addFieldValue(cl, field, out);
            } else if (producer instanceof FieldInsnNode field && producer.getOpcode() == Opcodes.GETFIELD) {
                addInstanceFieldValue(cl, field, out);
            } else if (producer instanceof VarInsnNode local) {
                SourceValue stored = throughLocal(local, frames, method);

                if (stored != null && !stored.insns.isEmpty()) {
                    resolve(stored, frames, method, cl, out, guard, depth + 1);
                } else {
                    addParameterCandidates(local, method, out);
                }
            } else if (producer instanceof TypeInsnNode cast && producer.getOpcode() == Opcodes.CHECKCAST) {
                // Optional#get() and friends return Object; the cast identifies the block the call produced.
                resolve(stackTop(cast, frames, method), frames, method, cl, out, guard, depth + 1);
            } else if (producer instanceof MethodInsnNode call) {
                int index = method.instructions.indexOf(call);
                Frame<SourceValue> frame = index >= 0 && index < frames.length ? frames[index] : null;

                if (frame == null) {
                    continue;
                }

                // The produced value was computed from the receiver and the arguments, so both are dependencies.
                if (call.getOpcode() != Opcodes.INVOKESTATIC) {
                    resolve(receiverValue(frame, call), frames, method, cl, out, guard, depth + 1);
                }

                Type[] args = Type.getArgumentTypes(call.desc);

                for (int i = 0; i < args.length; i++) {
                    Class<?> argClass = loadClass(cl, args[i].getInternalName());

                    if (argClass != null && carriesBlocks(argClass)) {
                        resolve(argValue(frame, call, i), frames, method, cl, out, guard, depth + 1);
                    }
                }

                resolveReturnValue(cl, callee(cl, call, frame, method), call, out);
            }
        }
    }

    /**
     * Follows a call into the helper that produced the value, when neither its receiver nor its arguments carry the
     * block. Reads of the world itself are excluded: a reader answers out-of-bounds positions with sentinel states
     * ({@code ProtoChunk#getBlockState} returns {@code VOID_AIR}), which a feature copying a state back into the world
     * would otherwise report.
     */
    private void resolveReturnValue(ClassLoader cl, MethodRef callee, MethodInsnNode call, Candidates out) {
        Class<?> callOwner = loadClass(cl, call.owner);

        if (!shouldRecurse(callee.owner) || callOwner == null || BlockGetter.class.isAssignableFrom(callOwner)) {
            return;
        }

        Type returnType = Type.getReturnType(call.desc);
        Class<?> returnClass = returnType.getSort() == Type.OBJECT ? loadClass(cl, returnType.getInternalName()) : null;

        if (returnClass != null && carriesBlocks(returnClass)) {
            out.addAll(returnedCandidates(cl, callee));
        }
    }

    private Candidates returnedCandidates(ClassLoader cl, MethodRef ref) {
        Candidates known = returnedValues.get(ref.key());

        if (known != null) {
            return known;
        }

        Candidates collected = Candidates.create();

        if (analyzedReturns >= MAX_METHODS || inProgress.size() >= MAX_NESTED_RESOLUTIONS) {
            cuts.add(BUDGET_CUT);
            return collected;
        }

        if (!inProgress.add(ref.key())) {
            cuts.add(ref.key());
            return collected;
        }

        int cutsBefore = cuts.size();

        try {
            Declaration declaration = declaration(cl, ref.owner, ref.name, ref.desc);

            if (declaration == null || declaration.isAbstract() || declaration.method().instructions.size() == 0) {
                return collected;
            }

            Frame<SourceValue>[] frames = frames(declaration.owner(), declaration.method());

            if (frames == null) {
                return collected;
            }

            analyzedReturns++;
            collectStackTops(cl, declaration.owner().name, declaration.method(), frames,
                    (insn) -> insn.getOpcode() == Opcodes.ARETURN, collected);
        } finally {
            inProgress.remove(ref.key());
        }

        if (isComplete(ref.key(), cutsBefore)) {
            returnedValues.put(ref.key(), collected);
        }

        return collected;
    }

    /**
     * Blocks a {@code final} instance field can hold, read out of the {@code PUTFIELD}s in its owner's constructors -
     * a {@code GETFIELD} has no value to read reflectively, since {@link #scan} is handed a {@link Class}, never an
     * instance.
     *
     * <p>Restricted to {@code final} fields: anything else can be reassigned from outside the constructor.
     */
    private void addInstanceFieldValue(ClassLoader cl, FieldInsnNode field, Candidates out) {
        String key = field.owner + '#' + field.name + ':' + field.desc;
        Candidates known = instanceFieldValues.get(key);

        if (known != null) {
            out.addAll(known);
            return;
        }

        if (!shouldRecurse(field.owner) || !isFinalBlockField(cl, field)) {
            return;
        }

        if (inProgress.size() >= MAX_NESTED_RESOLUTIONS) {
            cuts.add(BUDGET_CUT);
            return;
        }

        if (!inProgress.add(key)) {
            cuts.add(key);
            return;
        }

        int cutsBefore = cuts.size();

        try {
            ClassNode owner = classNode(cl, field.owner);

            if (owner == null) {
                return;
            }

            Candidates collected = Candidates.create();

            for (MethodNode method : owner.methods) {
                Frame<SourceValue>[] frames = CONSTRUCTOR.equals(method.name) ? frames(owner, method) : null;

                if (frames != null) {
                    collectStackTops(cl, owner.name, method, frames, (insn) -> insn.getOpcode() == Opcodes.PUTFIELD
                            && insn instanceof FieldInsnNode store && store.name.equals(field.name)
                            && store.desc.equals(field.desc), collected);
                }
            }

            if (isComplete(key, cutsBefore)) {
                instanceFieldValues.put(key, collected);
            }

            out.addAll(collected);
        } finally {
            inProgress.remove(key);
        }
    }

    private boolean isComplete(String key, int cutsBefore) {
        List<String> own = cuts.subList(cutsBefore, cuts.size());
        boolean complete = own.stream().allMatch(key::equals);

        own.removeIf(key::equals);
        return complete;
    }

    /** Whether a field is declared {@code final} and typed to carry a block, checked on the bytecode, not reflectively. */
    private static boolean isFinalBlockField(ClassLoader cl, FieldInsnNode field) {
        ClassNode owner = classNode(cl, field.owner);
        Type type = Type.getType(field.desc);

        if (owner == null || type.getSort() != Type.OBJECT) {
            return false;
        }

        Class<?> fieldType = loadClass(cl, type.getInternalName());

        if (fieldType == null || !carriesBlocks(fieldType)) {
            return false;
        }

        return owner.fields.stream().anyMatch((node) -> node.name.equals(field.name) && node.desc.equals(field.desc)
                && (node.access & Opcodes.ACC_FINAL) != 0);
    }

    /**
     * Resolves the stack top at every reachable instruction the selector accepts, inside a method other than the one
     * being walked. {@link #resolve} reads the current method out of {@link #currentMethodKey}/{@link #currentReachable},
     * so both have to be swapped for the duration and put back afterwards.
     */
    private void collectStackTops(ClassLoader cl, String ownerName, MethodNode method, Frame<SourceValue>[] frames,
                                  Predicate<AbstractInsnNode> selector, Candidates out) {
        String previousKey = currentMethodKey;
        String previousOwner = currentOwner;
        Set<AbstractInsnNode> previousReachable = currentReachable;

        currentMethodKey = MethodRef.key(ownerName, method.name, method.desc);
        currentOwner = ownerName;
        currentReachable = reachable(cl, method);

        try {
            for (AbstractInsnNode insn : method.instructions.toArray()) {
                if (currentReachable.contains(insn) && selector.test(insn)) {
                    resolve(stackTop(insn, frames, method), frames, method, cl, out, new HashSet<>(), 1);
                }
            }
        } finally {
            currentMethodKey = previousKey;
            currentOwner = previousOwner;
            currentReachable = previousReachable;
        }
    }

    /**
     * Hops one step across a local variable, which {@link SourceInterpreter} treats as an opaque producer: a load's
     * producer is the load itself, not the value that was stored. A load resolves to whatever the slot holds at that
     * point (the stores reaching it), and a store resolves to the value on top of the stack when it ran.
     *
     * <p>Returns {@code null} for a slot that holds a method parameter, which has no producer instruction to follow.
     */
    private static SourceValue throughLocal(VarInsnNode local, Frame<SourceValue>[] frames, MethodNode method) {
        int index = method.instructions.indexOf(local);
        Frame<SourceValue> frame = index >= 0 && index < frames.length ? frames[index] : null;

        if (frame == null) {
            return null;
        }

        // ILOAD/ISTORE are here for guard detection, which follows boolean locals.
        if (local.getOpcode() == Opcodes.ALOAD || local.getOpcode() == Opcodes.ILOAD) {
            return local.var < frame.getLocals() ? frame.getLocal(local.var) : null;
        }

        if (local.getOpcode() == Opcodes.ASTORE || local.getOpcode() == Opcodes.ISTORE) {
            return frame.getStackSize() > 0 ? frame.getStack(frame.getStackSize() - 1) : null;
        }

        return null;
    }

    /** The value an instruction consumed from the top of the stack, for single-operand pass-through nodes. */
    private static SourceValue stackTop(AbstractInsnNode insn, Frame<SourceValue>[] frames, MethodNode method) {
        int index = method.instructions.indexOf(insn);
        Frame<SourceValue> frame = index >= 0 && index < frames.length ? frames[index] : null;

        return frame != null && frame.getStackSize() > 0 ? frame.getStack(frame.getStackSize() - 1) : null;
    }

    @SuppressWarnings("unchecked")
    private void addFieldValue(ClassLoader cl, FieldInsnNode field, Candidates out) {
        Type type = Type.getType(field.desc);

        if (type.getSort() != Type.OBJECT) {
            return;
        }

        Class<?> fieldType = loadClass(cl, type.getInternalName());

        if (fieldType == null) {
            return;
        }

        boolean isBlock = Block.class.isAssignableFrom(fieldType);
        boolean isState = BlockState.class.isAssignableFrom(fieldType);
        boolean isTag = TagKey.class.isAssignableFrom(fieldType);

        if (!isBlock && !isState && !isTag) {
            return;
        }

        Object staticValue = staticFieldValue(cl, field.owner, field.name);

        if (staticValue instanceof Block block) {
            out.blocks().add(block);
        } else if (staticValue instanceof BlockState state) {
            out.blocks().add(state.getBlock());
        } else if (staticValue instanceof TagKey<?> tag && tag.registry().equals(Registries.BLOCK)) {
            out.tags().add((TagKey<Block>) tag);
        }
    }


    /**
     * Instructions that only run when a test on the {@code FeatureConfiguration} passed, by control dependence per
     * conditional jump: what is reachable from one successor but not from the other runs only when that branch was
     * taken. Nested regions need no extra work, since an outer region already contains them.
     */
    private Set<AbstractInsnNode> configGuardedInstructions(ClassLoader cl, MethodNode method, Frame<SourceValue>[] frames) {
        Set<AbstractInsnNode> guarded = new HashSet<>();

        for (AbstractInsnNode insn : method.instructions.toArray()) {
            if (!(insn instanceof JumpInsnNode jump) || jump.getOpcode() == Opcodes.GOTO
                    || !currentReachable.contains(insn) || !isConfigCondition(cl, jump, frames, method)) {
                continue;
            }

            Set<AbstractInsnNode> fromTaken = reachableFrom(jump.label);
            Set<AbstractInsnNode> fromNext = reachableFrom(jump.getNext());

            fromTaken.stream().filter((node) -> !fromNext.contains(node)).forEach(guarded::add);
            fromNext.stream().filter((node) -> !fromTaken.contains(node)).forEach(guarded::add);
        }

        return guarded;
    }

    /** Forward walk from one CFG node, restricted to the instructions that survived {@link #reachableInstructions}. */
    private Set<AbstractInsnNode> reachableFrom(AbstractInsnNode start) {
        Set<AbstractInsnNode> reached = new HashSet<>();
        Deque<AbstractInsnNode> worklist = new ArrayDeque<>();

        worklist.add(start);

        while (!worklist.isEmpty()) {
            AbstractInsnNode insn = worklist.poll();

            if (insn == null || !currentReachable.contains(insn) || !reached.add(insn)) {
                continue;
            }

            int opcode = insn.getOpcode();

            if (insn instanceof JumpInsnNode jump) {
                worklist.add(jump.label);

                if (jump.getOpcode() != Opcodes.GOTO) {
                    worklist.add(jump.getNext());
                }
            } else if (insn instanceof TableSwitchInsnNode tableSwitch) {
                worklist.add(tableSwitch.dflt);
                worklist.addAll(tableSwitch.labels);
            } else if (insn instanceof LookupSwitchInsnNode lookupSwitch) {
                worklist.add(lookupSwitch.dflt);
                worklist.addAll(lookupSwitch.labels);
            } else if (!(opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN) && opcode != Opcodes.ATHROW) {
                worklist.add(insn.getNext());
            }
        }

        return reached;
    }

    /** Whether a conditional jump tests a value that came out of the configuration. */
    private boolean isConfigCondition(ClassLoader cl, JumpInsnNode jump, Frame<SourceValue>[] frames, MethodNode method) {
        int index = method.instructions.indexOf(jump);
        Frame<SourceValue> frame = index >= 0 && index < frames.length ? frames[index] : null;
        int opcode = jump.getOpcode();
        int operands = opcode >= Opcodes.IF_ICMPEQ && opcode <= Opcodes.IF_ACMPNE ? 2 : 1;

        if (frame == null || frame.getStackSize() < operands) {
            return false;
        }

        for (int i = 0; i < operands; i++) {
            if (isConfigSelectiveTest(frame.getStack(frame.getStackSize() - 1 - i), frames, method, cl, new HashSet<>(), 0)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Whether a boolean value is an identity test of a block, state or fluid that came out of the configuration -
     * {@code configuration.hatState.is(Blocks.NETHER_WART_BLOCK)}, or {@code configuration.fluid()}'s state tested
     * against {@code FluidTags.WATER}.
     *
     * <p>Being config-derived is deliberately not enough: a loop bound ({@code l < configuration.tries()}) or an
     * iteration over a configuration's list is config-derived too, yet always runs. An identity test is the shape that
     * actually <i>selects</i>, so only that is counted.
     */
    private boolean isConfigSelectiveTest(SourceValue value, Frame<SourceValue>[] frames, MethodNode method, ClassLoader cl,
                                          Set<AbstractInsnNode> guard, int depth) {
        if (value == null || depth > MAX_RESOLVE_DEPTH) {
            return false;
        }

        for (AbstractInsnNode producer : value.insns) {
            if (!currentReachable.contains(producer) || !guard.add(producer)) {
                continue;
            }

            if (producer instanceof MethodInsnNode call) {
                int index = method.instructions.indexOf(call);
                Frame<SourceValue> frame = index >= 0 && index < frames.length ? frames[index] : null;

                if (frame != null && isStateIdentityTest(cl, call)
                        && isConfigDerived(receiverValue(frame, call), frames, method, cl, new HashSet<>(), 0)) {
                    return true;
                }
            } else if (producer instanceof VarInsnNode local) {
                SourceValue stored = throughLocal(local, frames, method);

                if (stored != null && !stored.insns.isEmpty()) {
                    if (isConfigSelectiveTest(stored, frames, method, cl, guard, depth + 1)) {
                        return true;
                    }
                } else if (isTaintedParameter(local, method)) {
                    return true;
                }
            }
        }

        return false;
    }

    /** Whether a call is a boolean identity test on a block, state or fluid, whichever end of the hierarchy declares it. */
    private static boolean isStateIdentityTest(ClassLoader cl, MethodInsnNode call) {
        if (call.getOpcode() == Opcodes.INVOKESTATIC || !Type.BOOLEAN_TYPE.equals(Type.getReturnType(call.desc))) {
            return false;
        }

        Class<?> owner = loadClass(cl, call.owner);

        if (owner == null) {
            return false;
        }

        // Either direction: BlockState#is is declared on BlockBehaviour.BlockStateBase, which BlockState extends.
        return isRelated(owner, BlockState.class) || isRelated(owner, Block.class) || isRelated(owner, FluidState.class);
    }

    private static boolean isRelated(Class<?> owner, Class<?> type) {
        return owner.isAssignableFrom(type) || type.isAssignableFrom(owner);
    }

    /**
     * Whether a stack value was computed from the {@code FeatureConfiguration}. Backwards over the same producer graph
     * {@link #resolve} walks, but collecting a yes/no instead of blocks. A configuration is recognized by type, never by
     * name: reading a field <i>of</i> one, calling a method <i>on</i> one (a record accessor), or receiving one as a
     * declared parameter or return value ({@code FeaturePlaceContext#config()}) all count.
     */
    private boolean isConfigDerived(SourceValue value, Frame<SourceValue>[] frames, MethodNode method, ClassLoader cl,
                                    Set<AbstractInsnNode> guard, int depth) {
        if (value == null || depth > MAX_RESOLVE_DEPTH) {
            return false;
        }

        for (AbstractInsnNode producer : value.insns) {
            if (!currentReachable.contains(producer) || !guard.add(producer)) {
                continue;
            }

            if (producer instanceof FieldInsnNode field) {
                if (isConfiguration(cl, Type.getObjectType(field.owner)) || isConfiguration(cl, Type.getType(field.desc))) {
                    return true;
                }

                if (producer.getOpcode() == Opcodes.GETFIELD
                        && isConfigDerived(stackTop(producer, frames, method), frames, method, cl, guard, depth + 1)) {
                    return true;
                }
            } else if (producer instanceof MethodInsnNode call) {
                if (isConfiguration(cl, Type.getObjectType(call.owner)) || isConfiguration(cl, Type.getReturnType(call.desc))) {
                    return true;
                }

                int index = method.instructions.indexOf(call);
                Frame<SourceValue> frame = index >= 0 && index < frames.length ? frames[index] : null;

                if (frame == null) {
                    continue;
                }

                if (call.getOpcode() != Opcodes.INVOKESTATIC
                        && isConfigDerived(receiverValue(frame, call), frames, method, cl, guard, depth + 1)) {
                    return true;
                }

                for (int i = 0; i < Type.getArgumentTypes(call.desc).length; i++) {
                    if (isConfigDerived(argValue(frame, call, i), frames, method, cl, guard, depth + 1)) {
                        return true;
                    }
                }
            } else if (producer instanceof TypeInsnNode cast && producer.getOpcode() == Opcodes.CHECKCAST) {
                if (isConfigDerived(stackTop(cast, frames, method), frames, method, cl, guard, depth + 1)) {
                    return true;
                }
            } else if (producer instanceof VarInsnNode local) {
                SourceValue stored = throughLocal(local, frames, method);

                if (stored != null && !stored.insns.isEmpty()) {
                    if (isConfigDerived(stored, frames, method, cl, guard, depth + 1)) {
                        return true;
                    }
                } else if (isConfigParameter(cl, local, method)) {
                    return true;
                }
            }
        }

        return false;
    }

    /** Whether a slot holds a parameter declared as a configuration. */
    private static boolean isConfigParameter(ClassLoader cl, VarInsnNode local, MethodNode method) {
        int index = parameterIndex(method, local.var);

        return index >= 0 && isConfiguration(cl, Type.getArgumentTypes(method.desc)[index]);
    }

    /** Whether a slot holds a {@code boolean} parameter that call sites fill with a config-selective test's result. */
    private boolean isTaintedParameter(VarInsnNode local, MethodNode method) {
        int index = parameterIndex(method, local.var);

        return index >= 0 && currentMethodKey != null
                && configTaintedParameters.getOrDefault(currentMethodKey, Set.of()).contains(index);
    }

    /**
     * Records that a call site fills a {@code boolean} parameter with a config-derived value, the interprocedural half
     * of guard detection.
     *
     * <p>Only {@code boolean} parameters are tracked, and only when the value is a config-<i>selective</i> test
     * ({@link #isConfigSelectiveTest}), not merely config-derived. Leaving anything else unrecognized keeps the block
     * reported unconditionally, which is the safe direction.
     */
    private void recordConfigTaint(ClassLoader cl, MethodRef callee, MethodInsnNode call, Frame<SourceValue> frame, Frame<SourceValue>[] frames,
                                   MethodNode method, Deque<MethodRef> worklist, Set<String> visited) {
        Type[] args = Type.getArgumentTypes(call.desc);

        for (int i = 0; i < args.length; i++) {
            if (!Type.BOOLEAN_TYPE.equals(args[i])
                    || !isConfigSelectiveTest(argValue(frame, call, i), frames, method, cl, new HashSet<>(), 0)) {
                continue;
            }

            if (configTaintedParameters.computeIfAbsent(callee.key(), (key) -> new HashSet<>()).add(i)
                    && visited.remove(callee.key())) {
                worklist.add(callee);
            }
        }
    }

    private static boolean isConfiguration(ClassLoader cl, Type type) {
        if (type.getSort() != Type.OBJECT) {
            return false;
        }

        Class<?> candidate = loadClass(cl, type.getInternalName());

        return candidate != null && FeatureConfiguration.class.isAssignableFrom(candidate);
    }


    private static Set<AbstractInsnNode> reachable(ClassLoader cl, MethodNode method) {
        return REACHABLE_CACHE.computeIfAbsent(method, (m) -> reachableInstructions(cl, m));
    }

    private static boolean isPrimitiveOnly(ClassNode owner, MethodNode method) {
        Type type = Type.getMethodType(method.desc);

        return "java/lang/Object".equals(owner.superName)
                && isPrimitive(type.getReturnType())
                && Arrays.stream(type.getArgumentTypes()).allMatch(FeatureBytecodeScanner::isPrimitive)
                && owner.fields.stream().allMatch((field) -> isPrimitive(Type.getType(field.desc)));
    }

    private static boolean isPrimitive(Type type) {
        Type element = type.getSort() == Type.ARRAY ? type.getElementType() : type;

        return element.getSort() < Type.ARRAY;
    }

    /**
     * Forward control-flow sweep that folds tests on {@code static final boolean} flags, so a branch that can never
     * run places nothing.
     *
     * <p>Only {@code IFEQ}/{@code IFNE} directly on a {@code GETSTATIC} of a final boolean is folded, and only when
     * the value can be read reflectively; anything else keeps both successors, so this can never prune live code.
     */
    private static Set<AbstractInsnNode> reachableInstructions(ClassLoader cl, MethodNode method) {
        Set<AbstractInsnNode> reachable = new HashSet<>();
        Deque<AbstractInsnNode> worklist = new ArrayDeque<>();

        if (method.instructions.getFirst() != null) {
            worklist.add(method.instructions.getFirst());
        }

        // A handler is entered by the JVM, not by an edge from the guarded region, so it has no predecessor to reach it.
        method.tryCatchBlocks.forEach((handler) -> worklist.add(handler.handler));

        while (!worklist.isEmpty()) {
            AbstractInsnNode insn = worklist.poll();

            if (insn == null || !reachable.add(insn)) {
                continue;
            }

            int opcode = insn.getOpcode();

            if (insn instanceof JumpInsnNode jump) {
                Boolean taken = jump.getOpcode() == Opcodes.GOTO ? Boolean.TRUE : constantBranch(cl, jump);

                if (taken == null || taken) {
                    worklist.add(jump.label);
                }

                if (taken == null || !taken) {
                    worklist.add(jump.getNext());
                }
            } else if (insn instanceof TableSwitchInsnNode tableSwitch) {
                worklist.add(tableSwitch.dflt);
                worklist.addAll(tableSwitch.labels);
            } else if (insn instanceof LookupSwitchInsnNode lookupSwitch) {
                worklist.add(lookupSwitch.dflt);
                worklist.addAll(lookupSwitch.labels);
            } else if (!(opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN) && opcode != Opcodes.ATHROW) {
                worklist.add(insn.getNext());
            }
        }

        return reachable;
    }

    /** Whether a conditional jump is statically always/never taken, or {@code null} if that is not decidable. */
    private static Boolean constantBranch(ClassLoader cl, JumpInsnNode jump) {
        if (jump.getOpcode() != Opcodes.IFEQ && jump.getOpcode() != Opcodes.IFNE) {
            return null;
        }

        AbstractInsnNode previous = jump.getPrevious();

        while (previous != null && previous.getOpcode() < 0) {
            previous = previous.getPrevious();
        }

        if (!(previous instanceof FieldInsnNode field) || previous.getOpcode() != Opcodes.GETSTATIC
                || !Type.BOOLEAN_TYPE.getDescriptor().equals(field.desc)) {
            return null;
        }

        Boolean value = constantFlag(cl, field.owner, field.name);

        return value == null ? null : jump.getOpcode() == Opcodes.IFEQ ? !value : value;
    }

    /** Reads a {@code static final boolean} field's value, or {@code null} if it is not one or cannot be read. */
    private static Boolean constantFlag(ClassLoader cl, String ownerInternal, String name) {
        try {
            Class<?> owner = loadClass(cl, ownerInternal);

            if (owner == null) {
                return null;
            }

            Field field = owner.getDeclaredField(name);

            if (!Modifier.isStatic(field.getModifiers()) || !Modifier.isFinal(field.getModifiers())) {
                return null;
            }

            field.setAccessible(true);
            return field.get(null) instanceof Boolean flag ? flag : null;
        } catch (Throwable t) {
            return null;
        }
    }


    private static SourceValue receiverValue(Frame<SourceValue> frame, MethodInsnNode call) {
        int base = frame.getStackSize() - consumedEntries(call);
        return base >= 0 ? frame.getStack(base) : null;
    }

    private static SourceValue argValue(Frame<SourceValue> frame, MethodInsnNode call, int argIndex) {
        boolean isStatic = call.getOpcode() == Opcodes.INVOKESTATIC;
        // In the ASM analysis framework the operand stack holds ONE entry per value (long/double are not double-counted).
        int offset = frame.getStackSize() - consumedEntries(call) + (isStatic ? 0 : 1) + argIndex;
        return offset >= 0 && offset < frame.getStackSize() ? frame.getStack(offset) : null;
    }

    private static int consumedEntries(MethodInsnNode call) {
        int entries = call.getOpcode() == Opcodes.INVOKESTATIC ? 0 : 1;
        return entries + Type.getArgumentTypes(call.desc).length;
    }


    private static Frame<SourceValue>[] frames(ClassNode owner, MethodNode method) {
        if (isPrimitiveOnly(owner, method)) {
            return null;
        }

        return FRAME_CACHE.computeIfAbsent(method, (m) -> Optional.ofNullable(analyze(owner, m))).orElse(null);
    }

    private static Frame<SourceValue>[] analyze(ClassNode owner, MethodNode method) {
        try {
            return new Analyzer<>(new SourceInterpreter()).analyze(owner.name, method);
        } catch (Throwable t) {
            LOGGER.debug("Analyzer failed for {}.{}{}", owner.name, method.name, method.desc);
            return null;
        }
    }

    /**
     * Queues the implementations of an abstract method on the classes of registered blocks, for an abstract call whose
     * receiver is some object found in the world rather than the feature itself.
     *
     * <p>The block registry is the only implementor index available, which also bounds the blow-up: a method declared
     * on a wide base type resolves to hundreds of classes and is dropped by {@link #MAX_IMPLEMENTORS}.
     */
    private void queueImplementors(ClassLoader cl, MethodRef ref, Deque<MethodRef> worklist, Set<String> visited) {
        Class<?> declaring = loadClass(cl, ref.owner);

        if (declaring == null) {
            return;
        }

        // The dispatch is not a call site of its own, so an implementation inherits how the abstract reference itself
        // was reached.
        boolean siteGuarded = reachedGuarded.contains(ref.key());
        boolean siteUnguarded = reachedUnguarded.contains(ref.key()) || !siteGuarded;

        for (String implementor : IMPLEMENTOR_CACHE.computeIfAbsent(ref.owner, (name) -> implementors(declaring))) {
            markReached(new MethodRef(implementor, ref.name, ref.desc), siteGuarded, siteUnguarded, worklist, visited);
        }
    }

    private static Set<String> implementors(Class<?> declaring) {
        Set<String> found = new HashSet<>();

        for (Block block : BuiltInRegistries.BLOCK) {
            if (declaring.isAssignableFrom(block.getClass())) {
                found.add(Type.getInternalName(block.getClass()));

                if (found.size() > MAX_IMPLEMENTORS) {
                    return Set.of();
                }
            }
        }

        return found;
    }

    private static ClassNode classNode(ClassLoader cl, String internalName) {
        return CLASS_NODE_CACHE.computeIfAbsent(internalName, (name) -> {
            try (InputStream is = cl.getResourceAsStream(name + ".class")) {
                if (is == null) {
                    return Optional.empty();
                }

                ClassNode node = new ClassNode();
                new ClassReader(is).accept(node, ClassReader.SKIP_FRAMES | ClassReader.SKIP_DEBUG);
                return Optional.of(node);
            } catch (Throwable t) {
                return Optional.empty();
            }
        }).orElse(null);
    }

    /** Resolves a method reference to the class that actually declares it, walking up the superclass chain. */
    private static Declaration declaration(ClassLoader cl, String internalName, String name, String desc) {
        ClassNode owner = classNode(cl, internalName);
        Deque<String> interfaces = new ArrayDeque<>();

        while (owner != null) {
            MethodNode method = findMethod(owner, name, desc);

            if (method != null) {
                return new Declaration(owner, method);
            }

            interfaces.addAll(owner.interfaces);
            owner = owner.superName != null ? classNode(cl, owner.superName) : null;
        }

        Set<String> seen = new HashSet<>();
        Declaration abstractDeclaration = null;

        while (!interfaces.isEmpty()) {
            String itfName = interfaces.poll();
            ClassNode itf = seen.add(itfName) ? classNode(cl, itfName) : null;

            if (itf == null) {
                continue;
            }

            MethodNode method = findMethod(itf, name, desc);

            if (method != null && (method.access & Opcodes.ACC_STATIC) == 0) {
                if ((method.access & Opcodes.ACC_ABSTRACT) == 0) {
                    return new Declaration(itf, method);
                }

                if (abstractDeclaration == null) {
                    abstractDeclaration = new Declaration(itf, method);
                }
            }

            interfaces.addAll(itf.interfaces);
        }

        return abstractDeclaration;
    }

    private static boolean isSubclass(ClassLoader cl, Class<?> type, String internalName) {
        Class<?> superType = loadClass(cl, internalName);

        return superType != null && superType != type && superType.isAssignableFrom(type);
    }

    private static MethodNode findMethod(ClassNode owner, String name, String desc) {
        for (MethodNode method : owner.methods) {
            if (method.name.equals(name) && method.desc.equals(desc)) {
                return method;
            }
        }

        return null;
    }

    private static Class<?> loadClass(ClassLoader cl, String internalName) {
        return CLASS_CACHE.computeIfAbsent(internalName, (name) -> {
            try {
                return Optional.of(Class.forName(Type.getObjectType(name).getClassName(), false, cl));
            } catch (Throwable t) {
                return Optional.empty();
            }
        }).orElse(null);
    }

    private static Object staticFieldValue(ClassLoader cl, String ownerInternal, String name) {
        try {
            Class<?> owner = loadClass(cl, ownerInternal);

            if (owner == null) {
                return null;
            }

            Field field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(null);
        } catch (Throwable t) {
            return null;
        }
    }

    private boolean shouldRecurse(String owner) {
        return owner.startsWith("net/minecraft/world/level/levelgen/")
                || owner.startsWith("net/minecraft/world/level/block/")
                || owner.startsWith(INTERMEDIARY_PREFIX)
                || (rootPkg != null && owner.startsWith(rootPkg));
    }

    /** Two leading segments of a class's package - the mod's own namespace, or {@code net/minecraft/} for vanilla. */
    private static String rootPackage(String internalName) {
        int first = internalName.indexOf('/');
        int second = first < 0 ? -1 : internalName.indexOf('/', first + 1);
        return second < 0 ? null : internalName.substring(0, second + 1);
    }

    /**
     * @param blocks                  blocks that flow into a placement sink
     * @param configConditionalBlocks the subset of {@code blocks} whose every placement is reached only through a test
     *                                on the {@code FeatureConfiguration} - so whether they are placed at all depends on
     *                                which configuration the feature is used with
     *                                (see {@link #configGuardedInstructions})
     * @param tags                    block tags that flow into a placement sink, left unexpanded so a caller can either
     *                                display the tag itself or resolve its current members
     * @param visitedMethods          methods analyzed, out of the {@link #MAX_METHODS} budget
     * @param methodLimitReached      whether the budget cut the walk short, so the results may be incomplete
     */
    public record ScanResult(Set<Block> blocks, Set<Block> configConditionalBlocks, Set<TagKey<Block>> tags,
                             int visitedMethods, boolean methodLimitReached) {
        public static final ScanResult EMPTY = new ScanResult(Set.of(), Set.of(), Set.of(), 0, false);
    }

    /**
     * A lambda body plus how many values the {@code INVOKEDYNAMIC} captured, which is what separates the captured
     * parameters of the implementation method from the ones the functional interface supplies.
     */
    private record Functional(Handle handle, int captured) {
        /** First parameter the interface supplies; -1 for an unbound reference, whose receiver is that argument. */
        int firstFunctionalParameter() {
            boolean hasReceiver = handle.getTag() != Opcodes.H_INVOKESTATIC && handle.getTag() != Opcodes.H_NEWINVOKESPECIAL;

            return hasReceiver ? captured - 1 : captured;
        }
    }

    /** What a value resolved to: concrete blocks, plus the block tags it was reached through. */
    private record Candidates(Set<Block> blocks, Set<TagKey<Block>> tags) {
        static Candidates create() {
            return new Candidates(new HashSet<>(), new HashSet<>());
        }

        boolean isEmpty() {
            return blocks.isEmpty() && tags.isEmpty();
        }

        boolean addAll(Candidates other) {
            boolean grown = blocks.addAll(other.blocks);

            return tags.addAll(other.tags) || grown;
        }
    }

    private record Declaration(ClassNode owner, MethodNode method) {
        boolean isAbstract() {
            return (method.access & Opcodes.ACC_ABSTRACT) != 0;
        }
    }

    private record MethodRef(String owner, String name, String desc) {
        static String key(String owner, String name, String desc) {
            return owner + '#' + name + desc;
        }

        String key() {
            return key(owner, name, desc);
        }
    }
}
