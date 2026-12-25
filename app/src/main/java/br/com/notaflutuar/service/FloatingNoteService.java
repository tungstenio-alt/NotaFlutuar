package br.com.notaflutuar.service;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PersistableBundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

import br.com.notaflutuar.R;
import br.com.notaflutuar.data.FloatingTheme;
import br.com.notaflutuar.data.LocaleHelper;
import br.com.notaflutuar.data.Note;
import br.com.notaflutuar.data.NoteDatabase;
import br.com.notaflutuar.data.PrefsManager;
import br.com.notaflutuar.ui.FormatUtil;

/**
 * Serviço em primeiro plano que exibe a nota flutuante moderna sem barra superior
 * sobre outros aplicativos, com redimensionamento livre, bolha ou aba lateral
 * puxável e tradução dinâmica PT / EN / ES.
 */
public class FloatingNoteService extends Service {

    public static final String ACTION_START = "br.com.notaflutuar.action.START";
    public static final String ACTION_STOP = "br.com.notaflutuar.action.STOP";
    public static final String ACTION_TOGGLE = "br.com.notaflutuar.action.TOGGLE";
    public static final String ACTION_OPEN_NOTE = "br.com.notaflutuar.action.OPEN_NOTE";
    public static final String ACTION_NEW_NOTE = "br.com.notaflutuar.action.NEW_NOTE";
    public static final String ACTION_APPLY_STYLE = "br.com.notaflutuar.action.APPLY_STYLE";

    public static final String BROADCAST_NOTES_UPDATED = "br.com.notaflutuar.broadcast.NOTES_UPDATED";
    public static final String BROADCAST_SERVICE_STATE = "br.com.notaflutuar.broadcast.SERVICE_STATE";
    public static final String BROADCAST_LANGUAGE_CHANGED = "br.com.notaflutuar.broadcast.LANGUAGE_CHANGED";
    public static final String PERM_INTERNAL_BROADCAST = "br.com.notaflutuar.permission.INTERNAL_BROADCAST";

    public static final String EXTRA_NOTE_ID = "extra_note_id";

    /** Estado real em memória do serviço. */
    public static volatile boolean isRunning = false;

    private WindowManager windowManager;
    private NoteDatabase db;
    private PrefsManager prefs;
    private final Handler handler = new Handler(Looper.getMainLooper());

    // Bolha flutuante
    private View bubbleView;
    private WindowManager.LayoutParams bubbleParams;
    private ImageView ivBubbleIcon;
    private View bubbleDot;

    // Aba lateral (puxar da borda da tela)
    private View edgeTabView;
    private WindowManager.LayoutParams edgeTabParams;
    private View edgeTabPill;

    // Janela expandida da nota
    private View windowView;
    private WindowManager.LayoutParams windowParams;
    private View windowRoot;
    private View dragIndicator;
    private View dragTopZone;
    private View dragBottomZone;
    private View resizeLeftEdge;
    private View resizeRightEdge;
    private View resizeBottomEdge;
    private View dividerSettings;
    private View noteBodyContainer;
    private ScrollView settingsPanel;
    private LinearLayout colorSwatchesRow;
    private TextView tvLabelColor;
    private TextView tvSelectedColorName;
    private TextView tvLabelOpacity;
    private TextView tvLabelFontSize;
    private TextView tvLabelHideMode;
    private TextView tvLabelLanguage;
    private TextView tvIndex;
    private TextView tvTime;
    private TextView tvSaved;
    private TextView btnOp100;
    private TextView btnOp75;
    private TextView btnOp50;
    private TextView btnOp25;
    private TextView btnFontSmall;
    private TextView btnFontMedium;
    private TextView btnFontLarge;
    private TextView btnModeBubble;
    private TextView btnModeEdge;
    private TextView btnLangPt;
    private TextView btnLangEn;
    private TextView btnLangEs;
    private TextView btnCopyText;
    private TextView btnToggleTitleText;
    private TextView btnNewText;
    private EditText etTitle;
    private EditText etContent;
    private ImageButton btnMenu;
    private ImageButton btnMinimize;
    private ImageButton btnClose;
    private ImageButton btnDone;
    private ImageButton btnPrev;
    private ImageButton btnNext;
    private ImageView handleResize;

    private boolean isExpanded = false;
    private boolean isSettingsOpen = false;
    private boolean forceShowTitle = false;
    private boolean windowFocusable = false;
    private boolean suppressTextWatcher = false;
    private boolean hasPendingSave = false;
    private long activeNoteId = -1L;
    private Note activeNote = null;

    private final Runnable autoSaveRunnable = this::saveCurrentNote;

