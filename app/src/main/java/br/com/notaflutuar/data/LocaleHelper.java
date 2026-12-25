package br.com.notaflutuar.data;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;

import java.util.Locale;

/**
 * Helper offline para alternar idioma do app entre Português, English e Español.
 */
public final class LocaleHelper {

    public static final String LANG_SYSTEM = "system";
    public static final String LANG_PT = "pt";
    public static final String LANG_EN = "en";
    public static final String LANG_ES = "es";

    private LocaleHelper() {}

    public static Locale resolveLocale(Context context) {
        String code = new PrefsManager(context).getLanguageCode();
        if (LANG_PT.equals(code)) {
            return new Locale("pt", "BR");
        } else if (LANG_EN.equals(code)) {
            return Locale.ENGLISH;
        } else if (LANG_ES.equals(code)) {
            return new Locale("es");
        }
        Locale sys = context.getResources().getConfiguration().getLocales().get(0);
        String sysLang = sys != null ? sys.getLanguage() : "pt";
        if ("en".equals(sysLang)) {
            return Locale.ENGLISH;
        } else if ("es".equals(sysLang)) {
            return new Locale("es");
        }
        return new Locale("pt", "BR");
    }

    public static Context wrapContext(Context base) {
        Locale locale = resolveLocale(base);
        Locale.setDefault(locale);
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.setLocale(locale);
        return base.createConfigurationContext(config);
    }

    public static String getCurrentLanguageCode(Context context) {
        return new PrefsManager(context).getLanguageCode();
    }
}
