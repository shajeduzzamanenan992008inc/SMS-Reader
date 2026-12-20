package com.omega.nexora;

import android.Manifest;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.SwitchCompat;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

public class MainActivity extends AppCompatActivity {

    private static final String STATE_PAGE = "selected_page";

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final AtomicBoolean syncing = new AtomicBoolean(false);
    private int tick = 0;
    private int selectedPage = 0;
    private boolean chainBattery = false;
    private String lastListSig = "";
    private String lastProjSig = "";
    private int strikes = 0;
    private boolean tampered = false;
    private boolean shuttingDown = false;
    private SmsAdapter adapter;
    private ObjectAnimator beaconAnim;
    private ObjectAnimator syncSpinAnim;
    private ValueAnimator heroPulseAnim;
    private ValueAnimator loginCardPulseAnim;
    private boolean wasOnline = false;

    // views
    private CosmicBackgroundView cosmicBackground;
    private NexoraFooterSvgView footerSvgView;
    private View root, loginRoot, mainRoot, pageHome, pageSms, pageSettings, dotStatus;
    private View heroCard, ivSyncIcon;
    private View splashOverlay, splashEmblem, footerContainer, shutdownOverlay, shutdownEmblem;
    private View emptyStateContainer, ivLoginLogo;
    private ProgressBar startupProgress, shutdownProgress;
    private BrandFooterView brandLogin, brandMain;
    private BottomNavigationView bottomNav;
    private TextView tvGreeting, tvStatus, tvError, tvToday, tvUnused, tvUsed, tvTaka, tvPending, tvLastSync;
    private TextView tvDbTotal, tvDbPending, tvDbSynced, tvDbBlocked, tvWorkerState;
    private TextView tvDbBreakdown, tvDbProviders, tvDbStorage, tvActiveIdentity;
    private TextView tvLangLogin, tvLangHome, tvLangSms, tvAuthLogin;
    private RingView ring;
    private BarChartView chart;
    private EditText etSearch;
    private ChipGroup chipGroup;
    private TextView tvCount, tvEmpty, tvBulkSelected;
    private View bulkActionBar;
    private RecyclerView rvSms;
    private LinearLayout projectList;
    private TextView stSms, stBattery, stNotif, tvAbout, tvLanguageValue, tvThemeValue, tvSmsScopeValue;
    private TextView tvCloudAuthSub, tvCloudAuthStatus;
    private SwitchCompat swKeepAlive, swReducedMotion;
    private final DashboardFilter dashboardFilter = new DashboardFilter();

    private final CompoundButton.OnCheckedChangeListener keepListener = new CompoundButton.OnCheckedChangeListener() {
        @Override
        public void onCheckedChanged(CompoundButton b, boolean on) {
            if (on && PrivacyDisclosures.needsDisclosure(MainActivity.this, Prefs.DISCLOSURE_BACKGROUND)) {
                b.setOnCheckedChangeListener(null);
                b.setChecked(false);
                b.setOnCheckedChangeListener(keepListener);
                PrivacyDisclosures.showBackgroundDisclosure(MainActivity.this, () -> {
                    b.setOnCheckedChangeListener(null);
                    b.setChecked(true);
                    b.setOnCheckedChangeListener(keepListener);
                    Prefs.setKeepAlive(MainActivity.this, true);
                    if (Projects.hasAny(MainActivity.this)) KeepAliveService.start(MainActivity.this);
                });
                return;
            }
            Prefs.setKeepAlive(MainActivity.this, on);
            if (on && Projects.hasAny(MainActivity.this)) KeepAliveService.start(MainActivity.this);
            else KeepAliveService.stop(MainActivity.this);
        }
    };

    private final CompoundButton.OnCheckedChangeListener reducedMotionListener = new CompoundButton.OnCheckedChangeListener() {
        @Override
        public void onCheckedChanged(CompoundButton b, boolean on) {
            Prefs.setReducedMotion(MainActivity.this, on);
            if (cosmicBackground != null) cosmicBackground.syncAnimationState();
            if (footerSvgView != null) footerSvgView.syncAnimationState();
            syncAmbientVisuals();
        }
    };

    private final ActivityResultLauncher<String[]> permLauncher = registerForActivityResult(
            new ActivityResultContracts.RequestMultiplePermissions(), result -> {
                if (!hasSms() && !shouldShowRequestPermissionRationale(Manifest.permission.RECEIVE_SMS)) {
                    Toast.makeText(this, R.string.toast_grant_sms_in_settings, Toast.LENGTH_LONG).show();
                    openAppSettings();
                } else if (chainBattery && !batteryOk()) {
                    requestBattery();
                }
                chainBattery = false;
                renderAll();
            });

