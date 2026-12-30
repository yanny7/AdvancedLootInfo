package com.yanny.ali.plugin.glm;

import org.jetbrains.annotations.NotNull;

public record Verdict(Match match, boolean explained, boolean weak, boolean constant) {
    public static final Verdict NO = new Verdict(Match.NO, false);
    public static final Verdict WEAK_NO = new Verdict(Match.NO, false, true);
    public static final Verdict UNKNOWN = new Verdict(Match.UNKNOWN, false);
    public static final Verdict WEAK_YES = new Verdict(Match.YES, false, true);
    public static final Verdict ALWAYS = new Verdict(Match.YES, true, true, true);

    public Verdict(Match match, boolean explained) {
        this(match, explained, false);
    }

    public Verdict(Match match, boolean explained, boolean weak) {
        this(match, explained, weak, false);
    }

    @NotNull
    public static Verdict yes(boolean explained) {
        return new Verdict(Match.YES, explained);
    }
}
