package com.yanny.aci.tooltip;

import com.yanny.aci.api.NumberExpr;
import com.yanny.aci.api.NumberInterval;
import com.yanny.aci.language.CoreLang;
import com.yanny.aci.language.IMultiKey;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

public class TooltipBuilder {
    static final char TRANSLATE_MARKER = '\uE000';
    static final char REGISTRY_MARKER = '\uE001';
    static final char TAG_MARKER = '\uE002';

    private IMultiKey translatableKey;
    private String rawKey;
    private String[] values;
    private Component componentValue;
    private TooltipNumber number;
    private List<NumberInterval> intervals;

    private boolean isArray = false;
    private boolean isAdvancedOnly = false;
    private boolean isError = false;
    private boolean isEmptyForced = false;
    private boolean forceVisible = false;
    private boolean isMergeable = false;

    private final List<TooltipNode> children = new ArrayList<>();

    @NotNull
    public static String translate(String key) {
        return TRANSLATE_MARKER + key;
    }

    @NotNull
    public static <T> String registryEntry(Registry<T> registry, T value) {
        return REGISTRY_MARKER + registry.key().identifier().toString() + " " + registry.getKey(value);
    }

    @NotNull
    public static String registryKey(ResourceKey<?> key) {
        return REGISTRY_MARKER + key.registry().toString() + " " + key.identifier();
    }

    @NotNull
    public static String tagKey(TagKey<?> key) {
        return TAG_MARKER + key.registry().identifier().toString() + " " + key.location();
    }

    @NotNull
    public static TooltipBuilder empty() {
        TooltipBuilder builder = new TooltipBuilder();

        builder.isEmptyForced = true;
        return builder;
    }

    @NotNull
    public static TooltipBuilder array(Consumer<TooltipBuilder> logic) {
        TooltipBuilder builder = new TooltipBuilder();

        builder.isArray = true;
        logic.accept(builder);
        return builder;
    }

    @NotNull
    public static TooltipBuilder array(Consumer<TooltipBuilder> logic, IMultiKey key) {
        TooltipBuilder outer = new TooltipBuilder();
        TooltipBuilder inner = new TooltipBuilder();

        inner.isArray = true;
        inner.key(key);

        logic.accept(inner);

        outer.isArray = true;
        outer.add(inner);
        return outer;
    }

    @NotNull
    public static TooltipBuilder branch(Consumer<TooltipBuilder> logic) {
        TooltipBuilder builder = new TooltipBuilder();

        logic.accept(builder);
        return builder;
    }

    @NotNull
    public static TooltipBuilder value(Object... v) {
        TooltipBuilder builder = new TooltipBuilder();

        builder.values = new String[v.length];

        for (int i = 0; i < v.length; i++) {
            builder.values[i] = String.valueOf(v[i]);
        }

        return builder;
    }

    @NotNull
    public static TooltipBuilder keyOnly(String key) {
        return keyOnly(new MultiKey(key, key));
    }

    @NotNull
    public static TooltipBuilder keyOnly(IMultiKey key) {
        TooltipBuilder builder = new TooltipBuilder();

        builder.key(key);
        builder.forceVisible = true;
        return builder;
    }

    @NotNull
    public static TooltipBuilder keyValue(String k, Object... v) {
        TooltipBuilder builder = new TooltipBuilder();

        builder.rawKey = k;
        builder.values = new String[v.length];

        for (int i = 0; i < v.length; i++) {
            builder.values[i] = String.valueOf(v[i]);
        }

        return builder;
    }

    @NotNull
    public static TooltipBuilder error(String msg) {
        TooltipBuilder builder = new TooltipBuilder();

        builder.isError = true;
        builder.values = new String[]{msg};
        return builder;
    }

    @NotNull
    public static TooltipBuilder number(NumberExpr expr) {
        return number(expr, false, null);
    }

    @NotNull
    public static TooltipBuilder number(NumberExpr expr, List<TooltipNode> conditions) {
        TooltipBuilder builder = number(expr);

        conditions.forEach(builder::add);
        return builder;
    }

    @NotNull
    public static TooltipBuilder percent(NumberExpr expr) {
        return number(expr, true, null);
    }

    @NotNull
    public static TooltipBuilder number(NumberExpr expr, boolean percent, @Nullable NumberInterval limit) {
        TooltipBuilder builder = new TooltipBuilder();

        builder.number = new TooltipNumber(expr, percent, limit);
        return builder;
    }

    @NotNull
    public static TooltipBuilder intervals(List<NumberInterval> intervals, Object... v) {
        TooltipBuilder builder = value(v);

        builder.intervals = List.copyOf(intervals);
        return builder;
    }

    @NotNull
    public static TooltipBuilder component(HolderLookup.Provider provider, Component component) {
        TooltipBuilder builder = new TooltipBuilder();

        builder.componentValue = component;
        return builder;
    }

    /**
     * Builds one element of an iterated sequence. An element that renders as more than one line but carries no header
     * of its own splices those lines straight into its parent, leaving no visible boundary between neighbouring
     * elements - those get a generic header. A sequence holding a single element needs no boundary, so it is left
     * alone, as is any element that already names itself.
     *
     * @param builder element to build
     * @param size    total number of elements in the sequence being iterated
     */
    @NotNull
    public static TooltipNode asElement(TooltipBuilder builder, int size) {
        TooltipNode node = builder.build();

        if (size > 1 && !node.hasKey() && node.lineSpan() > 1) {
            return TooltipBuilder.branch((b) -> b.add(node)).build(CoreLang.Utils.ENTRY);
        }

        return node;
    }

