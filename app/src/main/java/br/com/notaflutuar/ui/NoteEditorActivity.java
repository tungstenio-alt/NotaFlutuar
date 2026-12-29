package br.com.notaflutuar.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PersistableBundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.Window;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;

import br.com.notaflutuar.R;
import br.com.notaflutuar.data.FloatingTheme;
import br.com.notaflutuar.data.LocaleHelper;
import br.com.notaflutuar.data.Note;
import br.com.notaflutuar.data.NoteDatabase;
import br.com.notaflutuar.data.PrefsManager;
import br.com.notaflutuar.service.FloatingNoteService;
import br.com.notaflutuar.service.NotificationHelper;

/**
 * Editor minimalista em preto puro com salvamento automático local e suporte a PT / EN / ES.
 */
public class NoteEditorActivity extends Activity {

    public static final String EXTRA_NOTE_ID = "extra_note_id";

    private NoteDatabase db;
    private PrefsManager prefs;
    private long noteId = -1L;
    private boolean isPinned = false;
    private boolean isDeleting = false;
    private boolean hasUnsavedChanges = false;
    private boolean suppressWatcher = false;

    private EditText etTitle;
    private EditText etContent;
    private ImageButton btnPin;
    private ImageButton btnNotif;
    private TextView tvStatus;
    private TextView tvCount;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable autoSaveRunnable = this::saveNote;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleHelper.wrapContext(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_note_editor);

        db = NoteDatabase.getInstance(this);
        prefs = new PrefsManager(this);

        View root = findViewById(R.id.rootEditor);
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

        etTitle = findViewById(R.id.etTitle);
        etContent = findViewById(R.id.etContent);
        btnPin = findViewById(R.id.btnEditorPin);
        btnNotif = findViewById(R.id.btnEditorNotif);
        tvStatus = findViewById(R.id.tvEditorStatus);
        tvCount = findViewById(R.id.tvEditorCount);

        noteId = getIntent().getLongExtra(EXTRA_NOTE_ID, -1L);
        loadNote(true);

