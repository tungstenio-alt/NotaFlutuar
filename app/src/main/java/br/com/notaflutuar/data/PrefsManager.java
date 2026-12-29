package br.com.notaflutuar.data;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Preferências locais do usuário (posição/tamanho, opacidade, cor, modo recolhido e idioma).
 */
public class PrefsManager {
    private static final String PREFS_NAME = "nota_flutuar_prefs";

    public static final String COLLAPSE_BUBBLE = "bubble";
    public static final String COLLAPSE_EDGE = "edge";

    public static final String EDGE_LEFT = "left";
    public static final String EDGE_RIGHT = "right";

    public static final String APP_THEME_DARK = "dark";
    public static final String APP_THEME_LIGHT = "light";
    public static final String APP_THEME_YELLOW = "yellow";

    private static final String KEY_ACTIVE_NOTE_ID = "active_note_id";
    private static final String KEY_PINNED_NOTIF_NOTE_ID = "pinned_notif_note_id";
    private static final String KEY_BUBBLE_X = "bubble_x";
    private static final String KEY_BUBBLE_Y = "bubble_y";
    private static final String KEY_EDGE_SIDE = "edge_side";
    private static final String KEY_EDGE_Y = "edge_y";
    private static final String KEY_COLLAPSE_MODE = "collapse_mode";
    private static final String KEY_WINDOW_X = "window_x";
    private static final String KEY_WINDOW_Y = "window_y";
    private static final String KEY_WINDOW_W_DP = "window_w_dp";
    private static final String KEY_WINDOW_H_DP = "window_h_dp";
    private static final String KEY_OPACITY_PERCENT = "opacity_percent";
    private static final String KEY_INVERT_THEME = "invert_theme";
    private static final String KEY_THEME_ID = "floating_theme_id";
    private static final String KEY_APP_THEME = "app_theme_mode";
    private static final String KEY_LANGUAGE_CODE = "language_code";
    private static final String KEY_FONT_SIZE_SP = "font_size_sp";
    private static final String KEY_SHOW_PREVIEW_NOTIF = "show_preview_notif";
    private static final String KEY_SERVICE_RUNNING = "service_running";

    private final SharedPreferences prefs;

