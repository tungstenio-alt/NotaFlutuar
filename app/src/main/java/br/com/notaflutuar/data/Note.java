package br.com.notaflutuar.data;

import android.content.Context;

import br.com.notaflutuar.R;

/**
 * Modelo simples de nota armazenada localmente em SQLite.
 */
public class Note {
    public long id;
    public String title;
    public String content;
    public boolean pinned;
    public long createdAt;
    public long updatedAt;

    public Note() {
        this.title = "";
        this.content = "";
    }

    public Note(long id, String title, String content, boolean pinned, long createdAt, long updatedAt) {
        this.id = id;
        this.title = title == null ? "" : title;
        this.content = content == null ? "" : content;
        this.pinned = pinned;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
    }

    public String getDisplayTitle(Context context) {
        String fallback = context != null ? context.getString(R.string.untitled) : "Sem título";
        return getDisplayTitleWithFallback(fallback);
    }

    public String getDisplayTitle() {
        return getDisplayTitleWithFallback("Sem título");
    }

    private String getDisplayTitleWithFallback(String fallback) {
        String t = title == null ? "" : title.trim();
        if (!t.isEmpty()) {
            return t;
        }
        String c = content == null ? "" : content.trim();
        if (!c.isEmpty()) {
            int nl = c.indexOf('\n');
            String first = nl >= 0 ? c.substring(0, nl).trim() : c;
            if (!first.isEmpty()) {
                return first.length() > 48 ? first.substring(0, 48) + "…" : first;
            }
        }
        return fallback;
    }

    public String getFullText() {
        String t = title == null ? "" : title.trim();
        String c = content == null ? "" : content.trim();
        if (!t.isEmpty() && !c.isEmpty()) {
            return t + "\n\n" + c;
        }
        return !t.isEmpty() ? t : c;
    }
}