    private final BroadcastReceiver notesReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) {
                return;
            }
            String action = intent.getAction();
            if (BROADCAST_NOTES_UPDATED.equals(action)) {
                long changedId = intent.getLongExtra(EXTRA_NOTE_ID, -1L);
                if ((changedId == activeNoteId || changedId == -1L) && !hasPendingSave) {
                    reloadActiveNote(false);
                } else {
                    updateNoteIndexText();
                    updateBubbleDot();
                    updateNotification();
                }
            } else if (BROADCAST_LANGUAGE_CHANGED.equals(action)) {
                applyLocalizedStrings();
                applyWindowThemeAndOpacity();
                updateNotification();
            }
        }
    };

    private Context localizedContext() {
        return LocaleHelper.wrapContext(this);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(WINDOW_SERVICE);
        db = NoteDatabase.getInstance(this);
        prefs = new PrefsManager(this);

        IntentFilter filter = new IntentFilter();
        filter.addAction(BROADCAST_NOTES_UPDATED);
        filter.addAction(BROADCAST_LANGUAGE_CHANGED);
        registerInternalReceiver(notesReceiver, filter);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(localizedContext(), R.string.toast_grant_overlay, Toast.LENGTH_LONG).show();
            stopSelfCleanly();
            return START_NOT_STICKY;
        }

        String action = intent != null ? intent.getAction() : ACTION_START;
        if (ACTION_STOP.equals(action)) {
            stopSelfCleanly();
            return START_NOT_STICKY;
        }

        ensureForegroundStarted();
        isRunning = true;
        prefs.setServiceRunning(true);
        ensureViewsCreated();

        if (ACTION_OPEN_NOTE.equals(action) && intent != null) {
            long requestedId = intent.getLongExtra(EXTRA_NOTE_ID, -1L);
            if (requestedId > 0) {
                saveCurrentNote();
                activeNoteId = requestedId;
                prefs.setActiveNoteId(requestedId);
            }
            forceShowTitle = false;
            reloadActiveNote(true);
            showSettingsPanel(false);
            showExpandedWindow();
        } else if (ACTION_NEW_NOTE.equals(action)) {
            createNewFloatingNote();
        } else if (ACTION_TOGGLE.equals(action)) {
            if (isExpanded) {
                collapseFloatingNote();
            } else {
                reloadActiveNote(true);
                showSettingsPanel(false);
                showExpandedWindow();
            }
        } else if (ACTION_APPLY_STYLE.equals(action)) {
            applyLocalizedStrings();
            applyWindowThemeAndOpacity();
            if (!isExpanded) {
                collapseFloatingNote();
            }
            updateNotification();
        } else {
            if (activeNoteId <= 0) {
                activeNoteId = prefs.getActiveNoteId();
            }
            reloadActiveNote(true);
            if (!isExpanded && !isCollapsedViewAttached() && windowView.getParent() == null) {
                collapseFloatingNote();
            }
        }

        broadcastServiceState(true);
        updateNotification();
        return START_STICKY;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        clampOverlaysToScreen();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(autoSaveRunnable);
        saveCurrentNote();
        removeViewSafe(bubbleView);
        removeViewSafe(edgeTabView);
        removeViewSafe(windowView);
        try {
            unregisterReceiver(notesReceiver);
        } catch (IllegalArgumentException ignored) {}
        isRunning = false;
        prefs.setServiceRunning(false);
        broadcastServiceState(false);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private boolean isCollapsedViewAttached() {
        return (bubbleView != null && bubbleView.getParent() != null)
                || (edgeTabView != null && edgeTabView.getParent() != null);
    }

    private void ensureForegroundStarted() {
        Notification notification = NotificationHelper.buildServiceNotification(this, isExpanded, activeNote);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NotificationHelper.NOTIF_ID_SERVICE, notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else {
            startForeground(NotificationHelper.NOTIF_ID_SERVICE, notification);
        }
    }

    private void updateNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) {
            nm.notify(NotificationHelper.NOTIF_ID_SERVICE,
                    NotificationHelper.buildServiceNotification(this, isExpanded, activeNote));
        }
    }

    private void stopSelfCleanly() {
        handler.removeCallbacks(autoSaveRunnable);
        saveCurrentNote();
        removeViewSafe(bubbleView);
        removeViewSafe(edgeTabView);
        removeViewSafe(windowView);
        isRunning = false;
        prefs.setServiceRunning(false);
        broadcastServiceState(false);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void clampOverlaysToScreen() {
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        if (bubbleParams != null) {
            int size = bubbleParams.width;
            bubbleParams.x = clamp(bubbleParams.x, dp(6), Math.max(dp(6), metrics.widthPixels - size - dp(6)));
            bubbleParams.y = clamp(bubbleParams.y, dp(24), Math.max(dp(24), metrics.heightPixels - size - dp(24)));
            updateLayoutSafe(bubbleView, bubbleParams);
            prefs.setBubblePosition(bubbleParams.x, bubbleParams.y);
        }
        if (edgeTabParams != null) {
            int tabW = edgeTabParams.width;
            int tabH = edgeTabParams.height;
            edgeTabParams.x = PrefsManager.EDGE_LEFT.equals(prefs.getEdgeSide())
                    ? 0
                    : Math.max(0, metrics.widthPixels - tabW);
            edgeTabParams.y = clamp(edgeTabParams.y, dp(32), Math.max(dp(32), metrics.heightPixels - tabH - dp(32)));
            updateLayoutSafe(edgeTabView, edgeTabParams);
            prefs.setEdgeY(edgeTabParams.y);
        }
        if (windowParams != null) {
            windowParams.width = clamp(windowParams.width, dp(170), Math.max(dp(170), metrics.widthPixels - dp(12)));
            windowParams.height = clamp(windowParams.height, dp(140), Math.max(dp(140), metrics.heightPixels - dp(80)));
            windowParams.x = clamp(windowParams.x, 0, Math.max(0, metrics.widthPixels - windowParams.width));
            windowParams.y = clamp(windowParams.y, dp(24), Math.max(dp(24), metrics.heightPixels - windowParams.height - dp(24)));
            updateLayoutSafe(windowView, windowParams);
            prefs.setWindowPosition(windowParams.x, windowParams.y);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void ensureViewsCreated() {
        if (bubbleView != null && edgeTabView != null && windowView != null) {
            return;
        }
        LayoutInflater inflater = LayoutInflater.from(localizedContext());
        DisplayMetrics dm = getResources().getDisplayMetrics();

        // ===== 1. BOLHA FLUTUANTE =====
        bubbleView = inflater.inflate(R.layout.view_floating_bubble, null);
        ivBubbleIcon = bubbleView.findViewById(R.id.ivBubbleIcon);
        bubbleDot = bubbleView.findViewById(R.id.bubbleDot);

        int bubbleSize = dp(52);
        int defaultBubbleX = dm.widthPixels - bubbleSize - dp(8);
        int defaultBubbleY = dm.heightPixels / 3;

        bubbleParams = new WindowManager.LayoutParams(
                bubbleSize,
                bubbleSize,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );
        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        bubbleParams.x = clamp(prefs.getBubbleX(defaultBubbleX), dp(6), Math.max(dp(6), dm.widthPixels - bubbleSize - dp(6)));
        bubbleParams.y = clamp(prefs.getBubbleY(defaultBubbleY), dp(24), Math.max(dp(24), dm.heightPixels - bubbleSize - dp(40)));

        bubbleView.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                DisplayMetrics metrics = getResources().getDisplayMetrics();
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = bubbleParams.x;
                        startY = bubbleParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = event.getRawX() - touchX;
                        float dy = event.getRawY() - touchY;
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) {
                            moved = true;
                        }
                        if (moved) {
                            bubbleParams.x = clamp((int) (startX + dx), 0, Math.max(0, metrics.widthPixels - bubbleSize));
                            bubbleParams.y = clamp((int) (startY + dy), dp(24), Math.max(dp(24), metrics.heightPixels - bubbleSize - dp(24)));
                            updateLayoutSafe(bubbleView, bubbleParams);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved) {
                            reloadActiveNote(true);
                            showSettingsPanel(false);
                            showExpandedWindow();
                        } else {
                            int mid = metrics.widthPixels / 2;
                            if (bubbleParams.x + bubbleSize / 2 < mid) {
                                bubbleParams.x = dp(6);
                            } else {
                                bubbleParams.x = Math.max(0, metrics.widthPixels - bubbleSize - dp(6));
                            }
                            updateLayoutSafe(bubbleView, bubbleParams);
                            prefs.setBubblePosition(bubbleParams.x, bubbleParams.y);
                        }
                        return true;
                }
                return false;
            }
        });

        // ===== 2. ABA LATERAL (PUXAR DO LADO DA TELA) =====
        edgeTabView = inflater.inflate(R.layout.view_floating_edge_tab, null);
        edgeTabPill = edgeTabView.findViewById(R.id.edgeTabPill);

        int tabW = dp(22);
        int tabH = dp(84);
        int defaultEdgeY = dm.heightPixels / 3;

        edgeTabParams = new WindowManager.LayoutParams(
                tabW,
                tabH,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
        );
        edgeTabParams.gravity = Gravity.TOP | Gravity.START;
        edgeTabParams.x = PrefsManager.EDGE_LEFT.equals(prefs.getEdgeSide())
                ? 0
                : Math.max(0, dm.widthPixels - tabW);
        edgeTabParams.y = clamp(prefs.getEdgeY(defaultEdgeY), dp(32), Math.max(dp(32), dm.heightPixels - tabH - dp(32)));

        edgeTabView.setOnTouchListener(new View.OnTouchListener() {
            private int startY;
            private float touchX, touchY;
            private boolean draggedVertically;
            private boolean pulledInward;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                DisplayMetrics metrics = getResources().getDisplayMetrics();
                boolean isLeft = PrefsManager.EDGE_LEFT.equals(prefs.getEdgeSide());
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startY = edgeTabParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        draggedVertically = false;
                        pulledInward = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        if (pulledInward) {
                            return true;
                        }
                        float dx = event.getRawX() - touchX;
                        float dy = event.getRawY() - touchY;
                        boolean inward = isLeft ? (dx > dp(24)) : (dx < -dp(24));
                        if (inward && Math.abs(dx) > Math.abs(dy)) {
                            pulledInward = true;
                            openFromEdgeSide(isLeft);
                            return true;
                        }
                        if (Math.abs(dy) > dp(8)) {
                            draggedVertically = true;
                        }
                        if (draggedVertically) {
                            edgeTabParams.y = clamp((int) (startY + dy), dp(32), Math.max(dp(32), metrics.heightPixels - tabH - dp(32)));
                            // Se arrastar para o outro lado da tela, troca de borda
                            if (event.getRawX() < metrics.widthPixels * 0.25f) {
                                prefs.setEdgeSide(PrefsManager.EDGE_LEFT);
                                edgeTabParams.x = 0;
                            } else if (event.getRawX() > metrics.widthPixels * 0.75f) {
                                prefs.setEdgeSide(PrefsManager.EDGE_RIGHT);
                                edgeTabParams.x = Math.max(0, metrics.widthPixels - tabW);
                            }
                            updateLayoutSafe(edgeTabView, edgeTabParams);
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (pulledInward) {
                            return true;
                        }
                        if (draggedVertically) {
                            prefs.setEdgeY(edgeTabParams.y);
                        } else {
                            // Toque simples na aba lateral também puxa/abre a nota
                            openFromEdgeSide(isLeft);
                        }
                        return true;
                }
                return false;
            }
        });

        // ===== 3. JANELA FLUTUANTE MODERNA SEM BARRA SUPERIOR =====
        windowView = inflater.inflate(R.layout.view_floating_window, null);
        windowRoot = windowView.findViewById(R.id.floatingWindowRoot);
        dragIndicator = windowView.findViewById(R.id.dragIndicator);
        dragTopZone = windowView.findViewById(R.id.floatingDragTopZone);
        dragBottomZone = windowView.findViewById(R.id.floatingDragBottomZone);
        resizeLeftEdge = windowView.findViewById(R.id.resizeLeftEdge);
        resizeRightEdge = windowView.findViewById(R.id.resizeRightEdge);
        resizeBottomEdge = windowView.findViewById(R.id.resizeBottomEdge);
        dividerSettings = windowView.findViewById(R.id.dividerSettings);
        noteBodyContainer = windowView.findViewById(R.id.noteBodyContainer);
        settingsPanel = windowView.findViewById(R.id.floatingSettingsPanel);
        colorSwatchesRow = windowView.findViewById(R.id.colorSwatchesRow);
        tvLabelColor = windowView.findViewById(R.id.tvLabelColor);
        tvSelectedColorName = windowView.findViewById(R.id.tvSelectedColorName);
        tvLabelOpacity = windowView.findViewById(R.id.tvLabelOpacity);
        tvLabelFontSize = windowView.findViewById(R.id.tvLabelFontSize);
        tvLabelHideMode = windowView.findViewById(R.id.tvLabelHideMode);
        tvLabelLanguage = windowView.findViewById(R.id.tvLabelLanguage);
        tvIndex = windowView.findViewById(R.id.tvFloatIndex);
        tvTime = windowView.findViewById(R.id.tvFloatTime);
        tvSaved = windowView.findViewById(R.id.tvFloatSaved);
        btnOp100 = windowView.findViewById(R.id.btnOp100);
        btnOp75 = windowView.findViewById(R.id.btnOp75);
        btnOp50 = windowView.findViewById(R.id.btnOp50);
        btnOp25 = windowView.findViewById(R.id.btnOp25);
        btnFontSmall = windowView.findViewById(R.id.btnFontSmall);
        btnFontMedium = windowView.findViewById(R.id.btnFontMedium);
        btnFontLarge = windowView.findViewById(R.id.btnFontLarge);
        btnModeBubble = windowView.findViewById(R.id.btnModeBubble);
        btnModeEdge = windowView.findViewById(R.id.btnModeEdge);
        btnLangPt = windowView.findViewById(R.id.btnLangPt);
        btnLangEn = windowView.findViewById(R.id.btnLangEn);
        btnLangEs = windowView.findViewById(R.id.btnLangEs);
        btnCopyText = windowView.findViewById(R.id.btnFloatCopyText);
        btnToggleTitleText = windowView.findViewById(R.id.btnToggleTitleText);
        btnNewText = windowView.findViewById(R.id.btnFloatNewText);
        etTitle = windowView.findViewById(R.id.etFloatTitle);
        etContent = windowView.findViewById(R.id.etFloatContent);
        btnMenu = windowView.findViewById(R.id.btnFloatMenu);
        btnMinimize = windowView.findViewById(R.id.btnFloatMinimize);
        btnClose = windowView.findViewById(R.id.btnFloatClose);
        btnDone = windowView.findViewById(R.id.btnFloatDone);
        btnPrev = windowView.findViewById(R.id.btnFloatPrev);
        btnNext = windowView.findViewById(R.id.btnFloatNext);
        handleResize = windowView.findViewById(R.id.handleResize);

        int wPx = clamp(dp(prefs.getWindowWidthDp()), dp(170), Math.max(dp(170), dm.widthPixels - dp(12)));
        int hPx = clamp(dp(prefs.getWindowHeightDp()), dp(140), Math.max(dp(140), dm.heightPixels - dp(80)));
        int defWinX = Math.max(dp(10), (dm.widthPixels - wPx) / 2);
        int defWinY = dp(84);

        windowParams = new WindowManager.LayoutParams(
                wPx,
                hPx,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT
        );
        windowParams.gravity = Gravity.TOP | Gravity.START;
        setSoftInputAdjustResize(windowParams);
        windowParams.x = clamp(prefs.getWindowX(defWinX), 0, Math.max(0, dm.widthPixels - wPx));
        windowParams.y = clamp(prefs.getWindowY(defWinY), dp(24), Math.max(dp(24), dm.heightPixels - hPx - dp(24)));

        // Toque fora da janela devolve foco ao app de baixo e esconde o teclado
        windowView.setOnTouchListener((v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_OUTSIDE && windowFocusable) {
                releaseKeyboardFocus();
            }
            return false;
        });

        // Arraste suave pela zona superior central e pelo rodapé
        View.OnTouchListener dragListener = new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                DisplayMetrics metrics = getResources().getDisplayMetrics();
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = windowParams.x;
                        startY = windowParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int nx = (int) (startX + (event.getRawX() - touchX));
                        int ny = (int) (startY + (event.getRawY() - touchY));
                        windowParams.x = clamp(nx, 0, Math.max(0, metrics.widthPixels - windowParams.width));
                        windowParams.y = clamp(ny, dp(24), Math.max(dp(24), metrics.heightPixels - windowParams.height - dp(24)));
                        updateLayoutSafe(windowView, windowParams);
                        return true;
                    case MotionEvent.ACTION_UP:
                        prefs.setWindowPosition(windowParams.x, windowParams.y);
                        // Atualiza lado preferido da aba lateral se encostar na borda
                        if (windowParams.x <= dp(12)) {
                            prefs.setEdgeSide(PrefsManager.EDGE_LEFT);
                        } else if (windowParams.x + windowParams.width >= metrics.widthPixels - dp(12)) {
                            prefs.setEdgeSide(PrefsManager.EDGE_RIGHT);
                        }
                        return true;
                }
                return false;
            }
        };
        dragTopZone.setOnTouchListener(dragListener);
        dragBottomZone.setOnTouchListener(dragListener);

        // Redimensionamento LIVRE: canto inferior direito + bordas esquerda, direita e inferior
        handleResize.setOnTouchListener(new FreeResizeListener(false, true, true));
        resizeRightEdge.setOnTouchListener(new FreeResizeListener(false, true, false));
        resizeBottomEdge.setOnTouchListener(new FreeResizeListener(false, false, true));
        resizeLeftEdge.setOnTouchListener(new FreeResizeListener(true, false, false));

        // Foco automático ao tocar no texto
        View.OnTouchListener focusOnTouch = (v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_DOWN && !windowFocusable) {
                setWindowFocusable(true);
                v.post(() -> {
                    v.requestFocus();
                    InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(v, InputMethodManager.SHOW_IMPLICIT);
                    }
                });
            }
            return false;
        };
        etTitle.setOnTouchListener(focusOnTouch);
        etContent.setOnTouchListener(focusOnTouch);

        // Botão Voltar libera foco ou fecha painel de configuração
        View.OnKeyListener backKeyListener = (v, keyCode, event) -> {
            if (keyCode == KeyEvent.KEYCODE_BACK && event.getAction() == KeyEvent.ACTION_UP && windowFocusable) {
                if (isSettingsOpen) {
                    showSettingsPanel(false);
                } else {
                    releaseKeyboardFocus();
                }
                return true;
            }
            return false;
        };
        etTitle.setOnKeyListener(backKeyListener);
        etContent.setOnKeyListener(backKeyListener);

        TextWatcher watcher = new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {}

            @Override
            public void afterTextChanged(Editable s) {
                if (suppressTextWatcher) {
                    return;
                }
                hasPendingSave = true;
                tvSaved.setText(localizedContext().getString(R.string.saving));
                handler.removeCallbacks(autoSaveRunnable);
                handler.postDelayed(autoSaveRunnable, 350);
            }
        };
        etTitle.addTextChangedListener(watcher);
        etContent.addTextChangedListener(watcher);

        // Controles de canto
        btnMenu.setOnClickListener(v -> showSettingsPanel(!isSettingsOpen));
        btnMinimize.setOnClickListener(v -> collapseFloatingNote());
        btnClose.setOnClickListener(v -> stopSelfCleanly());
        btnDone.setOnClickListener(v -> releaseKeyboardFocus());

        // Opacidade: 100%, 75%, 50%, 25%
        btnOp100.setOnClickListener(v -> selectOpacity(100));
        btnOp75.setOnClickListener(v -> selectOpacity(75));
        btnOp50.setOnClickListener(v -> selectOpacity(50));
        btnOp25.setOnClickListener(v -> selectOpacity(25));

        // Fonte: Pequena (13), Média (16), Grande (20)
        btnFontSmall.setOnClickListener(v -> selectFontSize(13));
        btnFontMedium.setOnClickListener(v -> selectFontSize(16));
        btnFontLarge.setOnClickListener(v -> selectFontSize(20));

        // Modo recolhido: Bolha ou Aba Lateral
        btnModeBubble.setOnClickListener(v -> {
            prefs.setCollapseMode(PrefsManager.COLLAPSE_BUBBLE);
            applyWindowThemeAndOpacity();
            updateNotification();
        });
        btnModeEdge.setOnClickListener(v -> {
            prefs.setCollapseMode(PrefsManager.COLLAPSE_EDGE);
            applyWindowThemeAndOpacity();
            updateNotification();
        });

        // Idioma: PT / EN / ES
        btnLangPt.setOnClickListener(v -> selectLanguage(LocaleHelper.LANG_PT));
        btnLangEn.setOnClickListener(v -> selectLanguage(LocaleHelper.LANG_EN));
        btnLangEs.setOnClickListener(v -> selectLanguage(LocaleHelper.LANG_ES));

        // Navegação e ações dentro dos 3 pontos
        btnPrev.setOnClickListener(v -> cycleNote(-1));
        btnNext.setOnClickListener(v -> cycleNote(1));
        btnCopyText.setOnClickListener(v -> {
            copyCurrentNote();
            showSettingsPanel(false);
        });
        btnToggleTitleText.setOnClickListener(v -> {
            forceShowTitle = !forceShowTitle;
            updateTitleVisibility();
            showSettingsPanel(false);
            if (forceShowTitle && etTitle.getVisibility() == View.VISIBLE) {
                setWindowFocusable(true);
                etTitle.post(() -> {
                    etTitle.requestFocus();
                    InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(etTitle, InputMethodManager.SHOW_IMPLICIT);
                    }
                });
            }
        });
        btnNewText.setOnClickListener(v -> createNewFloatingNote());

        updateCornerActionVisibility();
        applyLocalizedStrings();
        applyWindowThemeAndOpacity();
    }

    /**
     * Listener reutilizável para redimensionamento livre por qualquer borda ou canto.
     */
    private class FreeResizeListener implements View.OnTouchListener {
        private final boolean resizeLeft;
        private final boolean resizeRight;
        private final boolean resizeBottom;

        private int startX, startW, startH;
        private float touchX, touchY;

        FreeResizeListener(boolean resizeLeft, boolean resizeRight, boolean resizeBottom) {
            this.resizeLeft = resizeLeft;
            this.resizeRight = resizeRight;
            this.resizeBottom = resizeBottom;
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouch(View v, MotionEvent event) {
            DisplayMetrics metrics = getResources().getDisplayMetrics();
            int minW = dp(170);
            int minH = dp(140);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    startX = windowParams.x;
                    startW = windowParams.width;
                    startH = windowParams.height;
                    touchX = event.getRawX();
                    touchY = event.getRawY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = event.getRawX() - touchX;
                    float dy = event.getRawY() - touchY;
                    if (resizeLeft) {
                        int rightEdge = startX + startW;
                        int newX = clamp((int) (startX + dx), 0, rightEdge - minW);
                        windowParams.x = newX;
                        windowParams.width = rightEdge - newX;
                    } else if (resizeRight) {
                        int maxW = Math.max(minW, metrics.widthPixels - windowParams.x - dp(6));
                        windowParams.width = clamp((int) (startW + dx), minW, maxW);
                    }
                    if (resizeBottom) {
                        int maxH = Math.max(minH, metrics.heightPixels - windowParams.y - dp(24));
                        windowParams.height = clamp((int) (startH + dy), minH, maxH);
                    }
                    updateLayoutSafe(windowView, windowParams);
                    return true;
                case MotionEvent.ACTION_UP:
                    int wDp = Math.round(windowParams.width / metrics.density);
                    int hDp = Math.round(windowParams.height / metrics.density);
                    prefs.setWindowPosition(windowParams.x, windowParams.y);
                    prefs.setWindowSizeDp(wDp, hDp);
                    return true;
            }
            return false;
        }
    }

    private void openFromEdgeSide(boolean fromLeft) {
        DisplayMetrics metrics = getResources().getDisplayMetrics();
        if (windowParams != null) {
            windowParams.x = fromLeft
                    ? dp(8)
                    : Math.max(0, metrics.widthPixels - windowParams.width - dp(8));
            windowParams.y = clamp(edgeTabParams != null ? edgeTabParams.y : windowParams.y,
                    dp(24), Math.max(dp(24), metrics.heightPixels - windowParams.height - dp(24)));
            prefs.setWindowPosition(windowParams.x, windowParams.y);
        }
        reloadActiveNote(true);
        showSettingsPanel(false);
        showExpandedWindow();
    }

    private void collapseFloatingNote() {
        isSettingsOpen = false;
        releaseKeyboardFocus();
        removeViewSafe(windowView);
        isExpanded = false;

        if (PrefsManager.COLLAPSE_BUBBLE.equals(prefs.getCollapseMode())) {
            removeViewSafe(edgeTabView);
            if (bubbleView != null && bubbleView.getParent() == null) {
                try {
                    windowManager.addView(bubbleView, bubbleParams);
                } catch (Exception ignored) {}
            }
        } else {
            removeViewSafe(bubbleView);
            if (edgeTabView != null && edgeTabView.getParent() == null) {
                DisplayMetrics dm = getResources().getDisplayMetrics();
                edgeTabParams.x = PrefsManager.EDGE_LEFT.equals(prefs.getEdgeSide())
                        ? 0
                        : Math.max(0, dm.widthPixels - edgeTabParams.width);
                try {
                    windowManager.addView(edgeTabView, edgeTabParams);
                } catch (Exception ignored) {}
            }
        }

        applyWindowThemeAndOpacity();
        updateBubbleDot();
        updateNotification();
    }

    private void showExpandedWindow() {
        removeViewSafe(bubbleView);
        removeViewSafe(edgeTabView);
        if (windowView != null && windowView.getParent() == null) {
            try {
                windowManager.addView(windowView, windowParams);
            } catch (Exception ignored) {}
        }
        isExpanded = true;
        updateCornerActionVisibility();
        applyLocalizedStrings();
        applyWindowThemeAndOpacity();
        updateNoteIndexText();
        updateNotification();
        broadcastServiceState(true);
    }

    private void showSettingsPanel(boolean open) {
        isSettingsOpen = open;
        if (noteBodyContainer == null || settingsPanel == null) {
            return;
        }
        if (open) {
            releaseKeyboardFocus();
            noteBodyContainer.setVisibility(View.GONE);
            dragBottomZone.setVisibility(View.GONE);
            resizeLeftEdge.setVisibility(View.GONE);
            resizeRightEdge.setVisibility(View.GONE);
            resizeBottomEdge.setVisibility(View.GONE);
            settingsPanel.setVisibility(View.VISIBLE);
        } else {
            settingsPanel.setVisibility(View.GONE);
            noteBodyContainer.setVisibility(View.VISIBLE);
            dragBottomZone.setVisibility(View.VISIBLE);
            resizeLeftEdge.setVisibility(View.VISIBLE);
            resizeRightEdge.setVisibility(View.VISIBLE);
            resizeBottomEdge.setVisibility(View.VISIBLE);
        }
        updateCornerActionVisibility();
        applyWindowThemeAndOpacity();
    }

    private void updateCornerActionVisibility() {
        if (btnDone == null || handleResize == null) {
            return;
        }
        if (isSettingsOpen) {
            btnDone.setVisibility(View.GONE);
            handleResize.setVisibility(View.GONE);
        } else if (windowFocusable) {
            btnDone.setVisibility(View.VISIBLE);
            handleResize.setVisibility(View.GONE);
        } else {
            btnDone.setVisibility(View.GONE);
            handleResize.setVisibility(View.VISIBLE);
        }
    }

    private void updateTitleVisibility() {
        if (etTitle == null) {
            return;
        }
        boolean hasTitle = activeNote != null && activeNote.title != null && !activeNote.title.trim().isEmpty();
        boolean show = forceShowTitle || hasTitle;
        etTitle.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    private void selectOpacity(int percent) {
        prefs.setOpacityPercent(percent);
        applyWindowThemeAndOpacity();
    }

    private void selectFontSize(int sp) {
        prefs.setFontSizeSp(sp);
        applyWindowThemeAndOpacity();
    }

    private void selectLanguage(String langCode) {
        prefs.setLanguageCode(langCode);
        applyLocalizedStrings();
        applyWindowThemeAndOpacity();
        updateNotification();
        Intent b = new Intent(BROADCAST_LANGUAGE_CHANGED);
        b.setPackage(getPackageName());
        sendBroadcast(b, PERM_INTERNAL_BROADCAST);
    }

    private void applyLocalizedStrings() {
        if (windowRoot == null) {
            return;
        }
        Context lc = localizedContext();
        etTitle.setHint(lc.getString(R.string.title_hint));
        etContent.setHint(lc.getString(R.string.content_hint));
        tvLabelColor.setText(lc.getString(R.string.label_color));
        tvLabelOpacity.setText(lc.getString(R.string.label_opacity));
        tvLabelFontSize.setText(lc.getString(R.string.label_font_size));
        btnFontSmall.setText(lc.getString(R.string.font_small));
        btnFontMedium.setText(lc.getString(R.string.font_medium));
        btnFontLarge.setText(lc.getString(R.string.font_large));
        tvLabelHideMode.setText(lc.getString(R.string.label_hide_mode));
        btnModeBubble.setText(lc.getString(R.string.mode_bubble));
        btnModeEdge.setText(lc.getString(R.string.mode_edge));
        tvLabelLanguage.setText(lc.getString(R.string.btn_language));
        btnCopyText.setText(lc.getString(R.string.btn_copy));
        btnToggleTitleText.setText(lc.getString(R.string.btn_title));
        btnNewText.setText(lc.getString(R.string.btn_new_plus));
        tvSaved.setText(lc.getString(hasPendingSave ? R.string.saving : R.string.saved_local));
        if (activeNote != null) {
            tvTime.setText(FormatUtil.shortDateTime(lc, activeNote.updatedAt));
        }
    }

    private void buildColorSwatches(FloatingTheme activeTheme) {
        if (colorSwatchesRow == null) {
            return;
        }
        Context lc = localizedContext();
        colorSwatchesRow.removeAllViews();
        int size = dp(22);
        int gap = dp(7);
        for (int i = 0; i < FloatingTheme.ALL.length; i++) {
            final FloatingTheme theme = FloatingTheme.ALL[i];
            boolean selected = theme.id == activeTheme.id;

            View swatch = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size);
            if (i > 0) {
                lp.setMarginStart(gap);
            }
            swatch.setLayoutParams(lp);
            swatch.setContentDescription(theme.getName(lc));

            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(theme.bgColor);
            if (selected) {
                circle.setStroke(dp(2), activeTheme.fgColor);
            } else {
                circle.setStroke(dp(1), FloatingTheme.withAlpha(activeTheme.fgColor, 65));
            }
            swatch.setBackground(circle);
            swatch.setOnClickListener(v -> {
                prefs.setThemeId(theme.id);
                applyWindowThemeAndOpacity();
            });
            colorSwatchesRow.addView(swatch);
        }
    }

    private void stylePill(TextView tv, boolean selected, FloatingTheme theme) {
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(8));
        if (selected) {
            bg.setColor(theme.fgColor);
            tv.setTextColor(theme.bgColor);
        } else {
            bg.setColor(Color.TRANSPARENT);
            bg.setStroke(dp(1), FloatingTheme.withAlpha(theme.fgColor, 65));
            tv.setTextColor(FloatingTheme.withAlpha(theme.fgColor, 205));
        }
        tv.setBackground(bg);
    }

    private void releaseKeyboardFocus() {
        hideKeyboard();
        setWindowFocusable(false);
        saveCurrentNote();
    }

    private void setWindowFocusable(boolean focusable) {
        if (windowParams == null || windowFocusable == focusable) {
            return;
        }
        windowFocusable = focusable;
        if (focusable) {
            windowParams.flags &= ~WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        } else {
            windowParams.flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        }
        updateLayoutSafe(windowView, windowParams);
        updateCornerActionVisibility();
    }

    private void hideKeyboard() {
        InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null && windowView != null) {
            imm.hideSoftInputFromWindow(windowView.getWindowToken(), 0);
        }
    }

    private void applyWindowThemeAndOpacity() {
        if (windowRoot == null) {
            return;
        }
        Context lc = localizedContext();
        FloatingTheme theme = FloatingTheme.byId(prefs.getThemeId());
        int opacity = prefs.getOpacityPercent();
        int fontSize = prefs.getFontSizeSp();
        int bgAlpha = Math.round(opacity * 2.55f);
        int effectiveBgAlpha = isSettingsOpen ? Math.max(232, bgAlpha) : bgAlpha;
        int borderAlpha = Math.max(85, bgAlpha);

        GradientDrawable winBg = new GradientDrawable();
        winBg.setCornerRadius(dp(18));
        winBg.setColor(FloatingTheme.withAlpha(theme.bgColor, effectiveBgAlpha));
        winBg.setStroke(dp(1), FloatingTheme.withAlpha(theme.borderColor, borderAlpha));
        windowRoot.setBackground(winBg);
        windowRoot.setAlpha(1f);

        // Bolha minimizada acompanha a cor suave
        if (bubbleView != null) {
            int bubbleAlpha = Math.max(165, bgAlpha);
            GradientDrawable bubBg = new GradientDrawable();
            bubBg.setShape(GradientDrawable.OVAL);
            bubBg.setColor(FloatingTheme.withAlpha(theme.bgColor, bubbleAlpha));
            bubBg.setStroke(dp(2), FloatingTheme.withAlpha(theme.fgColor, 220));
            bubbleView.setBackground(bubBg);
            bubbleView.setAlpha(1f);
            if (ivBubbleIcon != null) {
                ivBubbleIcon.setColorFilter(theme.fgColor);
            }
            if (bubbleDot != null) {
                GradientDrawable dotBg = new GradientDrawable();
                dotBg.setShape(GradientDrawable.OVAL);
                dotBg.setColor(theme.fgColor);
                bubbleDot.setBackground(dotBg);
            }
        }

        // Aba lateral acompanha a cor suave com contraste discreto
        if (edgeTabPill != null) {
            GradientDrawable pillBg = new GradientDrawable();
            pillBg.setCornerRadius(dp(3));
            pillBg.setColor(FloatingTheme.withAlpha(theme.fgColor, 180));
            pillBg.setStroke(dp(1), FloatingTheme.withAlpha(theme.bgColor, 140));
            edgeTabPill.setBackground(pillBg);
        }

        int fg = theme.fgColor;
        int fg75 = FloatingTheme.withAlpha(fg, 196);
        int fg50 = FloatingTheme.withAlpha(fg, 130);

        GradientDrawable pillDrag = new GradientDrawable();
        pillDrag.setCornerRadius(dp(2));
        pillDrag.setColor(FloatingTheme.withAlpha(fg, isSettingsOpen ? 60 : 52));
        dragIndicator.setBackground(pillDrag);

        dividerSettings.setBackgroundColor(FloatingTheme.withAlpha(fg, 36));

        etTitle.setTextColor(fg);
        etTitle.setHintTextColor(fg50);
        etContent.setTextColor(fg);
        etContent.setHintTextColor(fg50);
        etContent.setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSize);

        tvIndex.setTextColor(fg75);
        tvTime.setTextColor(fg50);
        tvSaved.setTextColor(fg50);
        tvLabelColor.setTextColor(fg75);
        tvSelectedColorName.setTextColor(fg50);
        tvSelectedColorName.setText(theme.getName(lc));
        tvLabelOpacity.setTextColor(fg75);
        tvLabelFontSize.setTextColor(fg75);
        tvLabelHideMode.setTextColor(fg75);
        tvLabelLanguage.setTextColor(fg75);

        btnMenu.setColorFilter(isSettingsOpen ? fg : fg75);
        btnMinimize.setColorFilter(fg75);
        btnClose.setColorFilter(fg75);
        btnDone.setColorFilter(fg);
        btnPrev.setColorFilter(fg);
        btnNext.setColorFilter(fg);
        handleResize.setColorFilter(fg50);

        buildColorSwatches(theme);
        stylePill(btnOp100, opacity == 100, theme);
        stylePill(btnOp75, opacity == 75, theme);
        stylePill(btnOp50, opacity == 50, theme);
        stylePill(btnOp25, opacity == 25, theme);

        stylePill(btnFontSmall, fontSize == 13, theme);
        stylePill(btnFontMedium, fontSize == 16, theme);
        stylePill(btnFontLarge, fontSize == 20, theme);

        boolean isEdge = PrefsManager.COLLAPSE_EDGE.equals(prefs.getCollapseMode());
        stylePill(btnModeBubble, !isEdge, theme);
        stylePill(btnModeEdge, isEdge, theme);

        String lang = LocaleHelper.resolveLocale(this).getLanguage();
        stylePill(btnLangPt, "pt".equals(lang), theme);
        stylePill(btnLangEn, "en".equals(lang), theme);
        stylePill(btnLangEs, "es".equals(lang), theme);

        stylePill(btnCopyText, false, theme);
        stylePill(btnToggleTitleText, forceShowTitle, theme);
        stylePill(btnNewText, true, theme);
    }

    private void reloadActiveNote(boolean forceEnsureExists) {
        List<Note> all = db.getAllNotes(null, false);
        Note found = null;
        if (activeNoteId > 0) {
            for (Note n : all) {
                if (n.id == activeNoteId) {
                    found = n;
                    break;
                }
            }
        }
        if (found == null && !all.isEmpty()) {
            found = all.get(0);
            activeNoteId = found.id;
            prefs.setActiveNoteId(activeNoteId);
        }
        if (found == null && forceEnsureExists) {
            long newId = db.insertNote("", "", false);
            activeNoteId = newId;
            prefs.setActiveNoteId(newId);
            found = db.getNoteById(newId);
        }
        if (found == null) {
            activeNoteId = -1L;
            prefs.setActiveNoteId(-1L);
        }
        activeNote = found;
        suppressTextWatcher = true;
        Context lc = localizedContext();
        if (etTitle != null && etContent != null) {
            if (activeNote != null) {
                etTitle.setText(activeNote.title);
                etContent.setText(activeNote.content);
                etContent.setSelection(etContent.getText().length());
                tvTime.setText(FormatUtil.shortDateTime(lc, activeNote.updatedAt));
            } else {
                etTitle.setText("");
                etContent.setText("");
                tvTime.setText(FormatUtil.shortDateTime(lc, System.currentTimeMillis()));
            }
            tvSaved.setText(lc.getString(R.string.saved_local));
        }
        updateTitleVisibility();
        hasPendingSave = false;
        suppressTextWatcher = false;
        updateNoteIndexText();
        updateBubbleDot();
        updateNotification();
    }

    private void createNewFloatingNote() {
        saveCurrentNote();
        long newId = db.insertNote("", "", false);
        activeNoteId = newId;
        prefs.setActiveNoteId(newId);
        forceShowTitle = false;
        reloadActiveNote(false);
        showSettingsPanel(false);
        showExpandedWindow();
        broadcastNotesUpdated(newId);
        setWindowFocusable(true);
        if (etContent != null) {
            etContent.post(() -> {
                etContent.requestFocus();
                InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(etContent, InputMethodManager.SHOW_IMPLICIT);
                }
            });
        }
    }

    private void cycleNote(int delta) {
        saveCurrentNote();
        List<Note> all = db.getAllNotes(null, false);
        if (all.isEmpty()) {
            return;
        }
        int idx = 0;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id == activeNoteId) {
                idx = i;
                break;
            }
        }
        int nextIdx = (idx + delta + all.size()) % all.size();
        activeNoteId = all.get(nextIdx).id;
        prefs.setActiveNoteId(activeNoteId);
        forceShowTitle = false;
        reloadActiveNote(false);
        broadcastServiceState(true);
    }

    private void saveCurrentNote() {
        if (!hasPendingSave || etTitle == null || etContent == null) {
            return;
        }
        String title = etTitle.getText().toString();
        String content = etContent.getText().toString();
        if (activeNoteId <= 0) {
            if (title.trim().isEmpty() && content.trim().isEmpty()) {
                hasPendingSave = false;
                return;
            }
            activeNoteId = db.insertNote(title, content, false);
            prefs.setActiveNoteId(activeNoteId);
        } else {
            boolean updated = db.updateNote(activeNoteId, title, content);
            if (!updated) {
                activeNoteId = db.insertNote(title, content, false);
                prefs.setActiveNoteId(activeNoteId);
            }
        }
        activeNote = db.getNoteById(activeNoteId);
        hasPendingSave = false;
        Context lc = localizedContext();
        if (tvSaved != null) {
            tvSaved.setText(lc.getString(R.string.saved_local));
        }
        if (tvTime != null && activeNote != null) {
            tvTime.setText(FormatUtil.shortDateTime(lc, activeNote.updatedAt));
        }
        NotificationHelper.refreshPinnedNotificationIfMatches(this, activeNoteId);
        updateBubbleDot();
        updateNotification();
        broadcastNotesUpdated(activeNoteId);
    }

    private void copyCurrentNote() {
        if (etTitle == null || etContent == null) {
            return;
        }
        Note temp = new Note(activeNoteId, etTitle.getText().toString(), etContent.getText().toString(), false, 0, 0);
        String text = temp.getFullText();
        if (text.isEmpty()) {
            return;
        }
        Context lc = localizedContext();
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            ClipData clip = ClipData.newPlainText(lc.getString(R.string.app_name), text);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                PersistableBundle extras = new PersistableBundle();
                extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
                clip.getDescription().setExtras(extras);
            }
            cm.setPrimaryClip(clip);
            Toast.makeText(lc, R.string.copied, Toast.LENGTH_SHORT).show();
        }
    }

    private void updateNoteIndexText() {
        if (tvIndex == null) {
            return;
        }
        List<Note> all = db.getAllNotes(null, false);
        if (all.isEmpty()) {
            tvIndex.setText("0/0");
            return;
        }
        int idx = 1;
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id == activeNoteId) {
                idx = i + 1;
                break;
            }
        }
        tvIndex.setText(idx + "/" + all.size());
    }

    private void updateBubbleDot() {
        if (bubbleDot == null) {
            return;
        }
        boolean hasText = activeNote != null && !activeNote.getFullText().isEmpty();
        bubbleDot.setVisibility(hasText ? View.VISIBLE : View.GONE);
    }

    private void broadcastNotesUpdated(long noteId) {
        Intent b = new Intent(BROADCAST_NOTES_UPDATED);
        b.setPackage(getPackageName());
        b.putExtra(EXTRA_NOTE_ID, noteId);
        sendBroadcast(b, PERM_INTERNAL_BROADCAST);
    }

    private void broadcastServiceState(boolean running) {
        Intent b = new Intent(BROADCAST_SERVICE_STATE);
        b.setPackage(getPackageName());
        b.putExtra("running", running);
        sendBroadcast(b, PERM_INTERNAL_BROADCAST);
    }

    private void updateLayoutSafe(View v, WindowManager.LayoutParams lp) {
        if (v != null && v.getParent() != null) {
            try {
                windowManager.updateViewLayout(v, lp);
            } catch (Exception ignored) {}
        }
    }

    private void removeViewSafe(View v) {
        if (v != null && v.getParent() != null) {
            try {
                windowManager.removeView(v);
            } catch (Exception ignored) {}
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerInternalReceiver(BroadcastReceiver receiver, IntentFilter filter) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(receiver, filter, PERM_INTERNAL_BROADCAST, null, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(receiver, filter, PERM_INTERNAL_BROADCAST, null);
        }
    }

    @SuppressWarnings("deprecation")
    private static void setSoftInputAdjustResize(WindowManager.LayoutParams params) {
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE;
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    private static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }
}
