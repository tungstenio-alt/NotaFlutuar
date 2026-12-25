package br.com.notaflutuar.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Banco de dados SQLite 100% local com criptografia AES-256-GCM em repouso.
 */
public class NoteDatabase extends SQLiteOpenHelper {

    private static final String DB_NAME = "nota_flutuar.db";
    private static final int DB_VERSION = 1;

    private static final String TABLE_NOTES = "notes";
    private static final String COL_ID = "id";
    private static final String COL_TITLE = "title";
    private static final String COL_CONTENT = "content";
    private static final String COL_PINNED = "pinned";
    private static final String COL_CREATED_AT = "created_at";
    private static final String COL_UPDATED_AT = "updated_at";

    private static NoteDatabase instance;

    public static synchronized NoteDatabase getInstance(Context context) {
        if (instance == null) {
            instance = new NoteDatabase(context.getApplicationContext());
        }
        return instance;
    }

    private NoteDatabase(Context context) {
        super(context, DB_NAME, null, DB_VERSION);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + TABLE_NOTES + " ("
                + COL_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + COL_TITLE + " TEXT NOT NULL DEFAULT '', "
                + COL_CONTENT + " TEXT NOT NULL DEFAULT '', "
                + COL_PINNED + " INTEGER NOT NULL DEFAULT 0, "
                + COL_CREATED_AT + " INTEGER NOT NULL, "
                + COL_UPDATED_AT + " INTEGER NOT NULL"
                + ");");
        db.execSQL("CREATE INDEX idx_notes_pin_upd ON " + TABLE_NOTES
                + " (" + COL_PINNED + " DESC, " + COL_UPDATED_AT + " DESC);");

