package br.com.notaflutuar.ui;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import br.com.notaflutuar.R;
import br.com.notaflutuar.data.LocaleHelper;

/**
 * Helpers localizados (PT / EN / ES) de data e contagem de texto.
 */
public final class FormatUtil {

    private FormatUtil() {}

    public static String relativeTime(Context context, long timestampMs) {
        long diff = System.currentTimeMillis() - timestampMs;
        if (diff < 60_000L) {
            return context.getString(R.string.time_now);
        }
        long minutes = diff / 60_000L;
        if (minutes < 60) {
            return context.getString(R.string.time_minutes, (int) minutes);
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return context.getString(R.string.time_hours, (int) hours);
        }
        long days = hours / 24;
        if (days == 1) {
            return context.getString(R.string.time_yesterday);
        }
        if (days < 7) {
            return context.getString(R.string.time_days, (int) days);
        }
        Locale locale = LocaleHelper.resolveLocale(context);
        return new SimpleDateFormat("dd/MM HH:mm", locale).format(new Date(timestampMs));
    }

    public static String shortDateTime(Context context, long timestampMs) {
        Locale locale = LocaleHelper.resolveLocale(context);
        String pattern = "en".equals(locale.getLanguage()) ? "yyyy-MM-dd HH:mm" : "dd/MM/yyyy HH:mm";
        return new SimpleDateFormat(pattern, locale).format(new Date(timestampMs));
    }

    public static String countSummary(Context context, String text) {
        if (text == null || text.isEmpty()) {
            return context.getString(R.string.word_count_many, 0, 0);
        }
        String trimmed = text.trim();
        int words = trimmed.isEmpty() ? 0 : trimmed.split("\\s+").length;
        return context.getString(
                words == 1 ? R.string.word_count_one : R.string.word_count_many,
                words, text.length());
    }
}