        findViewById(R.id.btnBack).setOnClickListener(v -> finish());
        btnPin.setOnClickListener(v -> togglePin());
        btnNotif.setOnClickListener(v -> togglePinnedNotification());
        findViewById(R.id.btnEditorFloat).setOnClickListener(v -> openFloating());
        findViewById(R.id.btnEditorCopy).setOnClickListener(v -> copyNote());
        findViewById(R.id.btnEditorDelete).setOnClickListener(v -> confirmDelete());

        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (suppressWatcher) {
                    return;
                }
                hasUnsavedChanges = true;
                tvStatus.setText(R.string.saving);
                updateCounts();
                handler.removeCallbacks(autoSaveRunnable);
                handler.postDelayed(autoSaveRunnable, 350);
            }
        };
        etTitle.addTextChangedListener(watcher);
        etContent.addTextChangedListener(watcher);
        updateCounts();
        updateIcons();
        applyAppTheme();
    }

    @Override
    protected void onResume() {
        super.onResume();
        applyAppTheme();
        if (!isDeleting && noteId > 0 && !hasUnsavedChanges) {
            Note latest = db.getNoteById(noteId);
            if (latest == null) {
                isDeleting = true;
                Toast.makeText(this, R.string.toast_note_deleted_ext, Toast.LENGTH_SHORT).show();
                finish();
                return;
            }
            String curTitle = etTitle.getText().toString();
            String curContent = etContent.getText().toString();
            if (!latest.title.equals(curTitle) || !latest.content.equals(curContent) || latest.pinned != isPinned) {
                suppressWatcher = true;
                etTitle.setText(latest.title);
                etContent.setText(latest.content);
                etContent.setSelection(etContent.getText().length());
                isPinned = latest.pinned;
                suppressWatcher = false;
                updateCounts();
                updateIcons();
                tvStatus.setText(R.string.saved_local);
            } else {
                updateIcons();
            }
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        handler.removeCallbacks(autoSaveRunnable);
        if (!isDeleting) {
            saveNote();
        }
    }

    private void loadNote(boolean requestFocusIfNew) {
        suppressWatcher = true;
        if (noteId > 0) {
            Note note = db.getNoteById(noteId);
            if (note != null) {
                etTitle.setText(note.title);
                etContent.setText(note.content);
                isPinned = note.pinned;
                tvStatus.setText(R.string.saved_local);
            } else {
                noteId = -1L;
            }
        }
        if (noteId <= 0) {
            if (requestFocusIfNew) {
                etContent.requestFocus();
            }
            tvStatus.setText(R.string.new_note_local);
        }
        suppressWatcher = false;
    }

    private void saveNote() {
        String title = etTitle.getText().toString();
        String content = etContent.getText().toString();

        if (noteId <= 0) {
            if (title.trim().isEmpty() && content.trim().isEmpty()) {
                return;
            }
            noteId = db.insertNote(title, content, isPinned);
            hasUnsavedChanges = false;
            tvStatus.setText(R.string.saved_local);
            notifyChangeBroadcast();
            return;
        }

        if (hasUnsavedChanges) {
            boolean updated = db.updateNote(noteId, title, content);
            if (!updated) {
                noteId = db.insertNote(title, content, isPinned);
            }
            hasUnsavedChanges = false;
            tvStatus.setText(R.string.saved_local);
            NotificationHelper.refreshPinnedNotificationIfMatches(this, noteId);
            notifyChangeBroadcast();
        }
    }

    private void togglePin() {
        isPinned = !isPinned;
        if (noteId > 0) {
            db.setPinned(noteId, isPinned);
            notifyChangeBroadcast();
        }
        updateIcons();
        Toast.makeText(this, isPinned ? R.string.toast_pinned : R.string.toast_unpinned, Toast.LENGTH_SHORT).show();
    }

    private void togglePinnedNotification() {
        saveNote();
        if (noteId <= 0) {
            Toast.makeText(this, R.string.toast_write_before_pin, Toast.LENGTH_SHORT).show();
            return;
        }
        long currentPinned = prefs.getPinnedNotifNoteId();
        if (currentPinned == noteId) {
            NotificationHelper.updatePinnedNoteNotification(this, -1L);
            Toast.makeText(this, R.string.toast_notif_removed, Toast.LENGTH_SHORT).show();
        } else {
            NotificationHelper.updatePinnedNoteNotification(this, noteId);
            Toast.makeText(this, R.string.toast_notif_pinned, Toast.LENGTH_SHORT).show();
        }
        updateIcons();
    }

    private void openFloating() {
        saveNote();
        if (noteId <= 0) {
            noteId = db.insertNote(etTitle.getText().toString(), etContent.getText().toString(), isPinned);
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, R.string.toast_grant_overlay, Toast.LENGTH_LONG).show();
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            } catch (ActivityNotFoundException e) {
                Toast.makeText(this, R.string.toast_open_app_settings, Toast.LENGTH_LONG).show();
            }
            return;
        }
        Intent svc = new Intent(this, FloatingNoteService.class);
        svc.setAction(FloatingNoteService.ACTION_OPEN_NOTE);
        svc.putExtra(FloatingNoteService.EXTRA_NOTE_ID, noteId);
        startService(svc);
        moveTaskToBack(true);
    }

    private void copyNote() {
        Note temp = new Note(noteId, etTitle.getText().toString(), etContent.getText().toString(), isPinned, 0, 0);
        String text = temp.getFullText();
        if (text.isEmpty()) {
            return;
        }
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            ClipData clip = ClipData.newPlainText(getString(R.string.app_name), text);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PersistableBundle extras = new PersistableBundle();
                extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
                clip.getDescription().setExtras(extras);
            }
            cm.setPrimaryClip(clip);
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void confirmDelete() {
        if (noteId <= 0) {
            isDeleting = true;
            finish();
            return;
        }
        new AlertDialog.Builder(this, R.style.PureDialog)
                .setTitle(R.string.delete_note_title)
                .setMessage(R.string.delete_note_msg)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.btn_delete, (d, w) -> {
                    isDeleting = true;
                    handler.removeCallbacks(autoSaveRunnable);
                    db.deleteNote(noteId);
                    if (prefs.getPinnedNotifNoteId() == noteId) {
                        NotificationHelper.updatePinnedNoteNotification(this, -1L);
                    }
                    notifyChangeBroadcast();
                    Toast.makeText(this, R.string.deleted, Toast.LENGTH_SHORT).show();
                    finish();
                })
                .show();
    }

    private void updateIcons() {
        btnPin.setImageResource(isPinned ? R.drawable.ic_pin_filled : R.drawable.ic_pin_outline);
        btnPin.setAlpha(isPinned ? 1f : 0.65f);

        boolean pinnedInNotif = noteId > 0 && prefs.getPinnedNotifNoteId() == noteId;
        btnNotif.setAlpha(pinnedInNotif ? 1f : 0.55f);
    }

    private void updateCounts() {
        tvCount.setText(FormatUtil.countSummary(this, etContent.getText().toString()));
    }

    private void notifyChangeBroadcast() {
        Intent b = new Intent(FloatingNoteService.BROADCAST_NOTES_UPDATED);
        b.setPackage(getPackageName());
        b.putExtra(FloatingNoteService.EXTRA_NOTE_ID, noteId);
        sendBroadcast(b, FloatingNoteService.PERM_INTERNAL_BROADCAST);
    }

    private void applyAppTheme() {
        String appTheme = prefs.getAppTheme();
        boolean isLight = !PrefsManager.APP_THEME_DARK.equals(appTheme);
        int bg = PrefsManager.APP_THEME_YELLOW.equals(appTheme)
                ? 0xFFFBF6D8
                : (isLight ? 0xFFF5F5F5 : 0xFF000000);
        int fg = isLight ? 0xFF1A1A1A : 0xFFFFFFFF;
        int fg50 = FloatingTheme.withAlpha(fg, 130);

        View root = findViewById(R.id.rootEditor);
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

        etTitle.setTextColor(fg);
        etTitle.setHintTextColor(fg50);
        etContent.setTextColor(fg);
        etContent.setHintTextColor(fg50);
        tvStatus.setTextColor(fg50);
        tvCount.setTextColor(fg50);

        ((ImageButton) findViewById(R.id.btnBack)).setColorFilter(fg);
        btnPin.setColorFilter(fg);
        btnNotif.setColorFilter(fg);
        ((ImageButton) findViewById(R.id.btnEditorFloat)).setColorFilter(fg);
        ((ImageButton) findViewById(R.id.btnEditorCopy)).setColorFilter(fg);
        ((ImageButton) findViewById(R.id.btnEditorDelete)).setColorFilter(fg);
    }

    @SuppressWarnings("deprecation")
    private static void applyLegacyInsets(View v, android.view.WindowInsets insets) {
        v.setPadding(insets.getSystemWindowInsetLeft(),
                insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(),
                insets.getSystemWindowInsetBottom());
    }
}