    public PrefsManager(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public long getActiveNoteId() {
        return prefs.getLong(KEY_ACTIVE_NOTE_ID, -1L);
    }

    public void setActiveNoteId(long id) {
        prefs.edit().putLong(KEY_ACTIVE_NOTE_ID, id).apply();
    }

    public long getPinnedNotifNoteId() {
        return prefs.getLong(KEY_PINNED_NOTIF_NOTE_ID, -1L);
    }

    public void setPinnedNotifNoteId(long id) {
        prefs.edit().putLong(KEY_PINNED_NOTIF_NOTE_ID, id).apply();
    }

    public int getBubbleX(int defaultVal) {
        return prefs.getInt(KEY_BUBBLE_X, defaultVal);
    }

    public int getBubbleY(int defaultVal) {
        return prefs.getInt(KEY_BUBBLE_Y, defaultVal);
    }

    public void setBubblePosition(int x, int y) {
        prefs.edit().putInt(KEY_BUBBLE_X, x).putInt(KEY_BUBBLE_Y, y).apply();
    }

    public String getEdgeSide() {
        String side = prefs.getString(KEY_EDGE_SIDE, EDGE_RIGHT);
        return EDGE_LEFT.equals(side) ? EDGE_LEFT : EDGE_RIGHT;
    }

    public void setEdgeSide(String side) {
        prefs.edit().putString(KEY_EDGE_SIDE, EDGE_LEFT.equals(side) ? EDGE_LEFT : EDGE_RIGHT).apply();
    }

    public int getEdgeY(int defaultVal) {
        return prefs.getInt(KEY_EDGE_Y, defaultVal);
    }

    public void setEdgeY(int y) {
        prefs.edit().putInt(KEY_EDGE_Y, y).apply();
    }

    public String getCollapseMode() {
        String mode = prefs.getString(KEY_COLLAPSE_MODE, COLLAPSE_EDGE);
        return COLLAPSE_BUBBLE.equals(mode) ? COLLAPSE_BUBBLE : COLLAPSE_EDGE;
    }

    public void setCollapseMode(String mode) {
        prefs.edit().putString(KEY_COLLAPSE_MODE,
                COLLAPSE_BUBBLE.equals(mode) ? COLLAPSE_BUBBLE : COLLAPSE_EDGE).apply();
    }

    public int getWindowX(int defaultVal) {
        return prefs.getInt(KEY_WINDOW_X, defaultVal);
    }

    public int getWindowY(int defaultVal) {
        return prefs.getInt(KEY_WINDOW_Y, defaultVal);
    }

    public void setWindowPosition(int x, int y) {
        prefs.edit().putInt(KEY_WINDOW_X, x).putInt(KEY_WINDOW_Y, y).apply();
    }

    public int getWindowWidthDp() {
        return prefs.getInt(KEY_WINDOW_W_DP, 280);
    }

    public int getWindowHeightDp() {
        return prefs.getInt(KEY_WINDOW_H_DP, 250);
    }

    public void setWindowSizeDp(int widthDp, int heightDp) {
        prefs.edit().putInt(KEY_WINDOW_W_DP, widthDp).putInt(KEY_WINDOW_H_DP, heightDp).apply();
    }

    public int getOpacityPercent() {
        return FloatingTheme.normalizeOpacity(prefs.getInt(KEY_OPACITY_PERCENT, 100));
    }

    public void setOpacityPercent(int percent) {
        int clamped = Math.max(25, Math.min(100, percent));
        prefs.edit().putInt(KEY_OPACITY_PERCENT, FloatingTheme.normalizeOpacity(clamped)).apply();
    }

    public int getThemeId() {
        if (prefs.contains(KEY_THEME_ID)) {
            int id = prefs.getInt(KEY_THEME_ID, 0);
            return FloatingTheme.byId(id).id;
        }
        return prefs.getBoolean(KEY_INVERT_THEME, false) ? 6 : 0;
    }

    public void setThemeId(int themeId) {
        FloatingTheme theme = FloatingTheme.byId(themeId);
        prefs.edit()
                .putInt(KEY_THEME_ID, theme.id)
                .putBoolean(KEY_INVERT_THEME, theme.isLight)
                .apply();
    }

    public boolean isInvertTheme() {
        return FloatingTheme.byId(getThemeId()).isLight;
    }

    public void setInvertTheme(boolean invert) {
        setThemeId(invert ? 6 : 0);
    }

    public String getAppTheme() {
        String mode = prefs.getString(KEY_APP_THEME, APP_THEME_DARK);
        if (APP_THEME_LIGHT.equals(mode)) return APP_THEME_LIGHT;
        if (APP_THEME_YELLOW.equals(mode)) return APP_THEME_YELLOW;
        return APP_THEME_DARK;
    }

    public void setAppTheme(String mode) {
        String normalized = APP_THEME_DARK;
        if (APP_THEME_LIGHT.equals(mode)) normalized = APP_THEME_LIGHT;
        else if (APP_THEME_YELLOW.equals(mode)) normalized = APP_THEME_YELLOW;
        prefs.edit().putString(KEY_APP_THEME, normalized).apply();
    }

    public int getFontSizeSp() {
        int size = prefs.getInt(KEY_FONT_SIZE_SP, 16);
        if (size <= 13) return 13;
        if (size >= 20) return 20;
        return 16;
    }

    public void setFontSizeSp(int sp) {
        int normalized = sp <= 13 ? 13 : (sp >= 20 ? 20 : 16);
        prefs.edit().putInt(KEY_FONT_SIZE_SP, normalized).apply();
    }

    public String getLanguageCode() {
        return prefs.getString(KEY_LANGUAGE_CODE, LocaleHelper.LANG_SYSTEM);
    }

    public void setLanguageCode(String code) {
        prefs.edit().putString(KEY_LANGUAGE_CODE, code == null ? LocaleHelper.LANG_SYSTEM : code).apply();
    }

    public boolean isShowPreviewInNotif() {
        return prefs.getBoolean(KEY_SHOW_PREVIEW_NOTIF, true);
    }

    public void setShowPreviewInNotif(boolean show) {
        prefs.edit().putBoolean(KEY_SHOW_PREVIEW_NOTIF, show).apply();
    }

    public boolean isServiceRunning() {
        return prefs.getBoolean(KEY_SERVICE_RUNNING, false);
    }

    public void setServiceRunning(boolean running) {
        prefs.edit().putBoolean(KEY_SERVICE_RUNNING, running).apply();
    }
}
