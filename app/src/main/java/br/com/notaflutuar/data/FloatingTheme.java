package br.com.notaflutuar.data;

import android.content.Context;
import android.graphics.Color;

import br.com.notaflutuar.R;

/**
 * Paletas suaves e minimalistas para a nota flutuante (com nomes traduzidos).
 */
public final class FloatingTheme {

    public static final int[] OPACITY_LEVELS = {100, 75, 50, 25};

    public final int id;
    public final int nameRes;
    public final int bgColor;
    public final int fgColor;
    public final int borderColor;
    public final boolean isLight;

    private FloatingTheme(int id, int nameRes, int bgColor, int fgColor, int borderColor, boolean isLight) {
        this.id = id;
        this.nameRes = nameRes;
        this.bgColor = bgColor;
        this.fgColor = fgColor;
        this.borderColor = borderColor;
        this.isLight = isLight;
    }

    public String getName(Context context) {
        return context.getString(nameRes);
    }

    public static final FloatingTheme[] ALL = {
            new FloatingTheme(0, R.string.theme_pure_black,  0xFF000000, 0xFFFFFFFF, 0xFF3E3E3E, false),
            new FloatingTheme(1, R.string.theme_graphite,    0xFF161618, 0xFFEBEBEF, 0xFF36363D, false),
            new FloatingTheme(2, R.string.theme_soft_gray,   0xFF26262B, 0xFFE8E8ED, 0xFF45454E, false),
            new FloatingTheme(3, R.string.theme_mist_blue,   0xFF181F26, 0xFFDDE4EC, 0xFF32404E, false),
            new FloatingTheme(4, R.string.theme_soft_yellow, 0xFFECE28A, 0xFF1E1D16, 0xFFC8BE6A, true),
            new FloatingTheme(5, R.string.theme_sand,        0xFFF1EDE4, 0xFF26231D, 0xFFCCC4B5, true),
            new FloatingTheme(6, R.string.theme_soft_white,  0xFFF4F4F6, 0xFF1C1C20, 0xFFCBCBD4, true),
    };

    public static FloatingTheme byId(int id) {
        if (id >= 0 && id < ALL.length) {
            return ALL[id];
        }
        return ALL[0];
    }

    public static int withAlpha(int rgb, int alpha255) {
        int a = Math.max(0, Math.min(255, alpha255));
        return Color.argb(a, Color.red(rgb), Color.green(rgb), Color.blue(rgb));
    }

    public static int normalizeOpacity(int percent) {
        int best = OPACITY_LEVELS[0];
        int minDiff = Math.abs(percent - best);
        for (int level : OPACITY_LEVELS) {
            int diff = Math.abs(percent - level);
            if (diff < minDiff) {
                minDiff = diff;
                best = level;
            }
        }
        return best;
    }
}
