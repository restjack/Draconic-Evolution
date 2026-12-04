package com.brandon3055.draconicevolution.utils;

import com.brandon3055.brandonscore.utils.Utils;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Number and time text shared by screens and integrations (Jade). Common code: no client classes, so a dedicated
 * server or a server-side plugin can use it.
 */
public final class NumberFormat {
    private NumberFormat() {}

    /** 271781000 -> "271.781M", 273000000 -> "273M", 999999 -> "999,999". Up to three decimals, trailing zeros dropped. */
    public static String shortNumber(long v) {
        if (Math.abs(v) < 1_000_000L) return Utils.addCommas(v);
        String[] units = {"k", "M", "G", "T", "P", "E"};
        BigDecimal d = BigDecimal.valueOf(v); // exact: 1640000000 must read 1.64G, not 1.639G
        int u = -1;
        while (d.abs().compareTo(BigDecimal.valueOf(1000)) >= 0 && u < units.length - 1) { d = d.movePointLeft(3); u++; }
        return d.setScale(3, RoundingMode.DOWN).stripTrailingZeros().toPlainString() + units[u];
    }

    /** Two largest units: "2y 41d", "3d 4h", "3h 12m", "12m 5s", "45s". */
    public static String formatDuration(double seconds) {
        if (seconds < 1) return "<1s";
        if (seconds > 999L * 365 * 86400) return "999y+";
        long s = (long) Math.ceil(seconds);
        long y = s / (365L * 86400), d = s / 86400 % 365, h = s / 3600 % 24, m = s / 60 % 60, sec = s % 60;
        if (y > 0) return y + "y " + d + "d";
        if (d > 0) return d + "d " + h + "h";
        if (h > 0) return h + "h " + m + "m";
        if (m > 0) return m + "m " + sec + "s";
        return sec + "s";
    }
}
