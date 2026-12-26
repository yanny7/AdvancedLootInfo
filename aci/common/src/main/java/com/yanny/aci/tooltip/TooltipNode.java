package com.yanny.aci.tooltip;

import com.yanny.aci.CommonLogUtils;
import com.yanny.aci.Utils;
import com.yanny.aci.api.ICoreClientUtils;
import com.yanny.aci.api.ICoreServerUtils;
import com.yanny.aci.api.NumberInterval;
import com.yanny.aci.language.CoreLang;
import net.minecraft.network.RegistryFriendlyByteBuf;
import com.yanny.aci.number.NumberFormatter;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class TooltipNode {
    public static final short FLAG_ARRAY     = 1;
    public static final short FLAG_ADVANCED  = 1 << 1;
    public static final short FLAG_ERROR     = 1 << 2;
    public static final short FLAG_EMPTY     = 1 << 3;
    public static final short FLAG_RAW_KEY   = 1 << 4;
    public static final short FLAG_HAS_KEY   = 1 << 5;
    public static final short FLAG_HAS_VALUE = 1 << 6;
    public static final short FLAG_COMPONENT = 1 << 7;
    public static final short FLAG_INDEX_KEY = 1 << 8;
    public static final short FLAG_NUMBER    = 1 << 9;
    public static final short FLAG_INTERVALS = 1 << 10;
    public static final short FLAG_MERGEABLE = 1 << 11;

    private @Nullable final String key;
    private final String @Nullable[] values;
    private @Nullable final Component component;
    private @Nullable final TooltipNumber number;
    private @Nullable final List<NumberInterval> intervals;
    private final NumberView @Nullable[] numberViews;
    private final short flags;
    private final List<TooltipNode> children;

    TooltipNode(CacheKey cacheKey) {
        this.key = cacheKey.key();
        this.values = cacheKey.values() != null ? cacheKey.values().toArray(new String[0]) : null;
        this.component = cacheKey.componentValue();
        this.number = cacheKey.number();
        this.intervals = cacheKey.intervals();
        this.numberViews = number != null ? new NumberView[4] : null;
        this.flags = cacheKey.flags();
        this.children = cacheKey.children();
    }

    @Nullable
    public String[] getValues() {
        return values;
    }

    @Nullable
    public Component getComponent() {
        return component;
    }

    @Nullable
    public TooltipNumber getNumber() {
        return number;
    }

    @Nullable
    public List<NumberInterval> getIntervals() {
        return intervals;
    }

    public boolean hasChildren() {
        return !children.isEmpty();
    }

    public boolean hasKey() {
        return (flags & FLAG_HAS_KEY) != 0;
    }

    /**
     * Number of lines this node contributes to its parent's indent level. Nodes without a key/value/component are
     * transparent when rendered - they emit no line of their own and splice their children into the parent instead
     * (see {@link #getLines}), so a single node can span multiple lines.
     */
    public int lineSpan() {
        if (is(FLAG_EMPTY)) {
            return 0;
        }

        if (hasOwnLine()) {
            return 1;
        }

        int span = 0;

        for (TooltipNode child : children) {
            span += child.lineSpan();
        }

        return span;
    }

    public boolean isEmpty(boolean isAdvanced) {
        if (is(FLAG_EMPTY)) {
            return true;
        }

        return is(FLAG_ADVANCED) && !isAdvanced;
    }

    /**
     * Whether this node renders no line at all at the given advanced-tooltip level, its whole subtree included. A node
     * that only carries a key (a header) is blank once every child below it got filtered out.
     */
    public boolean isBlank(boolean isAdvanced) {
        if (isEmpty(isAdvanced)) {
            return true;
        }

        for (TooltipNode child : children) {
            if (!child.isBlank(isAdvanced)) {
                return false;
            }
        }

        if (hasOwnValue()) {
            return false;
        }

        return !is(FLAG_HAS_KEY) || !children.isEmpty();
    }

    public List<TooltipLine> getLines(int indentLevel, boolean isAdvanced, TooltipStyle style, NumberOptions options) {
        if (isBlank(isAdvanced)) {
            return List.of();
        }

        List<TooltipLine> lines = new ArrayList<>();
        MutableComponent currentLine = indent(indentLevel);
        boolean isBranching = is(FLAG_ARRAY) || !children.isEmpty() || (hasOwnLine() && indentLevel > 0);
        NumberView view = numberView(options);
        Component numberValue = view != null ? view.value(style, options.locale(), options.showMostLikely()) : intervalsValue(style, options.locale());

        if (indentLevel > 0 && isBranching) {
            currentLine.append(Component.literal("-> ").withStyle(style.branch()));
        }

        Component mergedChild = mergedChild(isAdvanced, style, options);
        MutableComponent keyLine = mergedChild != null ? Component.empty() : currentLine;

        if (is(FLAG_HAS_KEY)) {
            assert key != null;

            if (is(FLAG_RAW_KEY)) {
                appendRawKey(keyLine, style);
                appendValuesAndComponentWithColon(keyLine, style, numberValue);
            } else {
                appendTranslatableKeyWithValuesAndComponent(keyLine, style, numberValue);
            }
        } else {
            appendValuesAncComponentDirectly(keyLine, style, numberValue);
        }

        if (mergedChild != null) {
            currentLine.append(Component.translatable(CoreLang.Utils.MERGED.singular(), keyLine, mergedChild).withStyle(style.text()));
        }

        String rawText = currentLine.getString().replace("->", "").trim();

        if (!rawText.isEmpty() || is(FLAG_ERROR)) {
            lines.add(TooltipLine.text(currentLine));
        }

        int childIndent = hasOwnLine() ? indentLevel + 1 : indentLevel;

        if (view != null) {
            lines.addAll(numberLines(view, indentLevel, isAdvanced, style, options));
        }

        if (mergedChild == null) {
            for (int i = 0; i < children.size(); i++) {
                if (view == null || !view.isConditionChild(i)) {
                    lines.addAll(children.get(i).getLines(childIndent, isAdvanced, style, options));
                }
            }
        }

        return lines;
    }

    @Nullable
    private Component mergedChild(boolean isAdvanced, TooltipStyle style, NumberOptions options) {
        if (!is(FLAG_MERGEABLE) || !is(FLAG_HAS_KEY) || hasOwnValue()) {
            return null;
        }

        TooltipNode single = null;

        for (TooltipNode child : children) {
            if (!child.isBlank(isAdvanced)) {
                if (single != null) {
                    return null;
                }

                single = child;
            }
        }

        if (single == null) {
            return null;
        }

        List<TooltipLine> lines = single.getLines(0, isAdvanced, style, options);

        if (lines.size() == 1 && lines.get(0) instanceof TooltipLine.Text text) {
            return text.component();
        }

        return null;
    }

    private boolean hasOwnValue() {
        return is(FLAG_HAS_VALUE) || is(FLAG_COMPONENT) || is(FLAG_NUMBER) || is(FLAG_INTERVALS) || is(FLAG_ERROR);
    }

    private boolean hasOwnLine() {
        return hasKey() || is(FLAG_HAS_VALUE) || is(FLAG_COMPONENT) || is(FLAG_NUMBER) || is(FLAG_INTERVALS);
    }

    @Nullable
    private NumberView numberView(NumberOptions options) {
        if (number == null || numberViews == null) {
            return null;
        }

        int slot = (options.showFormulas() ? 1 : 0) | (options.showCharts() ? 2 : 0);

        if (numberViews[slot] == null) {
            numberViews[slot] = NumberView.compute(number, options.showFormulas(), options.showCharts());
        }

        return numberViews[slot];
    }

    @Nullable
    private Component intervalsValue(TooltipStyle style, Locale locale) {
        if (intervals == null) {
            return null;
        }

        MutableComponent value = Component.empty().withStyle(style.value());

        for (int i = 0; i < intervals.size(); i++) {
            if (i > 0) {
                value.append(", ");
            }

            value.append(NumberFormatter.interval(intervals.get(i), false).toComponent(locale));
        }

        return value;
    }

    @NotNull
    private List<TooltipLine> numberLines(NumberView view, int indentLevel, boolean isAdvanced, TooltipStyle style, NumberOptions options) {
        try {
            return view.lines(indentLevel, style, options.locale(), options.showMostLikely(), (index, indent) -> {
                if (index < 0 || index >= children.size()) {
                    return List.of();
                }

                return children.get(index).getLines(indent, isAdvanced, style, options);
            });
        } catch (Throwable e) {
            CommonLogUtils.getLogger(Utils.MOD_ID).warn("Failed to render number {}: {}", number, e.getMessage(), e);
            return List.of();
        }
    }

    boolean is(short flag) {
        return (flags & flag) != 0;
    }

    private void appendRawKey(MutableComponent line, TooltipStyle style) {
        assert key != null;

        if (!key.isEmpty() && key.charAt(0) == TooltipBuilder.TRANSLATE_MARKER) {
            line.append(Component.translatable(key.substring(1)).withStyle(style.text()));
        } else {
            line.append(Component.literal(key).withStyle(style.text()));

            if ((!children.isEmpty() && !is(FLAG_HAS_VALUE)) || is(FLAG_ARRAY)) {
                line.append(Component.literal(":").withStyle(style.text()));
            }
        }
    }

    private void appendTranslatableKeyWithValuesAndComponent(MutableComponent line, TooltipStyle style, @Nullable Component numberValue) {
        assert key != null;

        if (is(FLAG_HAS_VALUE)) {
            assert values != null;
            int offset = numberValue != null ? 1 : 0;
            Object[] valArgs = new Object[values.length + offset];

            if (numberValue != null) {
                valArgs[0] = numberValue;
            }

            for (int i = 0; i < values.length; i++) {
                valArgs[i + offset] = formatValue(values[i], style);
            }

            line.append(Component.translatable(key, valArgs).withStyle(style.text()));
        } else if (is(FLAG_COMPONENT)) {
            assert component != null;
            line.append(Component.translatable(key, component.copy().withStyle(style.value())).withStyle(style.text()));
        } else if (numberValue != null && numberValue.getString().isEmpty()) {
            line.append(Component.literal(Language.getInstance().getOrDefault(key).replace("%s", "").stripTrailing()).withStyle(style.text()));
        } else if (numberValue != null) {
            line.append(Component.translatable(key, numberValue).withStyle(style.text()));
        } else {
            line.append(Component.translatable(key).withStyle(style.text()));
        }
    }

    private void appendValuesAndComponentWithColon(MutableComponent line, TooltipStyle style, @Nullable Component numberValue) {
        if (is(FLAG_COMPONENT)) {
            assert component != null;
            line.append(Component.literal(": ").withStyle(style.text()));
            line.append(component.copy().withStyle(style.value()));
        }

        if (numberValue != null || is(FLAG_HAS_VALUE)) {
            line.append(Component.literal(": ").withStyle(style.text()));
            appendNumberAndValues(line, style, numberValue);
        }
    }

    private void appendValuesAncComponentDirectly(MutableComponent line, TooltipStyle style, @Nullable Component numberValue) {
        if (is(FLAG_COMPONENT) && !is(FLAG_HAS_VALUE)) {
            assert component != null;
            line.append(component.copy().withStyle(style.value()));
        } else {
            appendNumberAndValues(line, style, numberValue);
        }
    }

    private void appendNumberAndValues(MutableComponent line, TooltipStyle style, @Nullable Component numberValue) {
        boolean first = true;

        if (numberValue != null) {
            line.append(numberValue);
            first = false;
        }

        if (is(FLAG_HAS_VALUE)) {
            assert values != null;

            for (String value : values) {
                if (!first) {
                    line.append(Component.literal(" "));
                }

                line.append(formatValue(value, style));
                first = false;
            }
        }
    }

    @NotNull
    private MutableComponent indent(int level) {
        return Component.literal("  ".repeat(level));
    }

    @NotNull
    private MutableComponent formatValue(String value, TooltipStyle style) {
        MutableComponent comp;

        if (!value.isEmpty() && value.charAt(0) == TooltipBuilder.TRANSLATE_MARKER) {
            comp = Component.translatable(value.substring(1));
        } else if (!value.isEmpty() && value.charAt(0) == TooltipBuilder.REGISTRY_MARKER) {
            comp = RegistryNames.resolve(value);
        } else if (!value.isEmpty() && value.charAt(0) == TooltipBuilder.TAG_MARKER) {
            comp = RegistryNames.resolveTag(value);
        } else {
            comp = Component.literal(value);
        }

        return is(FLAG_ERROR) ? comp.withStyle(style.error()) : comp.withStyle(style.value());
    }

    public void encode(ICoreServerUtils<?> utils, RegistryFriendlyByteBuf buf) {
        int keyIndex = -1;
        short flags = this.flags;

        if (key != null) {
            keyIndex = utils.getTranslationKeyIndex(key);

            if (keyIndex != -1) {
                flags |= FLAG_INDEX_KEY;
            }
        }

        buf.writeShort(flags);

        if (is(FLAG_EMPTY)) {
            return;
        }

        if (is(FLAG_HAS_KEY)) {
            if (keyIndex >= 0) {
                buf.writeVarInt(keyIndex);
            } else {
                assert key != null;
                buf.writeUtf(key);
            }
        }

        if (is(FLAG_COMPONENT)) {
            assert component != null;
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buf, component);
        }

        if (is(FLAG_NUMBER)) {
            assert number != null;
            number.encode(buf);
        }

        if (is(FLAG_INTERVALS)) {
            assert intervals != null;
            buf.writeVarInt(intervals.size());

            for (NumberInterval interval : intervals) {
                TooltipNumber.writeInterval(buf, interval);
            }
        }

        if (is(FLAG_HAS_VALUE)) {
            assert values != null;
            buf.writeVarInt(values.length);

            for (String value : values) {
                buf.writeUtf(value);
            }
        }

        buf.writeVarInt(children.size());

        for (TooltipNode child : children) {
            buf.writeVarInt(utils.getTooltipCache().getNodeId(child));
        }
    }

    @NotNull
    public static RawTooltipNode decodeRaw(ICoreClientUtils<?, ?, ?> utils, RegistryFriendlyByteBuf buf) {
        short flags = buf.readShort();
        String key = null;
        String[] values = null;
        Component component = null;
        TooltipNumber number = null;
        List<NumberInterval> intervals = null;

        if ((flags & FLAG_EMPTY) != 0) {
            return new RawTooltipNode(null, null, null, null, null, flags, List.of());
        }

        if ((flags & FLAG_HAS_KEY) != 0) {
            if ((flags & FLAG_INDEX_KEY) != 0) {
                key = utils.getTranslationKey(buf.readVarInt());

                if (key == null) {
                    CommonLogUtils.getLogger(utils.getModId()).warn("Unable to decode indexed key! Version mismatch!");
                    key = CoreLang.Utils.NOT_IMPLEMENTED.singular();
                }
            } else {
                key = buf.readUtf();
            }
        }

        if ((flags & FLAG_COMPONENT) != 0) {
            component = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buf);
        }

        if ((flags & FLAG_NUMBER) != 0) {
            number = TooltipNumber.decode(buf);
        }

        if ((flags & FLAG_INTERVALS) != 0) {
            int intervalCount = buf.readVarInt();

            intervals = new ArrayList<>(intervalCount);

            for (int i = 0; i < intervalCount; i++) {
                intervals.add(TooltipNumber.readInterval(buf));
            }
        }

        if ((flags & FLAG_HAS_VALUE) != 0) {
            int valCount = buf.readVarInt();

            values = new String[valCount];

            for (int i = 0; i < valCount; i++) {
                values[i] = buf.readUtf();
            }
        }

        int childCount = buf.readVarInt();
        List<Integer> children = new ArrayList<>(childCount);

        for (int i = 0; i < childCount; i++) {
            children.add(buf.readVarInt());
        }

        return new RawTooltipNode(key, values, component, number, intervals, flags, children);
    }

    @NotNull
    public static TooltipNode empty() {
        return getOrCreate(TooltipContext.getPalette(), null, null, null, null, null, FLAG_EMPTY, Collections.emptyList());
    }

    @NotNull
    public static TooltipNode getOrCreate(TooltipNodePalette cache, @Nullable String key, String @Nullable[] values, @Nullable Component component, @Nullable TooltipNumber number, @Nullable List<NumberInterval> intervals, short flags, List<TooltipNode> children) {
        if ((flags & FLAG_EMPTY) != 0) {
            return cache.getOrCreate(new CacheKey(null, null, null, null, null, FLAG_EMPTY, Collections.emptyList()));
        }

        List<String> valList = null;

        if ((flags & FLAG_HAS_VALUE) != 0) {
            assert values != null;
            valList = Arrays.asList(values);
        }

        return cache.getOrCreate(new CacheKey(key, valList, component, number, intervals, flags, children));
    }
}