        long now = System.currentTimeMillis();
        ContentValues welcome = new ContentValues();
        welcome.put(COL_TITLE, CryptoHelper.encrypt("Bem-vindo ao Nota Flutuar"));
        welcome.put(COL_CONTENT, CryptoHelper.encrypt(
                "Suas notas flutuam sobre qualquer aplicativo.\n\n"
                        + "• Toque em ATIVAR NOTA FLUTUANTE para começar.\n"
                        + "• Puxe da lateral ou use a bolha flutuante.\n"
                        + "• Redimensione livremente pelas bordas ou pelo canto.\n"
                        + "• Toque nos 3 pontos (⋮) para cor, opacidade, fonte e idioma.\n\n"
                        + "100% offline • Criptografia AES-256-GCM • Open source (MIT)"));
        welcome.put(COL_PINNED, 1);
        welcome.put(COL_CREATED_AT, now);
        welcome.put(COL_UPDATED_AT, now);
        db.insert(TABLE_NOTES, null, welcome);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Futuras migrações de esquema preservarão os dados locais.
    }

    public synchronized List<Note> getAllNotes(String searchQuery, boolean onlyPinned) {
        List<Note> result = new ArrayList<>();
        SQLiteDatabase db = getReadableDatabase();

        String where = onlyPinned ? (COL_PINNED + " = 1") : null;
        String queryLower = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);

        try (Cursor c = db.query(
                TABLE_NOTES,
                null,
                where,
                null,
                null,
                null,
                COL_PINNED + " DESC, " + COL_UPDATED_AT + " DESC"
        )) {
            while (c.moveToNext()) {
                Note n = readNote(c);
                if (queryLower.isEmpty()
                        || n.title.toLowerCase(Locale.ROOT).contains(queryLower)
                        || n.content.toLowerCase(Locale.ROOT).contains(queryLower)) {
                    result.add(n);
                }
            }
        }
        return result;
    }

    public synchronized Note getNoteById(long id) {
        if (id <= 0) {
            return null;
        }
        SQLiteDatabase db = getReadableDatabase();
        try (Cursor c = db.query(
                TABLE_NOTES,
                null,
                COL_ID + " = ?",
                new String[]{String.valueOf(id)},
                null,
                null,
                null,
                "1"
        )) {
            if (c.moveToFirst()) {
                return readNote(c);
            }
        }
        return null;
    }

    public synchronized long insertNote(String title, String content, boolean pinned) {
        long now = System.currentTimeMillis();
        ContentValues cv = new ContentValues();
        cv.put(COL_TITLE, CryptoHelper.encrypt(title == null ? "" : title));
        cv.put(COL_CONTENT, CryptoHelper.encrypt(content == null ? "" : content));
        cv.put(COL_PINNED, pinned ? 1 : 0);
        cv.put(COL_CREATED_AT, now);
        cv.put(COL_UPDATED_AT, now);
        return getWritableDatabase().insert(TABLE_NOTES, null, cv);
    }

    public synchronized boolean updateNote(long id, String title, String content) {
        ContentValues cv = new ContentValues();
        cv.put(COL_TITLE, CryptoHelper.encrypt(title == null ? "" : title));
        cv.put(COL_CONTENT, CryptoHelper.encrypt(content == null ? "" : content));
        cv.put(COL_UPDATED_AT, System.currentTimeMillis());
        int rows = getWritableDatabase().update(
                TABLE_NOTES, cv, COL_ID + " = ?", new String[]{String.valueOf(id)});
        return rows > 0;
    }

    public synchronized boolean setPinned(long id, boolean pinned) {
        ContentValues cv = new ContentValues();
        cv.put(COL_PINNED, pinned ? 1 : 0);
        int rows = getWritableDatabase().update(
                TABLE_NOTES, cv, COL_ID + " = ?", new String[]{String.valueOf(id)});
        return rows > 0;
    }

    public synchronized boolean deleteNote(long id) {
        int rows = getWritableDatabase().delete(
                TABLE_NOTES, COL_ID + " = ?", new String[]{String.valueOf(id)});
        return rows > 0;
    }

    public synchronized String exportAllAsJson() throws JSONException {
        List<Note> notes = getAllNotes(null, false);
        JSONObject root = new JSONObject();
        root.put("app", "Nota Flutuar");
        root.put("version", 1);
        root.put("exportedAt", System.currentTimeMillis());
        JSONArray arr = new JSONArray();
        for (Note n : notes) {
            JSONObject obj = new JSONObject();
            obj.put("title", n.title);
            obj.put("content", n.content);
            obj.put("pinned", n.pinned);
            obj.put("createdAt", n.createdAt);
            obj.put("updatedAt", n.updatedAt);
            arr.put(obj);
        }
        root.put("notes", arr);
        return root.toString(2);
    }

    public synchronized int importFromJson(String json) throws JSONException {
        JSONObject root = new JSONObject(json);
        JSONArray arr = root.getJSONArray("notes");
        int imported = 0;
        SQLiteDatabase db = getWritableDatabase();
        db.beginTransaction();
        try {
            long now = System.currentTimeMillis();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                ContentValues cv = new ContentValues();
                cv.put(COL_TITLE, CryptoHelper.encrypt(obj.optString("title", "")));
                cv.put(COL_CONTENT, CryptoHelper.encrypt(obj.optString("content", "")));
                cv.put(COL_PINNED, obj.optBoolean("pinned", false) ? 1 : 0);
                cv.put(COL_CREATED_AT, obj.optLong("createdAt", now));
                cv.put(COL_UPDATED_AT, obj.optLong("updatedAt", now));
                if (db.insert(TABLE_NOTES, null, cv) != -1) {
                    imported++;
                }
            }
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return imported;
    }

    private Note readNote(Cursor c) {
        return new Note(
                c.getLong(c.getColumnIndexOrThrow(COL_ID)),
                CryptoHelper.decrypt(c.getString(c.getColumnIndexOrThrow(COL_TITLE))),
                CryptoHelper.decrypt(c.getString(c.getColumnIndexOrThrow(COL_CONTENT))),
                c.getInt(c.getColumnIndexOrThrow(COL_PINNED)) == 1,
                c.getLong(c.getColumnIndexOrThrow(COL_CREATED_AT)),
                c.getLong(c.getColumnIndexOrThrow(COL_UPDATED_AT))
        );
    }
}
