package br.com.notaflutuar.ui;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.view.Window;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import br.com.notaflutuar.R;
import br.com.notaflutuar.data.FloatingTheme;
import br.com.notaflutuar.data.LocaleHelper;
import br.com.notaflutuar.data.Note;
import br.com.notaflutuar.data.NoteDatabase;
import br.com.notaflutuar.data.PrefsManager;
import br.com.notaflutuar.service.FloatingNoteService;
import br.com.notaflutuar.service.NotificationHelper;

/**
 * Tela principal em preto puro (AMOLED) para gerenciar notas locais e controlar o modo flutuante.
 */
public class MainActivity extends Activity {

    private static final int REQ_NOTIF_PERMISSION = 2001;
    private static final int REQ_EXPORT_JSON = 2002;
    private static final int REQ_IMPORT_JSON = 2003;
    private static final int MAX_IMPORT_BYTES = 5 * 1024 * 1024;

    private NoteDatabase db;
    private PrefsManager prefs;
    private NoteAdapter adapter;

    private View cardOverlayPerm;
    private View cardNotifPerm;
    private Button btnToggleFloat;
    private EditText etSearch;
    private ImageButton btnClearSearch;
    private TextView tabAll;
    private TextView tabPinned;
    private TextView tvCount;
    private View emptyState;
    private TextView tvEmptyText;