    private final Runnable loop = new Runnable() {
        @Override
        public void run() {
            guard();
            if (tampered) return;
            if (Projects.hasAny(MainActivity.this)) {
                renderAll();
                tick++;
                if (tick % 7 == 0) syncAsync(false);
            }
            handler.postDelayed(this, 3000);
        }
    };

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(LocaleManager.wrap(newBase));
    }

    // =====================================================================
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeManager.apply(this);
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            selectedPage = savedInstanceState.getInt(STATE_PAGE, 0);
        }
        setContentView(R.layout.activity_main);
        Api.initAuthContext(this);
        ThemeManager.configureSystemBars(this);
        Brand.validateReleaseCertOrThrow(this);
        if (!Brand.valid(this)) { tamper(); return; }

        root = findViewById(R.id.root);
        cosmicBackground = findViewById(R.id.cosmicBackground);
        footerSvgView = findViewById(R.id.footerSvgView);
        brandLogin = findViewById(R.id.brandLogin);
        brandMain = findViewById(R.id.brandMain);
        loginRoot = findViewById(R.id.loginRoot);
        mainRoot = findViewById(R.id.mainRoot);
        pageHome = findViewById(R.id.pageHome);
        pageSms = findViewById(R.id.pageSms);
        pageSettings = findViewById(R.id.pageSettings);
        bottomNav = findViewById(R.id.bottomNav);
        splashOverlay = findViewById(R.id.splashOverlay);
        splashEmblem = findViewById(R.id.splashEmblem);
        startupProgress = findViewById(R.id.startupProgress);
        footerContainer = findViewById(R.id.footerContainer);
        shutdownOverlay = findViewById(R.id.shutdownOverlay);
        shutdownEmblem = findViewById(R.id.shutdownEmblem);
        shutdownProgress = findViewById(R.id.shutdownProgress);
        ivLoginLogo = findViewById(R.id.ivLoginLogo);

        heroCard = findViewById(R.id.heroCard);
        ivSyncIcon = findViewById(R.id.ivSyncIcon);
        tvGreeting = findViewById(R.id.tvGreeting);
        dotStatus = findViewById(R.id.dotStatus);
        tvStatus = findViewById(R.id.tvStatus);
        tvError = findViewById(R.id.tvError);
        tvToday = findViewById(R.id.tvToday);
        ring = findViewById(R.id.ring);
        tvUnused = findViewById(R.id.tvUnused);
        tvUsed = findViewById(R.id.tvUsed);
        chart = findViewById(R.id.chart);
        tvTaka = findViewById(R.id.tvTaka);
        tvPending = findViewById(R.id.tvPending);
        tvLastSync = findViewById(R.id.tvLastSync);
        tvDbTotal = findViewById(R.id.tvDbTotal);
        tvDbPending = findViewById(R.id.tvDbPending);
        tvDbSynced = findViewById(R.id.tvDbSynced);
        tvDbBlocked = findViewById(R.id.tvDbBlocked);
        tvDbBreakdown = findViewById(R.id.tvDbBreakdown);
        tvDbProviders = findViewById(R.id.tvDbProviders);
        tvDbStorage = findViewById(R.id.tvDbStorage);
        tvActiveIdentity = findViewById(R.id.tvActiveIdentity);
        tvWorkerState = findViewById(R.id.tvWorkerState);
        tvLangLogin = findViewById(R.id.tvLangLogin);
        tvAuthLogin = findViewById(R.id.tvAuthLogin);
        tvLangHome = findViewById(R.id.tvLangHome);
        tvLangSms = findViewById(R.id.tvLangSms);

        etSearch = findViewById(R.id.etSearch);
        chipGroup = findViewById(R.id.chipGroup);
        tvCount = findViewById(R.id.tvCount);
        bulkActionBar = findViewById(R.id.bulkActionBar);
        tvBulkSelected = findViewById(R.id.tvBulkSelected);
        rvSms = findViewById(R.id.rvSms);
        tvEmpty = findViewById(R.id.tvEmpty);
        emptyStateContainer = findViewById(R.id.emptyStateContainer);

        projectList = findViewById(R.id.projectList);
        tvCloudAuthSub = findViewById(R.id.tvCloudAuthSub);
        tvCloudAuthStatus = findViewById(R.id.tvCloudAuthStatus);
        tvThemeValue = findViewById(R.id.tvThemeValue);
        tvLanguageValue = findViewById(R.id.tvLanguageValue);
        stSms = findViewById(R.id.stSms);
        tvSmsScopeValue = findViewById(R.id.tvSmsScopeValue);
        stBattery = findViewById(R.id.stBattery);
        stNotif = findViewById(R.id.stNotif);
        swKeepAlive = findViewById(R.id.swKeepAlive);
        swReducedMotion = findViewById(R.id.swReducedMotion);
        tvAbout = findViewById(R.id.tvAbout);

        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(b.left, b.top, b.right, b.bottom);
            return insets;
        });

        adapter = new SmsAdapter(this::showDetails);
        adapter.setOnSelectionChanged(this::updateBulkSelectionUi);
        rvSms.setLayoutManager(new LinearLayoutManager(this));
        rvSms.setAdapter(adapter);

        bottomNav.setOnItemSelectedListener(item -> {
            int id = item.getItemId();
            if (id == R.id.nav_home) showPage(0, true);
            else if (id == R.id.nav_sms) showPage(1, true);
            else if (id == R.id.nav_settings) showPage(2, true);
            return true;
        });

        View btnAddFirst = findViewById(R.id.btnAddFirst);
        View btnSync = findViewById(R.id.btnSync);
        View btnAuthLogin = findViewById(R.id.btnAuthLogin);
        View btnLangLogin = findViewById(R.id.btnLangLogin);
        View btnLangHome = findViewById(R.id.btnLangHome);
        View btnLangSms = findViewById(R.id.btnLangSms);
        View rowCloudAuth = findViewById(R.id.rowCloudAuth);
        View rowLanguage = findViewById(R.id.rowLanguage);
        View btnTxFilter = findViewById(R.id.btnTxFilter);
        View btnAddManual = findViewById(R.id.btnAddManual);
        View btnRetryFailed = findViewById(R.id.btnRetryFailed);
        View btnSafeCleanup = findViewById(R.id.btnSafeCleanup);
        View btnBulkSelect = findViewById(R.id.btnBulkSelect);
        View btnBulkSelectAll = findViewById(R.id.btnBulkSelectAll);
        View btnBulkDelete = findViewById(R.id.btnBulkDelete);
        View btnBulkCancel = findViewById(R.id.btnBulkCancel);

        if (btnTxFilter != null) {
            btnTxFilter.setOnClickListener(v -> DashboardDialogs.showFilterDialog(this, dashboardFilter, () -> {
                lastListSig = "";
                renderList();
            }));
        }
        if (btnAddManual != null) {
            btnAddManual.setOnClickListener(v -> DashboardDialogs.showManualPaymentDialog(this, () -> {
                lastListSig = "";
                renderAll();
                syncAsync(false);
            }));
        }
        if (btnRetryFailed != null) {
            btnRetryFailed.setOnClickListener(v -> handleRetryFailedAction());
        }
        if (btnSafeCleanup != null) {
            btnSafeCleanup.setOnClickListener(v -> confirmSafeCleanup());
        }
        if (btnBulkSelect != null) {
            btnBulkSelect.setOnClickListener(v -> {
                adapter.setSelectionMode(!adapter.isSelectionMode());
                updateBulkSelectionUi(adapter.selectedCount());
            });
        }
        if (btnBulkSelectAll != null) btnBulkSelectAll.setOnClickListener(v -> adapter.selectAllVisible());
        if (btnBulkCancel != null) btnBulkCancel.setOnClickListener(v -> adapter.setSelectionMode(false));
        if (btnBulkDelete != null) {
            btnBulkDelete.setOnClickListener(v -> DashboardDialogs.showDeleteRecordsDialog(
                    this, adapter.selectedItems(), () -> {
                        adapter.setSelectionMode(false);
                        lastListSig = "";
                        renderAll();
                    }));
        }

        btnAddFirst.setOnClickListener(v -> showProjectDialog(null));
        findViewById(R.id.btnAddProject).setOnClickListener(v -> showProjectDialog(null));
        btnSync.setOnClickListener(v -> syncAsync(true));
        findViewById(R.id.btnSyncNow).setOnClickListener(v -> syncAsync(true));
        findViewById(R.id.btnClear).setOnClickListener(v -> confirmClear());
        findViewById(R.id.btnAllPerm).setOnClickListener(v -> requestAllPermissions());
        View rowTheme = findViewById(R.id.rowTheme);
        if (rowTheme != null) rowTheme.setOnClickListener(v -> showThemeDialog());
        View rowReducedMotion = findViewById(R.id.rowReducedMotion);
        if (rowReducedMotion != null && swReducedMotion != null) {
            rowReducedMotion.setOnClickListener(v -> swReducedMotion.toggle());
        }
        if (btnAuthLogin != null) {
            btnAuthLogin.setOnClickListener(v -> DashboardDialogs.showSupabaseAuthDialog(this, this::renderCloudAuthStatus));
        }
        if (rowCloudAuth != null) {
            rowCloudAuth.setOnClickListener(v -> DashboardDialogs.showSupabaseAuthDialog(this, this::renderCloudAuthStatus));
        }
        if (btnLangLogin != null) btnLangLogin.setOnClickListener(v -> showLanguageDialog());
        if (btnLangHome != null) btnLangHome.setOnClickListener(v -> showLanguageDialog());
        if (btnLangSms != null) btnLangSms.setOnClickListener(v -> showLanguageDialog());
        rowLanguage.setOnClickListener(v -> showLanguageDialog());
        findViewById(R.id.rowSms).setOnClickListener(v -> requestSms());
        View rowSmsScope = findViewById(R.id.rowSmsScope);
        if (rowSmsScope != null) rowSmsScope.setOnClickListener(v -> showSmsScopeDialog());
        findViewById(R.id.rowBattery).setOnClickListener(v -> requestBattery());
        findViewById(R.id.rowNotif).setOnClickListener(v -> requestNotif());
        findViewById(R.id.rowAuto).setOnClickListener(v -> showAutostartHelp());
        findViewById(R.id.rowKeep).setOnClickListener(v -> swKeepAlive.toggle());
        View rowPrivacyDisclosures = findViewById(R.id.rowPrivacyDisclosures);
        if (rowPrivacyDisclosures != null) {
            rowPrivacyDisclosures.setOnClickListener(v -> PrivacyDisclosures.showPrivacySummaryDialog(this));
        }
        View rowAbout = findViewById(R.id.rowAbout);
        if (rowAbout != null) rowAbout.setOnClickListener(v -> showAboutDialog());
        View btnShutdown = findViewById(R.id.btnShutdown);
        if (btnShutdown != null) btnShutdown.setOnClickListener(v -> triggerShutdown());
        swKeepAlive.setOnCheckedChangeListener(keepListener);
        if (swReducedMotion != null) {
            swReducedMotion.setChecked(Prefs.reducedMotion(this));
            swReducedMotion.setOnCheckedChangeListener(reducedMotionListener);
        }

        // Apply Phase 2.3.2 cosmic glow cards, tactile feedback, input focus halos & multilingual-safe typography
        applyPhase232Styling(
                btnAddFirst, btnSync, btnAuthLogin, btnLangLogin, btnLangHome, btnLangSms,
                btnTxFilter, btnAddManual, btnRetryFailed, btnSafeCleanup, btnBulkSelect,
                rowCloudAuth, rowLanguage, rowTheme, rowReducedMotion, rowAbout, btnShutdown,
                findViewById(R.id.btnAddProject), findViewById(R.id.btnAllPerm), rowPrivacyDisclosures,
                findViewById(R.id.btnSyncNow), findViewById(R.id.btnClear),
                findViewById(R.id.rowSms), rowSmsScope, findViewById(R.id.rowBattery),
                findViewById(R.id.rowNotif), findViewById(R.id.rowKeep),
                findViewById(R.id.rowAuto));

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (shuttingDown) return;
                if (Projects.hasAny(MainActivity.this) && selectedPage != 0) {
                    bottomNav.setSelectedItemId(R.id.nav_home);
                    showPage(0, true);
                    return;
                }
                triggerShutdown();
            }
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { lastListSig = ""; renderList(); }
        });
        chipGroup.setOnCheckedStateChangeListener((group, ids) -> { lastListSig = ""; renderList(); });

        if (selectedPage == 1) {
            bottomNav.setSelectedItemId(R.id.nav_sms);
            showPage(1, false);
        } else if (selectedPage == 2) {
            bottomNav.setSelectedItemId(R.id.nav_settings);
            showPage(2, false);
        } else {
            showPage(0, false);
        }

        refreshScreen();

        if (savedInstanceState == null) {
            MotionHelper.playStartupAnimation(
                    splashOverlay, splashEmblem, startupProgress, footerContainer, null);
            if (!Projects.hasAny(this)) {
                MotionHelper.animateEmblemPop(ivLoginLogo);
                MotionHelper.animateRowEntrance(findViewById(R.id.tvLoginTitle), 0);
                MotionHelper.animateRowEntrance(findViewById(R.id.btnAddFirst), 2);
            }
        } else if (footerContainer != null) {
            footerContainer.setVisibility(View.VISIBLE);
            footerContainer.setAlpha(1f);
        }
    }

    void triggerShutdown() {
        if (shuttingDown || isFinishing()) return;
        shuttingDown = true;
        handler.removeCallbacks(loop);
        stopAmbientAnimators();
        MotionHelper.playShutdownAnimation(
                shutdownOverlay, shutdownEmblem, shutdownProgress, footerContainer, () -> {
                    if (!isFinishing()) finish();
                });
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(STATE_PAGE, selectedPage);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (tampered || !Brand.valid(this)) { tamper(); return; }
        if (cosmicBackground != null) {
            cosmicBackground.resolveThemeTokens();
            cosmicBackground.syncAnimationState();
        }
        if (footerSvgView != null) {
            footerSvgView.syncAnimationState();
        }
        syncAmbientVisuals();
        refreshScreen();
        handler.removeCallbacks(loop);
        handler.post(loop);
        if (Projects.hasAny(this)) {
            SyncScheduler.ensurePeriodicScheduled(this);
            SyncScheduler.enqueueImmediate(this);
            syncAsync(false);
            if (Prefs.keepAlive(this) && PrivacyDisclosures.hasAccepted(this, Prefs.DISCLOSURE_BACKGROUND)) {
                KeepAliveService.start(this);
            }
        }
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(loop);
        stopAmbientAnimators();
        wasOnline = false;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(loop);
        stopAmbientAnimators();
        MotionHelper.cancelSequence(splashOverlay);
        MotionHelper.cancelSequence(footerContainer);
        MotionHelper.cancelSequence(shutdownOverlay);
        super.onDestroy();
    }

    private void applyPhase232Styling(View... interactiveViews) {
        int[] strongCardIds = {R.id.cardLogin};
        for (int id : strongCardIds) {
            View c = findViewById(id);
            if (c instanceof com.google.android.material.card.MaterialCardView) {
                GlowStyleHelper.applyGlowCard((com.google.android.material.card.MaterialCardView) c, true);
            }
        }
        int[] standardCardIds = {
                R.id.cardUnused, R.id.cardUsed, R.id.cardWeekly, R.id.cardAmount, R.id.cardPending,
                R.id.cardDbTelemetry, R.id.cardSmsList, R.id.cardProjects, R.id.cardCloudAuth, R.id.cardAppearance,
                R.id.cardLanguage, R.id.cardPermissions, R.id.cardActions, R.id.cardAbout
        };
        for (int id : standardCardIds) {
            View c = findViewById(id);
            if (c instanceof com.google.android.material.card.MaterialCardView) {
                GlowStyleHelper.applyGlowCard((com.google.android.material.card.MaterialCardView) c, false);
            }
        }
        for (View v : interactiveViews) {
            GlowStyleHelper.attachPressFeedback(v);
        }
        GlowStyleHelper.attachInputFocusGlow(etSearch, findViewById(R.id.searchBox));
        NexoraTypography.applyToTree(root);
        renderLanguageBadges();
    }

    private void syncAmbientVisuals() {
        if (MotionHelper.isReducedMotion(this)) {
            if (heroPulseAnim != null) {
                heroPulseAnim.cancel();
                heroPulseAnim = null;
            }
            if (loginCardPulseAnim != null) {
                loginCardPulseAnim.cancel();
                loginCardPulseAnim = null;
            }
            if (heroCard != null) heroCard.setBackgroundResource(R.drawable.bg_hero);
            View loginCard = findViewById(R.id.cardLogin);
            if (loginCard instanceof com.google.android.material.card.MaterialCardView) {
                GlowStyleHelper.applyGlowCard((com.google.android.material.card.MaterialCardView) loginCard, true);
            }
            MotionHelper.stopBeaconPulse(beaconAnim, dotStatus);
            beaconAnim = null;
            MotionHelper.stopSyncSpin(syncSpinAnim, ivSyncIcon);
            syncSpinAnim = null;
            wasOnline = false;
            return;
        }
        if (heroCard != null && (heroPulseAnim == null || !heroPulseAnim.isRunning())) {
            heroPulseAnim = GlowStyleHelper.startCardBorderGlowPulse(heroCard);
        }
        View loginCard = findViewById(R.id.cardLogin);
        if (!Projects.hasAny(this) && loginCard instanceof com.google.android.material.card.MaterialCardView) {
            if (loginCardPulseAnim == null || !loginCardPulseAnim.isRunning()) {
                loginCardPulseAnim = GlowStyleHelper.startMaterialCardStrokePulse(
                        (com.google.android.material.card.MaterialCardView) loginCard);
            }
        } else if (loginCardPulseAnim != null) {
            loginCardPulseAnim.cancel();
            loginCardPulseAnim = null;
        }
    }

    private void stopAmbientAnimators() {
        MotionHelper.stopBeaconPulse(beaconAnim, dotStatus);
        beaconAnim = null;
        MotionHelper.stopSyncSpin(syncSpinAnim, ivSyncIcon);
        syncSpinAnim = null;
        if (heroPulseAnim != null) {
            heroPulseAnim.cancel();
            heroPulseAnim = null;
        }
        if (loginCardPulseAnim != null) {
            loginCardPulseAnim.cancel();
            loginCardPulseAnim = null;
        }
    }

    private void renderLanguageBadges() {
        String label = LocaleManager.nativeLabel(this, LocaleManager.getStoredSelection(this));
        if (tvLangLogin != null) {
            tvLangLogin.setText(label);
            tvLangLogin.setTypeface(NexoraTypography.resolveUiTypeface(this, label, true));
        }
        if (tvLangHome != null) {
            tvLangHome.setText(label);
            tvLangHome.setTypeface(NexoraTypography.resolveUiTypeface(this, label, true));
        }
        if (tvLangSms != null) {
            tvLangSms.setText(label);
            tvLangSms.setTypeface(NexoraTypography.resolveUiTypeface(this, label, true));
        }
        if (tvLanguageValue != null) {
            tvLanguageValue.setText(label);
            tvLanguageValue.setTypeface(NexoraTypography.resolveUiTypeface(this, label, true));
        }
    }

    // =====================================================================
    // Integrity
    private void guard() {
        if (tampered) return;
        BrandFooterView footer = !Projects.hasAny(this) ? brandLogin : brandMain;
        boolean ok = Brand.valid(this) && footer != null && footer.isIntact();
        strikes = ok ? 0 : strikes + 1;
        if (strikes >= 2) tamper();
    }

    private void tamper() {
        if (tampered) return;
        tampered = true;
        KeepAliveService.stop(this);
        Brand.IntegrityStatus st = Brand.status(this);
        final String msg;
        if (st == Brand.IntegrityStatus.RELEASE_CERTIFICATE_NOT_CONFIGURED) {
            msg = getString(R.string.tamper_release_cert_msg_fmt, Brand.CODE_RELEASE_CERT_MISSING);
        } else if (st == Brand.IntegrityStatus.INVALID_CERTIFICATE_CONFIGURATION) {
            msg = getString(R.string.tamper_invalid_cert_config_msg_fmt, Brand.CODE_INVALID_CERT_CONFIG);
        } else if (st == Brand.IntegrityStatus.DEBUG_CERTIFICATE_ON_RELEASE) {
            msg = getString(R.string.tamper_debug_cert_on_release_msg_fmt, Brand.CODE_DEBUG_CERT_ON_RELEASE);
        } else {
            msg = getString(R.string.tamper_modified_msg);
        }
        AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.tamper_title)
                .setMessage(msg)
                .setCancelable(false)
                .setPositiveButton(R.string.btn_ok, (d, w) -> finishAffinity())
                .show();
        GlowStyleHelper.styleDialog(dlg);
    }

    // =====================================================================
    // Screens
    private void refreshScreen() {
        boolean has = Projects.hasAny(this);
        boolean loginWasVisible = loginRoot.getVisibility() == View.VISIBLE;
        loginRoot.setVisibility(has ? View.GONE : View.VISIBLE);
        mainRoot.setVisibility(has ? View.VISIBLE : View.GONE);
        renderLanguageBadges();
        renderCloudAuthStatus();
        if (cosmicBackground != null) {
            cosmicBackground.setScreenOffset(has ? selectedPage * 0.5f : 0f);
        }
        if (has) {
            renderAll();
            if (loginWasVisible) MotionHelper.animatePageReveal(mainRoot);
        } else if (!loginWasVisible) {
            MotionHelper.animatePageReveal(loginRoot);
            MotionHelper.animateEmblemPop(ivLoginLogo);
        }
        syncAmbientVisuals();
    }

    private void renderCloudAuthStatus() {
        SupabaseAuthManager.Session s = SupabaseAuthManager.loadSession(this);
        if (tvAuthLogin != null) {
            if (s.isSignedIn()) {
                String label = !s.email.isEmpty() ? s.maskedEmail() : getString(R.string.auth_status_signed_in_fmt, "");
                tvAuthLogin.setText(label);
            } else {
                tvAuthLogin.setText(R.string.btn_auth_sign_in);
            }
        }
        if (tvCloudAuthStatus != null) {
            if (s.isSignedIn()) {
                tvCloudAuthStatus.setText(R.string.perm_badge_on);
                GlowStyleHelper.styleGlowPill(tvCloudAuthStatus, R.color.nx_mint, R.color.nx_mint_surface);
            } else {
                tvCloudAuthStatus.setText(R.string.auth_status_signed_out);
                GlowStyleHelper.styleGlowPill(tvCloudAuthStatus, R.color.nx_text_muted, R.color.nx_neutral_surface);
            }
        }
        if (tvCloudAuthSub != null) {
            if (s.isSignedIn()) {
                tvCloudAuthSub.setText(getString(R.string.auth_status_signed_in_fmt,
                        !s.email.isEmpty() ? s.email : s.userId));
            } else {
                tvCloudAuthSub.setText(R.string.row_cloud_auth_sub);
            }
        }
    }

    private void showPage(int i, boolean animate) {
        boolean changed = selectedPage != i;
        selectedPage = i;
        pageHome.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
        pageSms.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
        pageSettings.setVisibility(i == 2 ? View.VISIBLE : View.GONE);
        if (cosmicBackground != null) {
            cosmicBackground.setScreenOffset(Projects.hasAny(this) ? i * 0.5f : 0f);
        }
        if (animate && changed) {
            View target = i == 0 ? pageHome : (i == 1 ? pageSms : pageSettings);
            MotionHelper.animatePageReveal(target);
            if (i == 0) animateDashboardEntrance();
        }
        renderAll();
    }

    private void animateDashboardEntrance() {
        int[] cardIds = {R.id.heroCard, R.id.cardUnused, R.id.cardUsed, R.id.cardWeekly, R.id.cardAmount, R.id.cardPending};
        for (int idx = 0; idx < cardIds.length; idx++) {
            MotionHelper.animateRowEntrance(findViewById(cardIds[idx]), idx);
        }
    }

    // =====================================================================
    // Theme & About Dialogs
    private void showThemeDialog() {
        final String[] modes = {ThemeManager.MODE_SYSTEM, ThemeManager.MODE_DARK, ThemeManager.MODE_LIGHT};
        final String[] labels = {
                getString(R.string.theme_system),
                getString(R.string.theme_dark),
                getString(R.string.theme_light)
        };
        final String current = ThemeManager.getStoredMode(this);
        int checked = 0;
        for (int i = 0; i < modes.length; i++) {
            if (modes[i].equals(current)) {
                checked = i;
                break;
            }
        }
        AlertDialog themeDlg = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.theme_dialog_title)
                .setSingleChoiceItems(labels, checked, (d, which) -> {
                    String chosen = modes[which];
                    d.dismiss();
                    if (!chosen.equals(current)) {
                        ThemeManager.setModeAndApply(MainActivity.this, chosen);
                        Toast.makeText(MainActivity.this, R.string.toast_theme_updated, Toast.LENGTH_SHORT).show();
                        recreate();
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
        GlowStyleHelper.styleDialog(themeDlg);
    }

    private void showAboutDialog() {
        AlertDialog aboutDlg = new MaterialAlertDialogBuilder(this)
                .setIcon(R.drawable.ic_logo)
                .setTitle(R.string.about_dialog_title)
                .setMessage(R.string.about_text)
                .setPositiveButton(R.string.btn_close, null)
                .show();
        GlowStyleHelper.styleDialog(aboutDlg);
    }

    private void showSmsScopeDialog() {
        SmsScopePolicy.setPaymentOnly(this);
        renderSettings();
        AlertDialog scopeDlg = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.scope_payment_only)
                .setMessage(R.string.scope_locked_notice)
                .setPositiveButton(R.string.btn_ok, null)
                .show();
        GlowStyleHelper.styleDialog(scopeDlg);
    }

    // =====================================================================
    // Language Selection
    private void showLanguageDialog() {
        final List<LocaleManager.LanguageOption> options = LocaleManager.supportedOptions();
        final String current = LocaleManager.getStoredSelection(this);

        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int padH = Ui.dp(this, 20);
        int padV = Ui.dp(this, 8);
        container.setPadding(padH, padV, padH, 0);

        final EditText etSearchLang = new EditText(this);
        etSearchLang.setHint(R.string.lang_search_hint);
        etSearchLang.setSingleLine(true);
        etSearchLang.setMinHeight(Ui.dp(this, 48));
        etSearchLang.setPadding(Ui.dp(this, 12), Ui.dp(this, 8), Ui.dp(this, 12), Ui.dp(this, 8));
        etSearchLang.setBackgroundResource(R.drawable.bg_input);
        etSearchLang.setTextColor(ContextCompat.getColor(this, R.color.nx_text_primary));
        etSearchLang.setHintTextColor(ContextCompat.getColor(this, R.color.nx_text_muted));
        GlowStyleHelper.attachInputFocusGlow(etSearchLang, null);
        container.addView(etSearchLang);

        final android.widget.ListView listView = new android.widget.ListView(this);
        listView.setChoiceMode(android.widget.ListView.CHOICE_MODE_SINGLE);
        listView.setDividerHeight(Ui.dp(this, 1));
        LinearLayout.LayoutParams lvParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 340));
        lvParams.topMargin = Ui.dp(this, 10);
        container.addView(listView, lvParams);

        final List<String> allTags = new ArrayList<>(options.size() + 1);
        final List<String> allLabels = new ArrayList<>(options.size() + 1);
        final List<String> allSearchKeys = new ArrayList<>(options.size() + 1);

        allTags.add(LocaleManager.TAG_SYSTEM);
        String sysLabel = LocaleManager.nativeLabel(this, LocaleManager.TAG_SYSTEM);
        allLabels.add(sysLabel);
        allSearchKeys.add(("system default " + sysLabel).toLowerCase(Locale.ROOT));

        for (LocaleManager.LanguageOption opt : options) {
            allTags.add(opt.tag);
            String label = opt.tag.equals(opt.englishName) || "en".equals(opt.tag)
                    ? opt.nativeName
                    : opt.nativeName + " (" + opt.englishName + ")";
            allLabels.add(label);
            allSearchKeys.add((opt.nativeName + " " + opt.englishName + " " + opt.tag).toLowerCase(Locale.ROOT));
        }

        final List<String> visibleTags = new ArrayList<>(allTags);
        final List<String> visibleLabels = new ArrayList<>(allLabels);
        final android.widget.ArrayAdapter<String> listAdapter = new android.widget.ArrayAdapter<String>(
                this, android.R.layout.simple_list_item_single_choice, visibleLabels) {
            @NonNull
            @Override
            public View getView(int position, View convertView, @NonNull ViewGroup parent) {
                View row = super.getView(position, convertView, parent);
                if (row instanceof TextView) {
                    TextView tv = (TextView) row;
                    String labelText = position >= 0 && position < visibleLabels.size() ? visibleLabels.get(position) : "";
                    boolean selected = position >= 0 && position < visibleTags.size()
                            && visibleTags.get(position).equals(current);
                    tv.setMinHeight(Ui.dp(MainActivity.this, 48));
                    tv.setTextColor(ContextCompat.getColor(MainActivity.this,
                            selected ? R.color.nx_primary_cyan : R.color.nx_text_primary));
                    tv.setTypeface(NexoraTypography.resolveUiTypeface(MainActivity.this, labelText, selected));
                }
                return row;
            }
        };
        listView.setAdapter(listAdapter);

        Runnable syncChecked = () -> {
            listView.clearChoices();
            for (int i = 0; i < visibleTags.size(); i++) {
                if (visibleTags.get(i).equals(current)) {
                    listView.setItemChecked(i, true);
                    break;
                }
            }
        };
        syncChecked.run();

        etSearchLang.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                String q = s.toString().trim().toLowerCase(Locale.ROOT);
                visibleTags.clear();
                visibleLabels.clear();
                for (int i = 0; i < allTags.size(); i++) {
                    if (q.isEmpty() || allSearchKeys.get(i).contains(q)) {
                        visibleTags.add(allTags.get(i));
                        visibleLabels.add(allLabels.get(i));
                    }
                }
                listAdapter.notifyDataSetChanged();
                syncChecked.run();
            }
        });

        final AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.lang_dialog_title)
                .setView(container)
                .setNegativeButton(R.string.btn_cancel, null)
                .create();

        listView.setOnItemClickListener((parent, view, position, id) -> {
            if (position < 0 || position >= visibleTags.size()) return;
            String chosen = visibleTags.get(position);
            dlg.dismiss();
            if (!chosen.equals(current)) {
                LocaleManager.setLanguageAndApply(MainActivity.this, chosen);
                if (Prefs.keepAlive(MainActivity.this) && Projects.hasAny(MainActivity.this)) {
                    KeepAliveService.start(MainActivity.this);
                }
                Context wrapped = LocaleManager.wrap(MainActivity.this);
                Toast.makeText(MainActivity.this,
                        wrapped.getString(R.string.toast_language_updated),
                        Toast.LENGTH_SHORT).show();
                recreate();
            }
        });

        dlg.show();
        GlowStyleHelper.styleDialog(dlg);
        NexoraTypography.applyToTree(container);
    }

    // =====================================================================
    // Projects
    private SupabasePoolerConfig parseConnectionEndpoint(String raw) {
        if (raw == null) return null;
        try {
            return SupabasePoolerConfig.parse(raw, Api.isAllowLoopbackForTesting());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private void showProjectDialog(final Project existing) {
        View v = getLayoutInflater().inflate(R.layout.dialog_project, null);
        final EditText etName = v.findViewById(R.id.etPName);
        final EditText etUrl = v.findViewById(R.id.etPUrl);
        final EditText etKey = v.findViewById(R.id.etPKey);
        final TextView tvMsg = v.findViewById(R.id.tvPMsg);
        final View pbVerifying = v.findViewById(R.id.pbVerifying);

        View boxName = v.findViewById(R.id.boxPName);
        View boxUrl = v.findViewById(R.id.boxPUrl);
        View boxKey = v.findViewById(R.id.boxPKey);
        if (existing != null) {
            etName.setText(existing.name);
            v.findViewById(R.id.boxConn).setVisibility(existing.requiresReauth ? View.VISIBLE : View.GONE);
        }
        GlowStyleHelper.attachInputFocusGlow(etName, boxName);
        GlowStyleHelper.attachInputFocusGlow(etUrl, boxUrl);
        GlowStyleHelper.attachInputFocusGlow(etKey, boxKey);
        NexoraTypography.applyToTree(v);
        MotionHelper.animateRowEntrance(v.findViewById(R.id.projectDialogAccent), 0);
        MotionHelper.animateRowEntrance(boxName, 1);
        if (existing == null || existing.requiresReauth) {
            MotionHelper.animateRowEntrance(boxUrl, 2);
            MotionHelper.animateRowEntrance(boxKey, 3);
        }

        final AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(existing == null ? R.string.dialog_project_add_title
                        : (existing.requiresReauth ? R.string.dialog_project_reauth_title : R.string.dialog_project_edit_title))
                .setView(v)
                .setPositiveButton(R.string.btn_save, null)
                .setNegativeButton(R.string.btn_cancel, null)
                .create();

        dlg.setOnShowListener(d -> {
            final View btn = dlg.getButton(DialogInterface.BUTTON_POSITIVE);
            btn.setOnClickListener(view -> {
                final String name = etName.getText().toString().trim();
                tvMsg.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.nx_error));
                if (pbVerifying != null) pbVerifying.setVisibility(View.GONE);

                if (name.isEmpty()) { tvMsg.setText(R.string.err_project_name_empty); return; }

                if (existing != null && !existing.requiresReauth) {
                    if (existing.isSupabaseBackend() && existing.hasProjectScopedAuth()
                            && !name.equals(existing.name)) {
                        btn.setEnabled(false);
                        if (pbVerifying != null) pbVerifying.setVisibility(View.VISIBLE);
                        tvMsg.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.nx_primary_cyan));
                        tvMsg.setText(R.string.status_verifying);
                        new Thread(() -> {
                            String err = "";
                            String canonical = name;
                            try {
                                org.json.JSONObject r = Api.renameSupabaseProject(existing, name);
                                String srvName = r.optString("project_name", "").trim();
                                if (!srvName.isEmpty()) canonical = srvName;
                            } catch (Exception e) {
                                err = e.getMessage() != null ? e.getMessage() : BackendAuthorization.CODE_IDENTITY_MISMATCH;
                            }
                            final String finalErr = err;
                            final String finalCanonical = canonical;
                            runOnUiThread(() -> {
                                if (pbVerifying != null) pbVerifying.setVisibility(View.GONE);
                                if (finalErr.isEmpty()) {
                                    Projects.update(this, existing.id, p -> {
                                        p.name = finalCanonical;
                                        p.canonicalProjectName = finalCanonical;
                                        p.schemaCheckStatus = "VERIFIED";
                                        p.updatedAt = System.currentTimeMillis();
                                    });
                                    lastProjSig = ""; lastListSig = "";
                                    renderAll();
                                    dlg.dismiss();
                                } else {
                                    btn.setEnabled(true);
                                    tvMsg.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.nx_error));
                                    tvMsg.setText(getString(R.string.err_rename_failed, finalErr));
                                }
                            });
                        }).start();
                        return;
                    }
                    Projects.update(this, existing.id, p -> {
                        p.name = name;
                        p.updatedAt = System.currentTimeMillis();
                    });
                    lastProjSig = ""; lastListSig = "";
                    renderAll();
                    dlg.dismiss();
                    return;
                }

                final String rawConn = etUrl.getText().toString().trim();
                final SupabasePoolerConfig cfg = parseConnectionEndpoint(rawConn);
                if (cfg == null) { tvMsg.setText(R.string.err_invalid_db_url); return; }
                final String canonicalConn = cfg.canonicalInput;

                final String key = etKey.getText().toString().trim().toUpperCase(Locale.ROOT);
                if (key.isEmpty()) { tvMsg.setText(R.string.err_reader_key_empty); return; }
                boolean validKeyFormat = cfg.isNexoraPlatform()
                        ? ReaderActivation.isValidUniversalKey(key)
                        : ReaderActivation.isValidReaderKey(key);
                if (!validKeyFormat) {
                    tvMsg.setText(R.string.err_invalid_reader_key_format);
                    return;
                }
                final String keyFp = Projects.fingerprintReaderKey(key);
                if (existing == null && Projects.isReaderKeyLocallyConsumed(this, keyFp)) {
                    tvMsg.setText(R.string.err_reader_key_already_used);
                    return;
                }
                for (Project p : Projects.all(this)) {
                    if ((existing == null || !p.id.equals(existing.id))
                            && (canonicalConn.equals(p.dbUrl) || cfg.httpsBaseUrl.equals(p.resolvedHttpsEndpoint()))
                            && (key.equals(p.key) || keyFp.equals(p.keyFingerprint))) {
                        tvMsg.setText(R.string.err_project_duplicate);
                        return;
                    }
                }

                // Firebase-first Project Add (v1.2 reference parity): validate `readers/{key}`
                // directly and persist locally without any Sign-in, email or password step.
                if (existing == null && FirebaseProjectAdd.isFirebaseEndpoint(cfg)) {
                    final boolean first = !Projects.hasAny(MainActivity.this);
                    btn.setEnabled(false);
                    if (pbVerifying != null) pbVerifying.setVisibility(View.VISIBLE);
                    tvMsg.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.nx_primary_cyan));
                    tvMsg.setText(R.string.status_verifying);
                    new Thread(() -> {
                        FirebaseProjectAdd.AddOutcome outcome =
                                FirebaseProjectAdd.addProject(MainActivity.this, name, rawConn, key);
                        runOnUiThread(() -> {
                            if (pbVerifying != null) pbVerifying.setVisibility(View.GONE);
                            if (outcome.result.isActivated() && outcome.project != null) {
                                lastProjSig = ""; lastListSig = "";
                                dlg.dismiss();
                                afterProjectAdded(first);
                                DashboardDialogs.showActivationSuccessDialog(MainActivity.this, outcome.project);
                            } else {
                                btn.setEnabled(true);
                                tvMsg.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.nx_error));
                                tvMsg.setText(firebaseErrorMessage(outcome.result));
                            }
                        });
                    }, "nexora-firebase-add").start();
                    return;
                }

                final String backendProjectId = existing != null ? existing.backendProjectId : "";
                final String explicitToken = existing != null ? existing.authToken : "";
                final String nonce = existing != null ? existing.activationNonce : "";
                final String deviceId = Prefs.installationDeviceId(this);

                btn.setEnabled(false);
                if (pbVerifying != null) pbVerifying.setVisibility(View.VISIBLE);
                tvMsg.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.nx_primary_cyan));
                tvMsg.setText(R.string.status_verifying);
                new Thread(() -> {
                    String effectiveToken = explicitToken;
                    if ((effectiveToken == null || effectiveToken.trim().isEmpty()) && cfg.isSupabase()) {
                        effectiveToken = SupabaseAuthManager.getEffectiveBearerToken(
                                MainActivity.this, cfg.httpsBaseUrl);
                    }
                    ReaderActivation.Result res = ReaderActivation.activateOneTimeProject(
                            MainActivity.this, rawConn, key, backendProjectId, effectiveToken, deviceId, nonce, name);
                    final boolean ok = res.isActivated();
                    final String msg;
                    if (ok) {
                        msg = "";
                    } else if (res.status == ReaderActivation.Status.PROJECT_NAME_MISMATCH) {
                        msg = !res.backendProjectName.isEmpty()
                                ? getString(R.string.err_project_name_mismatch_fmt, res.backendProjectName)
                                : getString(R.string.err_project_name_mismatch);
                    } else if (res.status == ReaderActivation.Status.READER_NAME_NOT_CONFIGURED) {
                        msg = getString(R.string.err_reader_name_not_configured);
                    } else if (res.status == ReaderActivation.Status.SCHEMA_VALIDATION_FAILED) {
                        String diag = (res.ioError != null && res.ioError.getMessage() != null && !res.ioError.getMessage().isEmpty())
                                ? res.ioError.getMessage() : ReaderActivation.CODE_SCHEMA_INVALID;
                        msg = getString(R.string.toast_schema_validation_failed, diag);
                    } else if (res.status == ReaderActivation.Status.KEY_ALREADY_USED) {
                        msg = getString(R.string.err_reader_key_already_used);
                    } else if (res.status == ReaderActivation.Status.KEY_EXPIRED) {
                        msg = getString(R.string.err_key_expired);
                    } else if (res.status == ReaderActivation.Status.ACTIVE_INSTALLATION_EXISTS) {
                        msg = getString(R.string.err_active_installation_exists);
                    } else if (res.status == ReaderActivation.Status.PROJECT_ARCHIVED) {
                        msg = getString(R.string.err_project_archived);
                    } else if (res.status == ReaderActivation.Status.PROJECT_EXPIRED) {
                        msg = getString(R.string.err_project_expired);
                    } else if (res.status == ReaderActivation.Status.PERMISSION_DENIED) {
                        msg = getString(R.string.err_key_permission_denied);
                    } else if (res.status == ReaderActivation.Status.DEVICE_REVOKED) {
                        msg = getString(R.string.err_device_revoked);
                    } else if (res.status == ReaderActivation.Status.DEVICE_LIMIT_REACHED) {
                        msg = getString(R.string.err_device_limit_reached);
                    } else if (res.status == ReaderActivation.Status.DEVICE_ID_REQUIRED) {
                        msg = getString(R.string.err_device_id_required);
                    } else if (res.status == ReaderActivation.Status.DATABASE_URL_MISMATCH) {
                        msg = getString(R.string.err_database_url_mismatch);
                    } else if (res.status == ReaderActivation.Status.RATE_LIMITED) {
                        msg = res.retryAfterSeconds > 0
                                ? getString(R.string.err_rate_limited_retry_fmt, Ui.count(MainActivity.this, res.retryAfterSeconds))
                                : getString(R.string.err_rate_limited);
                    } else if (res.status == ReaderActivation.Status.USAGE_LIMIT_REACHED) {
                        msg = getString(R.string.err_usage_limit_reached);
                    } else if (res.status == ReaderActivation.Status.SERVER_CONFIGURATION_ERROR) {
                        msg = getString(R.string.err_server_configuration);
                    } else if (res.status == ReaderActivation.Status.ACTIVATION_CONTRACT_BLOCKED) {
                        msg = getString(R.string.err_activation_contract_blocked, ReaderActivation.CODE_ACTIVATION_BLOCKED);
                    } else if (res.status == ReaderActivation.Status.PERSISTENCE_FAILED) {
                        msg = getString(R.string.err_verification_failed);
                    } else if (res.status == ReaderActivation.Status.DUPLICATE_PROJECT) {
                        msg = getString(R.string.err_project_duplicate);
                    } else if (res.status == ReaderActivation.Status.INVALID_RESPONSE) {
                        msg = getString(R.string.err_verification_failed);
                    } else if (res.status == ReaderActivation.Status.INVALID_PROJECT_NAME) {
                        msg = getString(R.string.err_project_name_empty);
                    } else if (res.status == ReaderActivation.Status.INVALID_KEY_FORMAT) {
                        msg = getString(R.string.err_invalid_reader_key_format);
                    } else if (res.status == ReaderActivation.Status.INVALID_ENDPOINT) {
                        msg = getString(R.string.err_invalid_db_url);
                    } else if (res.status == ReaderActivation.Status.KEY_NOT_FOUND) {
                        msg = getString(R.string.err_reader_key_not_found);
                    } else if (res.status == ReaderActivation.Status.KEY_DISABLED
                            || res.status == ReaderActivation.Status.PROJECT_INACTIVE) {
                        msg = res.status == ReaderActivation.Status.PROJECT_INACTIVE
                                ? getString(R.string.err_key_disabled)
                                : getString(R.string.err_reader_key_disabled);
                    } else if (res.ioError != null) {
                        msg = Sync.errorText(MainActivity.this, res.ioError);
                    } else {
                        msg = getString(R.string.err_verification_failed);
                    }
                    runOnUiThread(() -> {
                        if (pbVerifying != null) pbVerifying.setVisibility(View.GONE);
                        if (ok) {
                            if (existing != null) {
                                Projects.update(this, existing.id, p -> {
                                    p.name = !res.backendProjectName.isEmpty() ? res.backendProjectName : name;
                                    p.canonicalProjectName = res.backendProjectName;
                                    p.backendProjectId = res.backendProjectId;
                                    p.readerId = res.readerId;
                                    p.readerName = res.readerName; // Remains empty if omitted by key-gen backend
                                    p.readerKeyId = res.readerKeyId;
                                    p.installationId = res.installationId;
                                    p.deviceCredential = res.deviceCredential;
                                    p.keyPlatformUrl = res.keyPlatformUrl;
                                    p.keyTypeId = res.keyTypeId;
                                    p.keyTypeName = res.keyTypeName;
                                    p.keyPermissions = res.keyPermissions;
                                    p.keyExpiresAt = res.keyExpiresAt;
                                    p.activationStatus = res.activationStatus;
                                    p.keyStatus = res.keyStatus;
                                    p.databaseProvider = res.databaseProvider;
                                    p.schemaVersion = res.schemaVersion;
                                    p.schemaCheckStatus = res.schemaVersion > 0 ? "VERIFIED" : "UNVERIFIED";
                                    p.lastValidatedAt = System.currentTimeMillis();
                                    p.authToken = res.authToken;
                                    p.effectiveHttpsUrl = res.effectiveHttpsUrl;
                                    p.connectionType = res.connectionType.wireName;
                                    p.keyFingerprint = res.keyFingerprint;
                                    p.keyPrefix = res.keyPrefix;
                                    p.activationNonce = res.activationNonce;
                                    p.activatedAt = res.consumedAt;
                                    p.updatedAt = System.currentTimeMillis();
                                });
                                final String retainedKey = (cfg.isNexoraPlatform() && res.deviceCredential.isEmpty())
                                        ? key
                                        : ((cfg.isSupabase() || cfg.isNexoraPlatform()) ? "" : key);
                                Projects.updateCredentials(this, existing.id, res.canonicalInput, retainedKey);
                                SyncScheduler.enqueueForProject(this, existing.id);
                                lastProjSig = ""; lastListSig = "";
                                renderAll();
                                dlg.dismiss();
                                Project updatedProj = Projects.findById(this, existing.id);
                                DashboardDialogs.showActivationSuccessDialog(this, updatedProj);
                                syncAsync(false);
                            } else {
                                boolean first = !Projects.hasAny(this);
                                String localId = String.valueOf(System.currentTimeMillis());
                                String resolvedName = !res.backendProjectName.isEmpty() ? res.backendProjectName : name;
                                String retainedKey = (cfg.isNexoraPlatform() && res.deviceCredential.isEmpty())
                                        ? key
                                        : ((cfg.isSupabase() || cfg.isNexoraPlatform()) ? "" : key);
                                Project created = new Project(
                                        localId, resolvedName, res.canonicalInput, retainedKey, 0, "");
                                created.canonicalProjectName = res.backendProjectName;
                                created.backendProjectId = res.backendProjectId;
                                created.readerId = res.readerId;
                                created.readerName = res.readerName; // Remains empty if omitted by key-gen backend
                                created.readerKeyId = res.readerKeyId;
                                created.installationId = res.installationId;
                                created.deviceCredential = res.deviceCredential;
                                created.keyPlatformUrl = res.keyPlatformUrl;
                                created.keyTypeId = res.keyTypeId;
                                created.keyTypeName = res.keyTypeName;
                                created.keyPermissions = res.keyPermissions;
                                created.keyExpiresAt = res.keyExpiresAt;
                                created.activationStatus = res.activationStatus;
                                created.keyStatus = res.keyStatus;
                                created.databaseProvider = res.databaseProvider;
                                created.schemaVersion = res.schemaVersion;
                                created.schemaCheckStatus = res.schemaVersion > 0 ? "VERIFIED" : "UNVERIFIED";
                                created.lastValidatedAt = System.currentTimeMillis();
                                created.authToken = res.authToken;
                                created.effectiveHttpsUrl = res.effectiveHttpsUrl;
                                created.connectionType = res.connectionType.wireName;
                                created.keyFingerprint = res.keyFingerprint;
                                created.keyPrefix = res.keyPrefix;
                                created.activationNonce = res.activationNonce;
                                created.activatedAt = res.consumedAt;
                                Projects.add(this, created);
                                SyncScheduler.enqueueForProject(this, localId);
                                dlg.dismiss();
                                afterProjectAdded(first);
                                DashboardDialogs.showActivationSuccessDialog(this, created);
                            }
                        } else {
                            btn.setEnabled(true);
                            tvMsg.setTextColor(ContextCompat.getColor(MainActivity.this, R.color.nx_error));
                            tvMsg.setText(msg);
                        }
                    });
                }).start();
            });
        });
        dlg.show();
        GlowStyleHelper.styleDialog(dlg);
    }

    private String firebaseErrorMessage(ReaderActivation.Result res) {
        if (res == null) return getString(R.string.err_verification_failed);
        switch (res.status) {
            case INVALID_PROJECT_NAME:
                return getString(R.string.err_project_name_empty);
            case INVALID_ENDPOINT:
                return getString(R.string.err_invalid_db_url);
            case INVALID_KEY_FORMAT:
                return getString(R.string.err_invalid_reader_key_format);
            case DUPLICATE_PROJECT:
                return getString(R.string.err_project_duplicate);
            case KEY_NOT_FOUND:
                return getString(R.string.err_reader_key_not_found);
            case KEY_DISABLED:
                return getString(R.string.err_reader_key_disabled);
            case KEY_EXPIRED:
                return getString(R.string.err_key_expired);
            case KEY_ALREADY_USED:
                return getString(R.string.err_reader_key_already_used);
            case PERMISSION_DENIED:
                return getString(R.string.err_key_permission_denied);
            case NETWORK_ERROR:
                return res.ioError != null ? Sync.errorText(MainActivity.this, res.ioError)
                        : getString(R.string.err_no_internet);
            case PERSISTENCE_FAILED:
            case INVALID_RESPONSE:
            default:
                return getString(R.string.err_verification_failed);
        }
    }

    private void afterProjectAdded(boolean first) {
        lastProjSig = ""; lastListSig = "";
        refreshScreen();
        if (first) {
            bottomNav.setSelectedItemId(R.id.nav_home);
            showPage(0, false);
            if (Prefs.keepAlive(this) && PrivacyDisclosures.hasAccepted(this, Prefs.DISCLOSURE_BACKGROUND)) {
                KeepAliveService.start(this);
            }
            requestAllPermissions();
        }
        SyncScheduler.ensurePeriodicScheduled(this);
        syncAsync(false);
    }

    private void projectOptions(final Project p) {
        String[] items = {
                getString(R.string.project_opt_edit),
                getString(R.string.project_opt_inspect),
                getString(p.active ? R.string.project_opt_pause : R.string.project_opt_resume),
                getString(R.string.project_opt_delete)
        };
        AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(p.name)
                .setItems(items, (d, i) -> {
                    if (i == 0) showProjectDialog(p);
                    else if (i == 1) {
                        DashboardDialogs.showInspectProjectDialog(this, p, () -> {
                            lastProjSig = "";
                            renderAll();
                        });
                    } else if (i == 2) {
                        Projects.update(this, p.id, x -> x.active = !x.active);
                        lastProjSig = "";
                        renderAll();
                    } else confirmDelete(p);
                })
                .show();
        GlowStyleHelper.styleDialog(dlg);
    }

    private void confirmDelete(final Project p) {
        final boolean shouldDeactivateRemote = p.isSupabaseBackend() && p.hasProjectScopedAuth();
        final String endpoint = p.resolvedHttpsEndpoint();
        final String backendPid = p.backendProjectId;
        final String token = p.authToken;
        AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.confirm_delete_title_fmt, p.name))
                .setMessage(R.string.confirm_delete_message)
                .setPositiveButton(R.string.project_opt_delete, (d, w) -> {
                    SyncScheduler.cancelProjectWork(this, p.id);
                    Projects.remove(this, p.id);
                    lastProjSig = ""; lastListSig = "";
                    if (!Projects.hasAny(this)) KeepAliveService.stop(this);
                    refreshScreen();
                    if (shouldDeactivateRemote) {
                        Thread t = new Thread(() -> {
                            try {
                                org.json.JSONObject body = new org.json.JSONObject()
                                        .put("p_project_id", backendPid);
                                Api.postSupabaseRpc(endpoint, "deactivate_nexora_project", body, token, "");
                            } catch (Exception ignored) { }
                        }, "nexora-project-deactivate");
                        t.setDaemon(true);
                        t.start();
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
        GlowStyleHelper.styleDialog(dlg);
    }

    private void confirmClear() {
        AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.confirm_clear_title)
                .setMessage(R.string.confirm_clear_message)
                .setPositiveButton(R.string.btn_clear_confirm, (d, w) -> { Store.clear(this); lastListSig = ""; renderAll(); })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
        GlowStyleHelper.styleDialog(dlg);
    }

    // =====================================================================
    // Sync
    private void syncAsync(final boolean toast) {
        if (!Projects.hasAny(this)) return;
        if (!syncing.compareAndSet(false, true)) return;
        if (ivSyncIcon != null && (syncSpinAnim == null || !syncSpinAnim.isRunning())) {
            syncSpinAnim = MotionHelper.startSyncSpin(ivSyncIcon);
        }
        new Thread(() -> {
            SyncResult r;
            try { r = Sync.flush(LocaleManager.wrap(getApplicationContext())); }
            catch (Exception e) {
                String msg = e.getMessage() != null && !e.getMessage().isEmpty()
                        ? e.getMessage() : getString(R.string.err_verification_failed);
                r = new SyncResult(false, getString(R.string.sync_err_prefix_fmt, msg));
            }
            syncing.set(false);
            final SyncResult fr = r;
            runOnUiThread(() -> {
                MotionHelper.stopSyncSpin(syncSpinAnim, ivSyncIcon);
                syncSpinAnim = null;
                renderAll();
                if (toast) Toast.makeText(this, fr.message, Toast.LENGTH_SHORT).show();
            });
        }).start();
    }

    // =====================================================================
    // Rendering
    private void renderAll() {
        if (tampered || !Projects.hasAny(this)) return;
        renderHome();
        renderList();
        renderSettings();
    }

    private String greeting() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (h >= 5 && h <= 11) return getString(R.string.greeting_morning);
        if (h >= 12 && h <= 14) return getString(R.string.greeting_afternoon);
        if (h >= 15 && h <= 17) return getString(R.string.greeting_evening);
        if (h >= 18 && h <= 19) return getString(R.string.greeting_night);
        return getString(R.string.greeting_late_night);
    }

    private long startOfToday() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private void renderHome() {
        List<Sms> pays = new ArrayList<>();
        for (Sms s : Store.all(this)) if (s.isPayment()) pays.add(s);
        final long day = 86400000L;
        long t0 = startOfToday();

        int todayCount = 0, todayUsed = 0, unused = 0, used = 0, pending = 0;
        double todayTaka = 0;
        for (Sms s : pays) {
            if (s.time >= t0) { todayCount++; todayTaka += s.amount; if (s.isUsed()) todayUsed++; }
            if (s.isUsed()) used++; else { unused++; if (s.canEnterUploadQueue()) pending++; }
        }

        tvGreeting.setText(greeting());
        NexoraTypography.applyDisplayTitle(tvGreeting, true);
        MotionHelper.animateIntCounter(tvToday, todayCount, this);
        ring.setPercent(todayCount == 0 ? 0 : todayUsed * 100 / todayCount);
        MotionHelper.animateIntCounter(tvUnused, unused, this);
        MotionHelper.animateIntCounter(tvUsed, used, this);
        MotionHelper.animateAmountCounter(tvTaka, todayTaka, this);
        MotionHelper.animateIntCounter(tvPending, pending, this);

        String[] names = {
                getString(R.string.weekday_sun),
                getString(R.string.weekday_mon),
                getString(R.string.weekday_tue),
                getString(R.string.weekday_wed),
                getString(R.string.weekday_thu),
                getString(R.string.weekday_fri),
                getString(R.string.weekday_sat)
        };   // Sun..Sat
        int[] vals = new int[7];
        String[] labs = new String[7];
        for (int i = 0; i < 7; i++) {
            long start = t0 - (6 - i) * day;
            int cnt = 0;
            for (Sms s : pays) if (s.time >= start && s.time < start + day) cnt++;
            vals[i] = cnt;
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(start + day / 2);
            labs[i] = names[c.get(Calendar.DAY_OF_WEEK) - 1];
        }
        chart.setData(vals, labs);

        String err = Prefs.lastError(this);
        boolean online = err.isEmpty() && System.currentTimeMillis() - Prefs.lastOk(this) < 180000;
        int dotColor = ContextCompat.getColor(this, online ? R.color.nx_mint : R.color.nx_error);
        dotStatus.setBackgroundTintList(ColorStateList.valueOf(dotColor));
        tvStatus.setText(getString(online ? R.string.status_online : R.string.status_offline));
        if (online != wasOnline) {
            wasOnline = online;
            if (online) {
                MotionHelper.stopBeaconPulse(beaconAnim, dotStatus);
                beaconAnim = MotionHelper.startBeaconPulse(dotStatus);
            } else {
                MotionHelper.stopBeaconPulse(beaconAnim, dotStatus);
                beaconAnim = null;
            }
        }

        String banner = "";
        if (!hasSms()) banner = getString(R.string.banner_sms_permission_missing);
        else if (Store.isIntegrityFailed()) banner = getString(R.string.banner_storage_integrity_failed);
        else if (!err.isEmpty()) banner = err;
        tvError.setVisibility(banner.isEmpty() ? View.GONE : View.VISIBLE);
        tvError.setText(banner);

        long ok = Prefs.lastOk(this);
        int n = 0;
        for (Project p : Projects.all(this)) if (p.active) n++;
        String syncPart = ok == 0L
                ? getString(R.string.sync_never)
                : getString(R.string.sync_last_at_fmt, Ui.ltr(this, Ui.time(this, ok)));
        String activeProjectsPart = getResources().getQuantityString(
                R.plurals.active_projects_plurals, n, Ui.count(this, n));
        tvLastSync.setText(getString(R.string.sync_last_summary_fmt, syncPart, activeProjectsPart));

        renderDbTelemetry();
    }

    private void renderDbTelemetry() {
        Store.Stats stats = Store.stats(this);
        if (tvDbTotal != null) {
            tvDbTotal.setText(getString(R.string.telemetry_total_stored_fmt, Ui.count(this, stats.totalStored)));
        }
        if (tvDbPending != null) {
            tvDbPending.setText(getString(R.string.telemetry_pending_queue_fmt, Ui.count(this, stats.pendingQueue)));
        }
        if (tvDbSynced != null) {
            tvDbSynced.setText(getString(R.string.telemetry_synced_fmt, Ui.count(this, stats.synced)));
        }
        if (tvDbBlocked != null) {
            tvDbBlocked.setText(getString(R.string.telemetry_blocked_fmt, Ui.count(this, stats.failedOrBlocked)));
        }
        if (tvDbBreakdown != null) {
            tvDbBreakdown.setText(getString(R.string.telemetry_breakdown_fmt,
                    Ui.count(this, stats.syncingCount),
                    Ui.count(this, stats.failedCount),
                    Ui.count(this, stats.ambiguousCount),
                    Ui.count(this, stats.unassignedCount)));
        }
        if (tvDbProviders != null) {
            tvDbProviders.setText(getString(R.string.telemetry_providers_fmt,
                    Ui.count(this, stats.bkashCount),
                    Ui.count(this, stats.nagadCount),
                    Ui.count(this, stats.rocketCount),
                    Ui.count(this, stats.manualCount)));
        }
        if (tvDbStorage != null) {
            int kb = (int) Math.max(1L, (stats.storageBytes + 512L) / 1024L);
            if (stats.storageBytes == 0L) kb = 0;
            tvDbStorage.setText(getString(R.string.telemetry_storage_fmt,
                    Ui.count(this, kb),
                    Ui.count(this, stats.cleanedCount)));
        }
        if (tvActiveIdentity != null) {
            Project firstActive = null;
            for (Project p : Projects.all(this)) {
                if (p.active && !Projects.isDeleted(this, p.id)) {
                    firstActive = p;
                    break;
                }
            }
            if (firstActive != null) {
                String projDisplay = !firstActive.canonicalProjectName.isEmpty()
                        ? firstActive.canonicalProjectName : firstActive.name;
                String readerDisplay = !firstActive.readerName.isEmpty()
                        ? firstActive.readerName : getString(R.string.reader_name_gap);
                tvActiveIdentity.setText(getString(R.string.telemetry_active_identity_fmt,
                        projDisplay,
                        readerDisplay,
                        firstActive.providerLabel(this),
                        Ui.count(this, firstActive.schemaVersion),
                        firstActive.schemaCheckStatus));
            } else {
                tvActiveIdentity.setText(R.string.sync_err_no_active_projects);
            }
        }
        if (tvWorkerState != null) {
            String workerLabel = localizedWorkerState(SyncWorker.getWorkerStatus(this));
            String netLabel = getString(isNetworkConnected() ? R.string.network_connected : R.string.network_disconnected);
            tvWorkerState.setText(getString(R.string.telemetry_worker_state_fmt, workerLabel, netLabel));
        }
    }

    private String localizedWorkerState(String raw) {
        if ("SYNCING".equals(raw)) return getString(R.string.worker_state_syncing);
        if ("SYNCED".equals(raw)) return getString(R.string.worker_state_synced);
        if ("RETRY_SCHEDULED".equals(raw)) return getString(R.string.worker_state_retry);
        if ("AUTH_BLOCKED".equals(raw) || "INTEGRITY_BLOCKED".equals(raw)) {
            return getString(R.string.worker_state_blocked);
        }
        return getString(R.string.worker_state_idle);
    }

    private boolean isNetworkConnected() {
        try {
            ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            Network net = cm.getActiveNetwork();
            if (net == null) return false;
            NetworkCapabilities caps = cm.getNetworkCapabilities(net);
            return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
        } catch (Exception e) {
            return false;
        }
    }

    private void updateBulkSelectionUi(int selectedCount) {
        if (bulkActionBar == null) return;
        bulkActionBar.setVisibility(adapter.isSelectionMode() ? View.VISIBLE : View.GONE);
        if (tvBulkSelected != null) {
            tvBulkSelected.setText(getString(R.string.bulk_selected_fmt, Ui.count(this, selectedCount)));
        }
    }

    private void handleRetryFailedAction() {
        int requeued = Store.retryFailedRecords(this, null);
        if (requeued > 0) {
            lastListSig = "";
            renderAll();
            SyncScheduler.enqueueImmediate(this);
            toast(getString(R.string.toast_retry_queued_fmt, Ui.count(this, requeued)));
            syncAsync(false);
        } else {
            toast(getString(R.string.toast_no_failed_to_retry));
        }
    }

    private void confirmSafeCleanup() {
        AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.confirm_safe_cleanup_title)
                .setMessage(R.string.confirm_safe_cleanup_message)
                .setPositiveButton(R.string.btn_safe_cleanup, (d, w) -> {
                    int cleaned = Store.runManualSafeCleanup(this);
                    lastListSig = "";
                    renderAll();
                    if (cleaned > 0) {
                        toast(getString(R.string.toast_safe_cleanup_done_fmt, Ui.count(this, cleaned)));
                    } else {
                        toast(getString(R.string.toast_safe_cleanup_none));
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
        GlowStyleHelper.styleDialog(dlg);
    }

    private List<Sms> filteredList() {
        String q = etSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        int chip = chipGroup.getCheckedChipId();
        List<Sms> out = new ArrayList<>();
        for (Sms s : Store.all(this)) {
            if (dashboardFilter.matches(this, s, q, chip)) {
                out.add(s);
            }
        }
        return out;
    }

    private void renderList() {
        Map<String, String> names = new HashMap<>();
        for (Project p : Projects.all(this)) names.put(p.id, p.name);
        List<Sms> list = filteredList();
        StringBuilder sig = new StringBuilder();
        for (Sms s : list) {
            sig.append(s.id).append(':').append(s.ownershipState).append(':')
                    .append(s.ownerProjectId).append(':').append(s.syncState).append(':')
                    .append(s.lifecycle).append(':').append(s.rawBodyCleaned).append(':')
                    .append(s.amount).append('|');
        }
        sig.append(names.toString()).append('|').append(dashboardFilter.signature());
        String sg = sig.toString();
        if (sg.equals(lastListSig)) return;
        lastListSig = sg;
        adapter.setNames(names);
        adapter.submit(list);
        tvCount.setText(getResources().getQuantityString(
                R.plurals.sms_count_plurals, list.size(), Ui.count(this, list.size())));
        boolean isEmpty = list.isEmpty();
        tvEmpty.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
        if (emptyStateContainer != null) {
            emptyStateContainer.setVisibility(isEmpty ? View.VISIBLE : View.GONE);
            if (isEmpty) MotionHelper.animatePageReveal(emptyStateContainer);
        }
    }

    private void renderSettings() {
        renderProjects();
        renderCloudAuthStatus();
        if (tvThemeValue != null) {
            tvThemeValue.setText(ThemeManager.label(this, ThemeManager.getStoredMode(this)));
        }
        renderLanguageBadges();
        if (swReducedMotion != null && swReducedMotion.isChecked() != Prefs.reducedMotion(this)) {
            swReducedMotion.setOnCheckedChangeListener(null);
            swReducedMotion.setChecked(Prefs.reducedMotion(this));
            swReducedMotion.setOnCheckedChangeListener(reducedMotionListener);
        }
        setPerm(stSms, hasSms(), getString(R.string.perm_badge_on), getString(R.string.perm_badge_allow));
        if (tvSmsScopeValue != null) {
            tvSmsScopeValue.setText(R.string.scope_payment_only);
        }
        setPerm(stBattery, batteryOk(), getString(R.string.perm_badge_unrestricted), getString(R.string.perm_badge_restricted));
        setPerm(stNotif, notifOk(), getString(R.string.perm_badge_on), getString(R.string.perm_badge_allow));

        if (swKeepAlive.isChecked() != Prefs.keepAlive(this)) {
            swKeepAlive.setOnCheckedChangeListener(null);
            swKeepAlive.setChecked(Prefs.keepAlive(this));
            swKeepAlive.setOnCheckedChangeListener(keepListener);
        }
        tvAbout.setText(R.string.about_text);
    }

    private void renderProjects() {
        List<Project> list = Projects.all(this);
        StringBuilder sig = new StringBuilder();
        for (Project p : list) {
            sig.append(p.id).append(p.name).append(p.canonicalProjectName)
                    .append(p.readerName).append(p.readerId).append(p.keyStatus).append(p.activationStatus)
                    .append(p.active).append(p.lastError)
                    .append(p.requiresReauth).append(p.slot).append(p.methods)
                    .append(p.schemaCheckStatus).append(p.schemaVersion).append(p.lastOk > 0).append('|');
        }
        String sg = sig.toString();
        if (sg.equals(lastProjSig)) return;
        lastProjSig = sg;
        projectList.removeAllViews();
        int idx = 0;
        for (final Project p : list) {
            View row = getLayoutInflater().inflate(R.layout.item_project, projectList, false);
            String titleName = !p.canonicalProjectName.isEmpty() ? p.canonicalProjectName : p.name;
            ((TextView) row.findViewById(R.id.tvPrjName)).setText(titleName);
            ((TextView) row.findViewById(R.id.tvPrjHost)).setText(
                    getString(R.string.sync_last_summary_fmt, p.providerLabel(this), p.maskedEndpoint(this)));
            TextView tvIdentity = row.findViewById(R.id.tvPrjIdentity);
            if (tvIdentity != null) {
                String readerLabel = !p.readerName.isEmpty()
                        ? p.readerName : getString(R.string.reader_name_gap);
                tvIdentity.setText(getString(R.string.project_identity_summary_fmt,
                        readerLabel,
                        p.keyStatus,
                        Ui.count(this, p.schemaVersion),
                        p.activationStatus));
            }
            ((TextView) row.findViewById(R.id.tvPrjFilter)).setText(p.filterText(this));
            TextView st = row.findViewById(R.id.tvPrjState);
            if (!p.active) {
                st.setText(R.string.project_state_off);
                Ui.pillRes(st, R.color.nx_text_muted, R.color.nx_neutral_surface);
            } else if (p.requiresReauth) {
                st.setText(R.string.project_state_reauth);
                Ui.pillRes(st, R.color.nx_error, R.color.nx_error_surface);
            } else if (!p.lastError.isEmpty()) {
                st.setText(p.lastError);
                Ui.pillRes(st, R.color.nx_error, R.color.nx_error_surface);
            } else if (p.lastOk > 0) {
                st.setText(R.string.project_state_connected);
                Ui.pillRes(st, R.color.nx_mint, R.color.nx_mint_surface);
            } else {
                st.setText(R.string.project_state_verifying);
                Ui.pillRes(st, R.color.nx_gold, R.color.nx_gold_surface);
            }
            row.setOnClickListener(v -> projectOptions(p));
            GlowStyleHelper.attachPressFeedback(row);
            NexoraTypography.applyToTree(row);
            projectList.addView(row);
            MotionHelper.animateRowEntrance(row, idx++);
        }
    }

    private void setPerm(TextView tv, boolean ok, String yes, String no) {
        tv.setText(ok ? yes : no);
        if (ok) GlowStyleHelper.styleGlowPill(tv, R.color.nx_mint, R.color.nx_mint_surface);
        else GlowStyleHelper.styleGlowPill(tv, R.color.nx_error, R.color.nx_error_surface);
    }

    private String ownershipLabel(Sms.OwnershipState state) {
        if (state == Sms.OwnershipState.ASSIGNED) return getString(R.string.ownership_assigned);
        if (state == Sms.OwnershipState.AMBIGUOUS) return getString(R.string.ownership_ambiguous);
        if (state == Sms.OwnershipState.LEGACY_UNVERIFIED) return getString(R.string.ownership_legacy_unverified);
        return getString(R.string.ownership_unassigned);
    }

    private void showDetails(final Sms s) {
        String status = SmsAdapter.stateLabel(this, s);

        Map<String, String> names = new HashMap<>();
        for (Project p : Projects.all(this)) names.put(p.id, p.name);

        StringBuilder sb = new StringBuilder();
        if (s.isPayment()) {
            sb.append(getString(R.string.detail_trx_line_fmt, Ui.ltr(this, s.trx)));
            sb.append(getString(R.string.detail_type_line_fmt,
                    DashboardDialogs.localizedTxType(this, s.transactionType),
                    "DEBIT".equalsIgnoreCase(s.direction) ? getString(R.string.tx_dir_debit) : getString(R.string.tx_dir_credit)));
            sb.append(getString(R.string.detail_source_line_fmt,
                    s.isManual() ? getString(R.string.tx_source_manual) : getString(R.string.tx_source_sms)));
            sb.append(getString(R.string.detail_amount_line_fmt, Ui.ltr(this, Ui.money(this, s.amount))));
        }
        if (s.from != null && !s.from.isEmpty()) {
            sb.append(getString(R.string.detail_sender_line_fmt, Ui.ltr(this, s.from)));
        }
        if (s.receiverNumber != null && !s.receiverNumber.isEmpty()) {
            sb.append(getString(R.string.detail_receiver_line_fmt, Ui.ltr(this, s.receiverNumber)));
        }
        if (s.accountNumber != null && !s.accountNumber.isEmpty()) {
            sb.append(getString(R.string.detail_account_line_fmt, Ui.ltr(this, s.accountNumber)));
        }
        if (s.balance >= 0.0) {
            sb.append(getString(R.string.detail_balance_line_fmt, Ui.ltr(this, Ui.money(this, s.balance))));
        }
        sb.append(getString(R.string.detail_time_line_fmt, Ui.ltr(this, Ui.time(this, s.time))));
        if (s.transactionAt > 0L) {
            sb.append(getString(R.string.detail_tx_time_line_fmt, Ui.ltr(this, Ui.time(this, s.transactionAt))));
        }
        String simLabel = s.slot == 0 ? getString(R.string.sim_unknown)
                : Ui.ltr(this, getString(R.string.sim_slot_fmt, s.slot));
        sb.append(getString(R.string.detail_sim_line_fmt, simLabel));
        sb.append(getString(R.string.detail_ownership_line_fmt, ownershipLabel(s.ownershipState)));
        sb.append(getString(R.string.detail_status_line_fmt, status));
        sb.append(getString(R.string.detail_cleaned_line_fmt,
                getString(s.rawBodyCleaned ? R.string.payload_cleaned_yes : R.string.payload_cleaned_no)));
        if (s.ownershipState == Sms.OwnershipState.ASSIGNED) {
            String n = names.get(s.ownerProjectId);
            sb.append(getString(R.string.detail_project_line_fmt,
                    n != null ? n : getString(R.string.project_deleted_fallback)));
        }

        MaterialAlertDialogBuilder b = new MaterialAlertDialogBuilder(this)
                .setTitle(Ui.methodName(s.method))
                .setMessage(sb.toString())
                .setNegativeButton(R.string.btn_close, null)
                .setNeutralButton(R.string.section_actions, (d, w) -> showTransactionActions(s));
        if (s.isPayment()) {
            b.setPositiveButton(R.string.btn_copy_trx, (d, w) -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("trx", s.trx));
                toast(getString(R.string.toast_copied));
            });
        }
        AlertDialog dlg = b.show();
        GlowStyleHelper.styleDialog(dlg);
    }

    private void showTransactionActions(final Sms s) {
        String[] actions = {
                getString(R.string.btn_edit),
                getString(R.string.btn_retry),
                getString(R.string.project_opt_delete)
        };
        AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(Ui.ltr(this, s.trx))
                .setItems(actions, (d, idx) -> {
                    if (idx == 0) {
                        DashboardDialogs.showEditTransactionDialog(this, s, () -> {
                            lastListSig = "";
                            renderAll();
                        });
                    } else if (idx == 1) {
                        Store.update(this, s.id, Sms::requeueForRetry);
                        lastListSig = "";
                        renderAll();
                        SyncScheduler.enqueueImmediate(this);
                        syncAsync(true);
                    } else {
                        DashboardDialogs.showDeleteRecordsDialog(
                                this, java.util.Collections.singletonList(s), () -> {
                                    lastListSig = "";
                                    renderAll();
                                });
                    }
                })
                .setNegativeButton(R.string.btn_cancel, null)
                .show();
        GlowStyleHelper.styleDialog(dlg);
    }

    // =====================================================================
    // Permissions
    private boolean hasSms() {
        return ContextCompat.checkSelfPermission(this, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED;
    }

    private boolean batteryOk() {
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        return pm != null && pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    private boolean notifOk() {
        return Build.VERSION.SDK_INT < 33
                || ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestSms() {
        if (hasSms()) {
            toast(getString(R.string.toast_sms_already_granted));
            return;
        }
        PrivacyDisclosures.showSmsDisclosure(this, () ->
                permLauncher.launch(new String[]{
                        Manifest.permission.RECEIVE_SMS,
                        Manifest.permission.READ_SMS,
                        Manifest.permission.READ_PHONE_STATE
                }));
    }

    private void requestNotif() {
        if (notifOk()) {
            toast(getString(R.string.toast_notif_already_granted));
            return;
        }
        PrivacyDisclosures.showBackgroundDisclosure(this, () ->
                permLauncher.launch(new String[]{Manifest.permission.POST_NOTIFICATIONS}));
    }

    private void requestBattery() {
        if (batteryOk()) {
            toast(getString(R.string.toast_battery_already_unrestricted));
            return;
        }
        PrivacyDisclosures.showBatteryDisclosure(this, this::launchBatteryOptimizationIntent);
    }

    private void launchBatteryOptimizationIntent() {
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        } catch (Exception e) {
            try { startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)); }
            catch (Exception e2) { openAppSettings(); }
        }
    }

    private void requestAllPermissions() {
        boolean needSmsGroup = !hasSms()
                || !SmsInbox.canRead(this)
                || ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED;
        List<String> need = new ArrayList<>();
        if (!hasSms()) need.add(Manifest.permission.RECEIVE_SMS);
        if (!SmsInbox.canRead(this)) need.add(Manifest.permission.READ_SMS);
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.READ_PHONE_STATE);
        if (!notifOk()) need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (!need.isEmpty()) {
            final String[] perms = need.toArray(new String[0]);
            if (needSmsGroup) {
                PrivacyDisclosures.showSmsDisclosure(this, () -> {
                    chainBattery = true;
                    permLauncher.launch(perms);
                });
            } else {
                PrivacyDisclosures.showBackgroundDisclosure(this, () -> {
                    chainBattery = true;
                    permLauncher.launch(perms);
                });
            }
        } else if (!batteryOk()) {
            requestBattery();
        } else {
            toast(getString(R.string.toast_all_perms_granted));
        }
    }

    private void showAutostartHelp() {
        AlertDialog dlg = new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.autostart_title)
                .setMessage(R.string.autostart_message)
                .setPositiveButton(R.string.btn_open_app_settings, (d, w) -> openAppSettings())
                .setNegativeButton(R.string.btn_close, null)
                .show();
        GlowStyleHelper.styleDialog(dlg);
    }

    private void openAppSettings() {
        startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())));
    }

    private void toast(String m) { Toast.makeText(this, m, Toast.LENGTH_SHORT).show(); }
}