    private TooltipBuilder() {}

    public TooltipBuilder isAdvancedTooltip() {
        this.isAdvancedOnly = true;
        return this;
    }

    public TooltipBuilder tabulated() {
        if (number != null) {
            number = new TooltipNumber(number.expr(), number.percent(), number.limit(), true, number.rolls(), number.average());
        }

        return this;
    }

    public TooltipBuilder rolls(@Nullable NumberExpr rolls) {
        if (number != null) {
            number = new TooltipNumber(number.expr(), number.percent(), number.limit(), number.tabulated(), rolls, number.average());
        }

        return this;
    }

    public TooltipBuilder average(@Nullable NumberExpr average) {
        if (number != null) {
            number = new TooltipNumber(number.expr(), number.percent(), number.limit(), number.tabulated(), number.rolls(), average);
        }

        return this;
    }

    public TooltipBuilder mergeable() {
        this.isMergeable = true;
        return this;
    }

    public TooltipBuilder add(TooltipBuilder builder) {
        TooltipNode node = builder.build();

        if (!node.is(TooltipNode.FLAG_EMPTY)) {
            this.children.add(node);
        }

        return this;
    }

    public TooltipBuilder add(TooltipNode node) {
        if (!node.is(TooltipNode.FLAG_EMPTY)) {
            this.children.add(node);
        }

        return this;
    }

    public TooltipNode build(String k) {
        return this.key(k).build();
    }

    public TooltipNode build(IMultiKey mk) {
        return this.key(mk).build();
    }

    public TooltipBuilder key(String k) {
        this.translatableKey = new MultiKey(k, k);
        return this;
    }

    public TooltipBuilder key(IMultiKey mk) {
        this.translatableKey = mk;
        return this;
    }

    public TooltipBuilder rawKey(String k) {
        this.rawKey = k;
        return this;
    }

    public void showEmpty() {
        this.forceVisible = true;
    }

    public boolean hasKey() {
        return rawKey != null || translatableKey != null;
    }

    public TooltipNode build() {
        if (isEmptyForced) {
            return TooltipNode.empty();
        }

        if (!forceVisible && values == null && componentValue == null && number == null && intervals == null && children.isEmpty()) {
            return TooltipNode.empty();
        }

        String finalKeyStr = rawKey;
        String[] finalValues = values;
        Component finalComponent = componentValue;
        TooltipNumber finalNumber = number;
        List<NumberInterval> finalIntervals = intervals;
        short finalFlags = getFlags();
        List<TooltipNode> finalChildren = new ArrayList<>(children);

        if (translatableKey != null && rawKey == null) {
            boolean isSingleSimpleChild = !finalChildren.isEmpty() && !finalChildren.getFirst().hasChildren() && !finalChildren.getFirst().hasKey();
            boolean parentIsEligible = finalValues == null && finalComponent == null && finalNumber == null && finalIntervals == null && !isError;
            boolean potentiallyMergeable = parentIsEligible && isSingleSimpleChild;
            boolean canBeMerged = potentiallyMergeable && !isArray && finalChildren.size() == 1;
            boolean hasMultiKey = !Objects.equals(translatableKey.plural(), translatableKey.singular());

            if (canBeMerged && hasMultiKey) {
                TooltipNode child = finalChildren.getFirst();
                finalKeyStr = translatableKey.singular();
                finalValues = child.getValues();
                finalComponent = child.getComponent();
                finalNumber = child.getNumber();
                finalIntervals = child.getIntervals();

                if (finalValues != null) {
                    finalFlags |= TooltipNode.FLAG_HAS_VALUE;
                }
                if (finalComponent != null) {
                    finalFlags |= TooltipNode.FLAG_COMPONENT;
                }
                if (finalNumber != null) {
                    finalFlags |= TooltipNode.FLAG_NUMBER;
                }
                if (finalIntervals != null) {
                    finalFlags |= TooltipNode.FLAG_INTERVALS;
                }

                finalChildren.clear();
            } else {
                if (potentiallyMergeable && !isArray && !hasMultiKey) {
                    TooltipContext.getPalette().reportMergeable(translatableKey.plural(), TooltipContext.get());
                }

                if (hasMultiKey && (finalChildren.isEmpty() || values != null || number != null || intervals != null)) {
                    finalKeyStr = translatableKey.singular();
                } else {
                    finalKeyStr = translatableKey.plural();
                }
            }
        }

        return TooltipNode.getOrCreate(TooltipContext.getPalette(), finalKeyStr, finalValues, finalComponent, finalNumber, finalIntervals, finalFlags, finalChildren);
    }

    private short getFlags() {
        short flags = 0;

        if (isArray) flags |= TooltipNode.FLAG_ARRAY;
        if (isAdvancedOnly) flags |= TooltipNode.FLAG_ADVANCED;
        if (isError) flags |= TooltipNode.FLAG_ERROR;
        if (rawKey != null) flags |= TooltipNode.FLAG_RAW_KEY;
        if (translatableKey != null || rawKey != null) flags |= TooltipNode.FLAG_HAS_KEY;
        if (values != null && values.length > 0) flags |= TooltipNode.FLAG_HAS_VALUE;
        if (componentValue != null) flags |= TooltipNode.FLAG_COMPONENT;
        if (number != null) flags |= TooltipNode.FLAG_NUMBER;
        if (intervals != null) flags |= TooltipNode.FLAG_INTERVALS;
        if (isMergeable) flags |= TooltipNode.FLAG_MERGEABLE;

        return flags;
    }

    public record MultiKey(String singular, String plural) implements IMultiKey {}
}