    private boolean filterPinned = false;
    private String searchQuery = "";
    private String activeLanguageCode;

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent != null && FloatingNoteService.BROADCAST_LANGUAGE_CHANGED.equals(intent.getAction())) {
                recreate();
                return;
            }
            refreshUi();
        }
    };

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        db = NoteDatabase.getInstance(this);
        prefs = new PrefsManager(this);
        activeLanguageCode = prefs.getLanguageCode();
        NotificationHelper.ensureChannels(this);

        View root = findViewById(R.id.rootMain);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                android.graphics.Insets sys = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars()
                                | android.view.WindowInsets.Type.ime());
                v.setPadding(sys.left, sys.top, sys.right, sys.bottom);
            } else {
                applyLegacyInsets(v, insets);
            }
            return insets;
        });

        cardOverlayPerm = findViewById(R.id.cardOverlayPermission);
        cardNotifPerm = findViewById(R.id.cardNotifPermission);
        btnToggleFloat = findViewById(R.id.btnToggleFloat);
        etSearch = findViewById(R.id.etSearch);
        btnClearSearch = findViewById(R.id.btnClearSearch);
        tabAll = findViewById(R.id.tabAll);
        tabPinned = findViewById(R.id.tabPinned);
        tvCount = findViewById(R.id.tvCount);
        emptyState = findViewById(R.id.emptyState);
        tvEmptyText = findViewById(R.id.tvEmptyText);
        ListView lvNotes = findViewById(R.id.lvNotes);

        adapter = new NoteAdapter(this, this::floatSpecificNote);
        lvNotes.setAdapter(adapter);

        lvNotes.setOnItemClickListener((parent, view, position, id) -> {
            Note note = adapter.getItem(position);
            Intent i = new Intent(this, NoteEditorActivity.class);
            i.putExtra(NoteEditorActivity.EXTRA_NOTE_ID, note.id);
            startActivity(i);
        });

        lvNotes.setOnItemLongClickListener((parent, view, position, id) -> {
            showNoteOptions(adapter.getItem(position));
            return true;
        });

        findViewById(R.id.btnGrantOverlay).setOnClickListener(v -> requestOverlayPermission());
        findViewById(R.id.btnGrantNotif).setOnClickListener(v -> requestNotifPermission());
        btnToggleFloat.setOnClickListener(v -> toggleFloatingService());
        findViewById(R.id.fabNewNote).setOnClickListener(v -> {
            Intent i = new Intent(this, NoteEditorActivity.class);
            startActivity(i);
        });
        findViewById(R.id.btnSettings).setOnClickListener(v -> showSettingsDialog());

        tabAll.setOnClickListener(v -> {
            filterPinned = false;
            updateTabs();
            loadNotes();
        });
        tabPinned.setOnClickListener(v -> {
            filterPinned = true;
            updateTabs();
            loadNotes();
        });

        btnClearSearch.setOnClickListener(v -> etSearch.setText(""));
        etSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                searchQuery = s.toString();
                btnClearSearch.setVisibility(searchQuery.isEmpty() ? View.GONE : View.VISIBLE);
                loadNotes();
            }
        });

        IntentFilter filter = new IntentFilter();
        filter.addAction(FloatingNoteService.BROADCAST_NOTES_UPDATED);
        filter.addAction(FloatingNoteService.BROADCAST_SERVICE_STATE);
        filter.addAction(FloatingNoteService.BROADCAST_LANGUAGE_CHANGED);
        registerInternalReceiver(stateReceiver, filter);

        updateTabs();
        refreshUi();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (activeLanguageCode != null && !activeLanguageCode.equals(prefs.getLanguageCode())) {
            recreate();
            return;
        }
        refreshUi();
    }

    @Override
    protected void onDestroy() {
        try {
            unregisterReceiver(stateReceiver);
        } catch (IllegalArgumentException ignored) {}
        super.onDestroy();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIF_PERMISSION) {
            updatePermissionsBanner();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT_JSON) {
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out != null) {
                    out.write(db.exportAllAsJson().getBytes(StandardCharsets.UTF_8));
                    Toast.makeText(this, R.string.toast_export_ok, Toast.LENGTH_SHORT).show();
                }
            } catch (Exception e) {
                Toast.makeText(this, getString(R.string.toast_export_err, e.getMessage()), Toast.LENGTH_LONG).show();
            }
        } else if (requestCode == REQ_IMPORT_JSON) {
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in != null) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int read;
                    int totalBytes = 0;
                    while ((read = in.read(buf)) != -1) {
                        totalBytes += read;
                        if (totalBytes > MAX_IMPORT_BYTES) {
                            throw new IllegalArgumentException("Arquivo excede o limite de 5 MB");
                        }
                        bos.write(buf, 0, read);
                    }
                    int count = db.importFromJson(bos.toString("UTF-8"));
                    Toast.makeText(this, getString(R.string.toast_import_ok, count), Toast.LENGTH_SHORT).show();
                    loadNotes();
                    broadcastNotesUpdated(-1L);
                }
            } catch (Exception e) {
                Toast.makeText(this, getString(R.string.toast_import_err, e.getMessage()), Toast.LENGTH_LONG).show();
            }
        }
    }

    private void refreshUi() {
        applyAppTheme();
        updatePermissionsBanner();
        updateFloatButton();
        loadNotes();
    }

    private void updatePermissionsBanner() {
        boolean hasOverlay = Settings.canDrawOverlays(this);
        cardOverlayPerm.setVisibility(hasOverlay ? View.GONE : View.VISIBLE);

        cardNotifPerm.setVisibility(View.GONE);
    }

    private void updateFloatButton() {
        String appTheme = prefs.getAppTheme();
        boolean isLight = !PrefsManager.APP_THEME_DARK.equals(appTheme);
        int bgColor = PrefsManager.APP_THEME_YELLOW.equals(appTheme)
                ? 0xFFFBF6D8
                : (isLight ? 0xFFF5F5F5 : 0xFF000000);
        int fg = isLight ? 0xFF1A1A1A : 0xFFFFFFFF;
        boolean running = FloatingNoteService.isRunning;
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        if (running) {
            bg.setColor(isLight ? 0xFFFFFFFF : Color.TRANSPARENT);
            bg.setStroke(dp(1), fg);
            btnToggleFloat.setTextColor(fg);
        } else {
            bg.setColor(fg);
            btnToggleFloat.setTextColor(isLight ? 0xFFFFFFFF : bgColor);
        }
        btnToggleFloat.setBackground(bg);
        btnToggleFloat.setText(running ? R.string.btn_stop_float : R.string.btn_start_float);

        Drawable[] drawables = btnToggleFloat.getCompoundDrawablesRelative();
        Drawable start = drawables[0];
        if (start != null) {
            start.mutate().setTint(running ? fg : (isLight ? 0xFFFFFFFF : bgColor));
            btnToggleFloat.setCompoundDrawablesRelativeWithIntrinsicBounds(start, null, null, null);
        }
    }

    private void updateTabs() {
        String appTheme = prefs.getAppTheme();
        boolean isLight = !PrefsManager.APP_THEME_DARK.equals(appTheme);
        int bgColor = PrefsManager.APP_THEME_YELLOW.equals(appTheme)
                ? 0xFFFBF6D8
                : (isLight ? 0xFFF5F5F5 : 0xFF000000);
        int borderColor = PrefsManager.APP_THEME_YELLOW.equals(appTheme)
                ? 0xFFE6DEB0
                : (isLight ? 0xFFE5E5E5 : 0xFF262626);
        int fg = isLight ? 0xFF1A1A1A : 0xFFFFFFFF;
        int fg70 = FloatingTheme.withAlpha(fg, 180);

        GradientDrawable allBg = new GradientDrawable();
        allBg.setCornerRadius(dp(20));
        if (!filterPinned) {
            allBg.setColor(fg);
            tabAll.setTextColor(isLight ? 0xFFFFFFFF : bgColor);
        } else {
            allBg.setColor(isLight ? 0xFFFFFFFF : Color.TRANSPARENT);
            allBg.setStroke(dp(1), borderColor);
            tabAll.setTextColor(fg70);
        }
        tabAll.setBackground(allBg);

        GradientDrawable pinBg = new GradientDrawable();
        pinBg.setCornerRadius(dp(20));
        if (filterPinned) {
            pinBg.setColor(fg);
            tabPinned.setTextColor(isLight ? 0xFFFFFFFF : bgColor);
        } else {
            pinBg.setColor(isLight ? 0xFFFFFFFF : Color.TRANSPARENT);
            pinBg.setStroke(dp(1), borderColor);
            tabPinned.setTextColor(fg70);
        }
        tabPinned.setBackground(pinBg);
    }

    private void loadNotes() {
        List<Note> list = db.getAllNotes(searchQuery, filterPinned);
        adapter.submitList(list, prefs.getActiveNoteId(), FloatingNoteService.isRunning);

        int total = list.size();
        tvCount.setText(getString(total == 1 ? R.string.note_count_one : R.string.note_count_many, total));

        if (list.isEmpty()) {
            emptyState.setVisibility(View.VISIBLE);
            if (!searchQuery.trim().isEmpty()) {
                tvEmptyText.setText(R.string.empty_search);
            } else if (filterPinned) {
                tvEmptyText.setText(R.string.empty_pinned);
            } else {
                tvEmptyText.setText(R.string.empty_notes);
            }
        } else {
            emptyState.setVisibility(View.GONE);
        }
    }

    private void requestOverlayPermission() {
        try {
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())
            );
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            try {
                Intent fallback = new Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:" + getPackageName())
                );
                startActivity(fallback);
            } catch (ActivityNotFoundException ignored) {
                Toast.makeText(this, R.string.toast_open_app_settings, Toast.LENGTH_LONG).show();
            }
        }
    }

    private void requestNotifPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF_PERMISSION);
        }
    }

    private void toggleFloatingService() {
        if (FloatingNoteService.isRunning) {
            Intent svc = new Intent(this, FloatingNoteService.class);
            svc.setAction(FloatingNoteService.ACTION_STOP);
            startService(svc);
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, R.string.toast_grant_overlay, Toast.LENGTH_LONG).show();
            requestOverlayPermission();
            return;
        }
        Intent svc = new Intent(this, FloatingNoteService.class);
        svc.setAction(FloatingNoteService.ACTION_START);
        startService(svc);
    }

    private void floatSpecificNote(Note note) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, R.string.toast_grant_overlay, Toast.LENGTH_LONG).show();
            requestOverlayPermission();
            return;
        }
        prefs.setActiveNoteId(note.id);
        Intent svc = new Intent(this, FloatingNoteService.class);
        svc.setAction(FloatingNoteService.ACTION_OPEN_NOTE);
        svc.putExtra(FloatingNoteService.EXTRA_NOTE_ID, note.id);
        startService(svc);
        moveTaskToBack(true);
    }

    private void showNoteOptions(Note note) {
        boolean isPinnedNotif = prefs.getPinnedNotifNoteId() == note.id;
        String[] options = new String[]{
                getString(R.string.opt_float),
                getString(note.pinned ? R.string.opt_unpin : R.string.opt_pin),
                getString(isPinnedNotif ? R.string.opt_notif_unpin : R.string.opt_notif_pin),
                getString(R.string.opt_copy),
                getString(R.string.opt_duplicate),
                getString(R.string.opt_delete)
        };

        new AlertDialog.Builder(this, R.style.PureDialog)
                .setTitle(note.getDisplayTitle(this))
                .setItems(options, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            floatSpecificNote(note);
                            break;
                        case 1:
                            db.setPinned(note.id, !note.pinned);
                            loadNotes();
                            broadcastNotesUpdated(note.id);
                            break;
                        case 2:
                            if (isPinnedNotif) {
                                NotificationHelper.updatePinnedNoteNotification(this, -1L);
                                Toast.makeText(this, R.string.toast_notif_removed, Toast.LENGTH_SHORT).show();
                            } else {
                                NotificationHelper.updatePinnedNoteNotification(this, note.id);
                                Toast.makeText(this, R.string.toast_notif_pinned, Toast.LENGTH_SHORT).show();
                            }
                            break;
                        case 3:
                            String full = note.getFullText();
                            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                            if (cm != null && !full.isEmpty()) {
                                ClipData clip = ClipData.newPlainText(getString(R.string.app_name), full);
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    PersistableBundle extras = new PersistableBundle();
                                    extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
                                    clip.getDescription().setExtras(extras);
                                }
                                cm.setPrimaryClip(clip);
                                Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
                            }
                            break;
                        case 4:
                            long dupId = db.insertNote(note.title + getString(R.string.copy_suffix), note.content, false);
                            loadNotes();
                            broadcastNotesUpdated(dupId);
                            Toast.makeText(this, R.string.toast_duplicated, Toast.LENGTH_SHORT).show();
                            break;
                        case 5:
                            db.deleteNote(note.id);
                            if (isPinnedNotif) {
                                NotificationHelper.updatePinnedNoteNotification(this, -1L);
                            }
                            loadNotes();
                            broadcastNotesUpdated(note.id);
                            Toast.makeText(this, R.string.deleted, Toast.LENGTH_SHORT).show();
                            break;
                    }
                })
                .show();
    }

    private String getLanguageDisplayName(String code) {
        if (LocaleHelper.LANG_PT.equals(code)) return getString(R.string.lang_pt);
        if (LocaleHelper.LANG_EN.equals(code)) return getString(R.string.lang_en);
        if (LocaleHelper.LANG_ES.equals(code)) return getString(R.string.lang_es);
        return getString(R.string.lang_system);
    }

    private String getFontSizeDisplayName(int sp) {
        if (sp <= 13) return getString(R.string.font_small) + " (13sp)";
        if (sp >= 20) return getString(R.string.font_large) + " (20sp)";
        return getString(R.string.font_medium) + " (16sp)";
    }

    private String getAppThemeDisplayName(String code) {
        if (PrefsManager.APP_THEME_LIGHT.equals(code)) return getString(R.string.app_theme_light);
        if (PrefsManager.APP_THEME_YELLOW.equals(code)) return getString(R.string.app_theme_yellow);
        return getString(R.string.app_theme_dark);
    }

    private void showSettingsDialog() {
        FloatingTheme currentTheme = FloatingTheme.byId(prefs.getThemeId());
        String hideModeName = PrefsManager.COLLAPSE_BUBBLE.equals(prefs.getCollapseMode())
                ? getString(R.string.mode_bubble)
                : getString(R.string.mode_edge);

        String[] items = new String[]{
                getString(R.string.settings_app_theme, getAppThemeDisplayName(prefs.getAppTheme())),
                getString(R.string.settings_color, currentTheme.getName(this)),
                getString(R.string.settings_opacity, prefs.getOpacityPercent()),
                getString(R.string.label_font_size) + ": " + getFontSizeDisplayName(prefs.getFontSizeSp()),
                getString(R.string.settings_hide_mode, hideModeName),
                getString(R.string.settings_language, getLanguageDisplayName(prefs.getLanguageCode())),
                getString(R.string.settings_export),
                getString(R.string.settings_import),
                getString(R.string.settings_about)
        };

        new AlertDialog.Builder(this, R.style.PureDialog)
                .setTitle(R.string.settings_title)
                .setItems(items, (dialog, which) -> {
                    switch (which) {
                        case 0:
                            showAppThemePicker();
                            break;
                        case 1:
                            showColorPicker(currentTheme);
                            break;
                        case 2:
                            showOpacityPicker();
                            break;
                        case 3:
                            showFontSizePicker();
                            break;
                        case 4:
                            showHideModePicker();
                            break;
                        case 5:
                            showLanguagePicker();
                            break;
                        case 6:
                            launchSafeForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT)
                                    .addCategory(Intent.CATEGORY_OPENABLE)
                                    .setType("application/json")
                                    .putExtra(Intent.EXTRA_TITLE, "nota-flutuar-backup.json"), REQ_EXPORT_JSON);
                            break;
                        case 7:
                            launchSafeForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                                    .addCategory(Intent.CATEGORY_OPENABLE)
                                    .setType("*/*"), REQ_IMPORT_JSON);
                            break;
                        case 8:
                            new AlertDialog.Builder(this, R.style.PureDialog)
                                    .setTitle(R.string.about_title)
                                    .setMessage(R.string.about_message)
                                    .setPositiveButton(R.string.btn_ok, null)
                                    .show();
                            break;
                    }
                })
                .setNegativeButton(R.string.btn_close, null)
                .show();
    }

    private void showAppThemePicker() {
        String cur = prefs.getAppTheme();
        String[] codes = {
                PrefsManager.APP_THEME_DARK,
                PrefsManager.APP_THEME_LIGHT,
                PrefsManager.APP_THEME_YELLOW
        };
        String[] labels = {
                getString(R.string.app_theme_dark) + (PrefsManager.APP_THEME_DARK.equals(cur) ? "  ✓" : ""),
                getString(R.string.app_theme_light) + (PrefsManager.APP_THEME_LIGHT.equals(cur) ? "  ✓" : ""),
                getString(R.string.app_theme_yellow) + (PrefsManager.APP_THEME_YELLOW.equals(cur) ? "  ✓" : "")
        };
        new AlertDialog.Builder(this, R.style.PureDialog)
                .setTitle(R.string.dialog_app_theme_title)
                .setItems(labels, (d2, i2) -> {
                    prefs.setAppTheme(codes[i2]);
                    refreshUi();
                })
                .show();
    }

    private void showColorPicker(FloatingTheme currentTheme) {
        String[] colorNames = new String[FloatingTheme.ALL.length];
        for (int i = 0; i < FloatingTheme.ALL.length; i++) {
            FloatingTheme t = FloatingTheme.ALL[i];
            colorNames[i] = t.getName(this) + (t.id == currentTheme.id ? "  ✓" : "");
        }
        new AlertDialog.Builder(this, R.style.PureDialog)
                .setTitle(R.string.dialog_color_title)
                .setItems(colorNames, (d2, i2) -> {
                    prefs.setThemeId(FloatingTheme.ALL[i2].id);
                    notifyStyleChanged();
                })
                .show();
    }

    private void showOpacityPicker() {
        int curOp = prefs.getOpacityPercent();
        int[] values = FloatingTheme.OPACITY_LEVELS;
        String[] labels = {
                "100%" + (curOp == 100 ? "  ✓" : ""),
                "75%" + (curOp == 75 ? "  ✓" : ""),
                "50%" + (curOp == 50 ? "  ✓" : ""),
                "25%" + (curOp == 25 ? "  ✓" : "")
        };
        new AlertDialog.Builder(this, R.style.PureDialog)
                .setTitle(R.string.dialog_opacity_title)
                .setItems(labels, (d2, i2) -> {
                    prefs.setOpacityPercent(values[i2]);
                    notifyStyleChanged();
                })
                .show();
    }

    private void showFontSizePicker() {
        int cur = prefs.getFontSizeSp();
        int[] sizes = {13, 16, 20};
        String[] labels = {
                getString(R.string.font_small) + " (13sp)" + (cur == 13 ? "  ✓" : ""),
                getString(R.string.font_medium) + " (16sp)" + (cur == 16 ? "  ✓" : ""),
                getString(R.string.font_large) + " (20sp)" + (cur == 20 ? "  ✓" : "")
        };
        new AlertDialog.Builder(this, R.style.PureDialog)
                .setTitle(R.string.label_font_size)
                .setItems(labels, (d2, i2) -> {
                    prefs.setFontSizeSp(sizes[i2]);
                    notifyStyleChanged();
                })
                .show();
    }

    private void showHideModePicker() {
        boolean isBubble = PrefsManager.COLLAPSE_BUBBLE.equals(prefs.getCollapseMode());
        String[] labels = {
                getString(R.string.dialog_hide_mode_edge) + (!isBubble ? "  ✓" : ""),
                getString(R.string.dialog_hide_mode_bubble) + (isBubble ? "  ✓" : "")
        };
        new AlertDialog.Builder(this, R.style.PureDialog)
                .setTitle(R.string.dialog_hide_mode_title)
                .setItems(labels, (d2, i2) -> {
                    prefs.setCollapseMode(i2 == 0 ? PrefsManager.COLLAPSE_EDGE : PrefsManager.COLLAPSE_BUBBLE);
                    notifyStyleChanged();
                })
                .show();
    }

    private void showLanguagePicker() {
        String cur = prefs.getLanguageCode();
        String[] codes = {
                LocaleHelper.LANG_SYSTEM,
                LocaleHelper.LANG_PT,
                LocaleHelper.LANG_EN,
                LocaleHelper.LANG_ES
        };
        String[] labels = {
                getString(R.string.lang_system) + (LocaleHelper.LANG_SYSTEM.equals(cur) ? "  ✓" : ""),
                getString(R.string.lang_pt) + (LocaleHelper.LANG_PT.equals(cur) ? "  ✓" : ""),
                getString(R.string.lang_en) + (LocaleHelper.LANG_EN.equals(cur) ? "  ✓" : ""),
                getString(R.string.lang_es) + (LocaleHelper.LANG_ES.equals(cur) ? "  ✓" : "")
        };
        new AlertDialog.Builder(this, R.style.PureDialog)
                .setTitle(R.string.dialog_language_title)
                .setItems(labels, (d2, i2) -> {
                    prefs.setLanguageCode(codes[i2]);
                    notifyStyleChanged();
                    recreate();
                })
                .show();
    }

    private void launchSafeForResult(Intent intent, int reqCode) {
        try {
            startActivityForResult(intent, reqCode);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this, R.string.toast_no_file_manager, Toast.LENGTH_LONG).show();
        }
    }

    private void notifyStyleChanged() {
        if (FloatingNoteService.isRunning) {
            Intent svc = new Intent(this, FloatingNoteService.class);
            svc.setAction(FloatingNoteService.ACTION_APPLY_STYLE);
            startService(svc);
        }
    }

    private void broadcastNotesUpdated(long noteId) {
        Intent b = new Intent(FloatingNoteService.BROADCAST_NOTES_UPDATED);
        b.setPackage(getPackageName());
        b.putExtra(FloatingNoteService.EXTRA_NOTE_ID, noteId);
        sendBroadcast(b, FloatingNoteService.PERM_INTERNAL_BROADCAST);
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerInternalReceiver(BroadcastReceiver receiver, IntentFilter filter) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, FloatingNoteService.PERM_INTERNAL_BROADCAST, null, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(receiver, filter, FloatingNoteService.PERM_INTERNAL_BROADCAST, null);
        }
    }

    private void applyAppTheme() {
        String appTheme = prefs.getAppTheme();
        boolean isLight = !PrefsManager.APP_THEME_DARK.equals(appTheme);
        int bg = PrefsManager.APP_THEME_YELLOW.equals(appTheme)
                ? 0xFFFBF6D8
                : (isLight ? 0xFFF5F5F5 : 0xFF000000);
        int surfaceColor = isLight ? 0xFFFFFFFF : 0xFF121212;
        int borderColor = PrefsManager.APP_THEME_YELLOW.equals(appTheme)
                ? 0xFFE6DEB0
                : (isLight ? 0xFFE5E5E5 : 0xFF262626);
        int fg = isLight ? 0xFF1A1A1A : 0xFFFFFFFF;
        int fg70 = FloatingTheme.withAlpha(fg, 180);
        int fg45 = FloatingTheme.withAlpha(fg, 120);

        View root = findViewById(R.id.rootMain);
        if (root != null) {
            root.setBackgroundColor(bg);
        }
        Window window = getWindow();
        if (window != null) {
            window.setStatusBarColor(bg);
            window.setNavigationBarColor(bg);
            View decor = window.getDecorView();
            int flags = decor.getSystemUiVisibility();
            if (isLight) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            }
            decor.setSystemUiVisibility(flags);
        }

        TextView tvAppTitle = findViewById(R.id.tvAppTitle);
        if (tvAppTitle != null) {
            tvAppTitle.setTextColor(fg);
        }
        TextView tvOfflineBadge = findViewById(R.id.tvOfflineBadge);
        if (tvOfflineBadge != null) {
            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setCornerRadius(dp(6));
            badgeBg.setColor(surfaceColor);
            badgeBg.setStroke(dp(1), borderColor);
            tvOfflineBadge.setBackground(badgeBg);
            tvOfflineBadge.setTextColor(fg70);
        }
        TextView tvSubtitle = findViewById(R.id.tvSubtitle);
        if (tvSubtitle != null) {
            tvSubtitle.setVisibility(View.GONE);
        }
        ImageButton btnSettings = findViewById(R.id.btnSettings);
        if (btnSettings != null) {
            btnSettings.setColorFilter(fg);
        }
        View searchContainer = findViewById(R.id.searchContainer);
        if (searchContainer != null) {
            GradientDrawable searchBg = new GradientDrawable();
            searchBg.setCornerRadius(dp(12));
            searchBg.setColor(surfaceColor);
            searchBg.setStroke(dp(1), borderColor);
            searchContainer.setBackground(searchBg);
        }
        android.widget.ImageView ivSearchIcon = findViewById(R.id.ivSearchIcon);
        if (ivSearchIcon != null) {
            ivSearchIcon.setColorFilter(fg45);
        }
        etSearch.setTextColor(fg);
        etSearch.setHintTextColor(fg45);
        btnClearSearch.setColorFilter(fg70);
        tvCount.setTextColor(fg45);
        tvEmptyText.setTextColor(fg45);

        ImageButton fab = findViewById(R.id.fabNewNote);
        if (fab != null) {
            GradientDrawable fabBg = new GradientDrawable();
            fabBg.setShape(GradientDrawable.OVAL);
            fabBg.setColor(fg);
            fab.setBackground(fabBg);
            fab.setColorFilter(isLight ? 0xFFFFFFFF : bg);
        }

        updateTabs();
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    @SuppressWarnings("deprecation")
    private static void applyLegacyInsets(View v, android.view.WindowInsets insets) {
        v.setPadding(insets.getSystemWindowInsetLeft(),
                insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(),
                insets.getSystemWindowInsetBottom());
    }
}
