package com.magiii.televipnext.ui;

import android.app.Activity;
import android.app.Dialog;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.pm.Signature;
import android.content.pm.SigningInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import com.magiii.televipnext.BuildConfig;
import com.magiii.televipnext.core.i18n.Keys;
import com.magiii.televipnext.core.i18n.Translator;
import com.magiii.televipnext.design.material.SurfaceMaterial;
import com.magiii.televipnext.design.uikit.UiDesign;
import com.magiii.televipnext.updater.UpdateSessionStatusReceiver;
import com.magiii.televipnext.updater.UpdateVersion;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

import com.magiii.televipnext.core.utils.MainThread;
import com.magiii.televipnext.core.utils.AndroidHelpers;
/**
 * Module-process translucent installer Activity.
 * Receives either a granted FileProvider APK URI pre-downloaded in the host process
 * or falls back to downloading from the verified GitHub Release URL, validates SHA-256,
 * package name, and signing certificate, and invokes Android's package installer.
 */
public class UpdateInstallerActivity extends Activity {

    public static final String EXTRA_VERSION = "version";
    public static final String EXTRA_SHA256 = "sha256";
    public static final String EXTRA_DOWNLOAD_URL = "download_url";
    public static final String EXTRA_MSG_SIGN_MISMATCH = "msg_sign_mismatch";
    public static final String EXTRA_MSG_ALLOW_UNKNOWN = "msg_allow_unknown";
    public static final String EXTRA_MSG_DOWNLOADING = "msg_downloading";
    public static final String EXTRA_MSG_FAILED = "msg_failed";
    public static final String EXTRA_MSG_RESTRICTED_HINT = "msg_restricted_hint";
    public static final String EXTRA_UI_STYLE = "ui_style";
    public static final String EXTRA_LIGHT_THEME = "light_theme";

    private static final int REQ_UNKNOWN_SOURCES = 101;
    private static final int REQ_INSTALL = 102;
    private static final long MIN_APK_BYTES = 100L * 1024L;
    private static final long PENDING_STATE_TTL_MS = 5L * 60L * 1000L;

    private static final String STATE_PENDING_APK_PATH = "state_pending_apk_path";
    private static final String STATE_WAITING_UNKNOWN_PERM = "state_waiting_unknown_perm";
    private static final String PREFS_UPDATER_STATE = "TeleVipNext_UpdaterState";
    private static final String KEY_PENDING_APK_PATH = "pending_apk_path";
    private static final String KEY_PENDING_APK_TS = "pending_apk_ts";
    private static final String ACTION_INSTALL_SESSION_STATUS =
            "com.magiii.televipnext.INSTALL_SESSION_STATUS";
    private static final String EXTRA_SESSION_NONCE = "session_nonce";

    private static final OkHttpClient DOWNLOAD_HTTP = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(true)
            .build();

    private static final ConcurrentHashMap<String, WeakReference<UpdateInstallerActivity>> ACTIVE_SESSION_INSTANCES =
            new ConcurrentHashMap<>();

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private volatile Call activeCall;
    private volatile boolean processing = false;

    private File pendingApkFile;
    private boolean waitingUnknownSourcesPerm = false;
    private boolean waitingUnknownSourcesPaused = false;
    private boolean restoredPendingUnknownPerm = false;
    private boolean installLaunched = false;
    private boolean sessionFallbackUsed = false;
    private volatile int activeSessionId = -1;
    private final String sessionCallbackNonce = UUID.randomUUID().toString();
    private String expectedSha256;
    private String msgSignMismatch;
    private String msgAllowUnknown;
    private String msgDownloading;
    private String msgFailed;
    private String msgRestrictedHint;
    private SurfaceMaterial surfaceMaterial = SurfaceMaterial.CLEAN;
    private Boolean lightThemeOverride;
    private Dialog progressDialog;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        overridePendingTransition(0, 0);
        ACTIVE_SESSION_INSTANCES.put(sessionCallbackNonce, new WeakReference<>(this));
        initMessagesFromIntent(getIntent());

        Intent incoming = getIntent();
        if (savedInstanceState != null) {
            String savedPath = savedInstanceState.getString(STATE_PENDING_APK_PATH);
            if (savedPath != null && !savedPath.isEmpty()) {
                pendingApkFile = new File(savedPath);
            }
            waitingUnknownSourcesPerm = savedInstanceState.getBoolean(STATE_WAITING_UNKNOWN_PERM, false);
        } else {
            File persisted = readPersistedPendingApk();
            boolean hasFreshInput = incoming != null
                    && (incoming.getData() != null
                    || trimToNull(incoming.getStringExtra(EXTRA_DOWNLOAD_URL)) != null);
            if (persisted != null && !hasFreshInput) {
                pendingApkFile = persisted;
                waitingUnknownSourcesPerm = true;
            }
        }

        if (waitingUnknownSourcesPerm && pendingApkFile != null && pendingApkFile.isFile()) {
            restoredPendingUnknownPerm = true;
            return;
        }
        waitingUnknownSourcesPerm = false;
        handleIncomingIntent(incoming);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (pendingApkFile != null) {
            outState.putString(STATE_PENDING_APK_PATH, pendingApkFile.getAbsolutePath());
        }
        outState.putBoolean(STATE_WAITING_UNKNOWN_PERM, waitingUnknownSourcesPerm);
    }

    @Override
    protected void onPause() {
        if (waitingUnknownSourcesPerm && !installLaunched) {
            waitingUnknownSourcesPaused = true;
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (waitingUnknownSourcesPerm && !installLaunched
                && (waitingUnknownSourcesPaused || restoredPendingUnknownPerm)) {
            waitingUnknownSourcesPerm = false;
            waitingUnknownSourcesPaused = false;
            restoredPendingUnknownPerm = false;
            File candidate = pendingApkFile != null ? pendingApkFile : readPersistedPendingApk();
            clearPersistedPendingApk();
            if (getPackageManager().canRequestPackageInstalls()
                    && candidate != null && candidate.isFile()) {
                launchSystemInstaller(candidate);
            } else {
                showRestrictedSettingsFallbackAndFinish();
            }
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (!processing && !waitingUnknownSourcesPerm) {
            abandonActiveSessionQuietly();
            installLaunched = false;
            sessionFallbackUsed = false;
            handleIncomingIntent(intent);
        }
    }

    @Override
    protected void onDestroy() {
        ACTIVE_SESSION_INSTANCES.remove(sessionCallbackNonce);
        dismissProgressDialog();
        if (!waitingUnknownSourcesPerm && !installLaunched) {
            abandonActiveSessionQuietly();
        }
        Call call = activeCall;
        if (call != null) {
            call.cancel();
        }
        executor.shutdownNow();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_UNKNOWN_SOURCES) {
            waitingUnknownSourcesPerm = false;
            waitingUnknownSourcesPaused = false;
            restoredPendingUnknownPerm = false;
            File candidate = pendingApkFile != null ? pendingApkFile : readPersistedPendingApk();
            clearPersistedPendingApk();
            if (getPackageManager().canRequestPackageInstalls()
                    && candidate != null
                    && candidate.isFile()) {
                if (!installLaunched) {
                    launchSystemInstaller(candidate);
                }
            } else {
                showRestrictedSettingsFallbackAndFinish();
            }
        } else if (requestCode == REQ_INSTALL) {
            clearPersistedPendingApk();
            finishSilently();
        }
    }

    private void showRestrictedSettingsFallbackAndFinish() {
        if (!isFinishing() && !isDestroyed()) {
            Toast.makeText(this,
                    msgAllowUnknown + " " + msgRestrictedHint,
                    Toast.LENGTH_LONG).show();
            String fallbackUrl = getIntent() != null ? trimToNull(getIntent().getStringExtra(EXTRA_DOWNLOAD_URL)) : null;
            if (UpdateVersion.isAllowedDownloadUrl(fallbackUrl)) {
                try {
                    Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl));
                    browserIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(browserIntent);
                } catch (Throwable ignored) {}
            }
        }
        finishSilently();
    }

    private void initMessagesFromIntent(Intent intent) {
        msgSignMismatch = nonEmptyOr(intent != null ? intent.getStringExtra(EXTRA_MSG_SIGN_MISMATCH) : null,
                Translator.getOrDefault(Keys.UpdateSignatureMismatch, "APK signature does not match this app"));
        msgAllowUnknown = nonEmptyOr(intent != null ? intent.getStringExtra(EXTRA_MSG_ALLOW_UNKNOWN) : null,
                Translator.getOrDefault(Keys.UpdateAllowUnknownSources, "Please allow installing updates from TeleVip Next"));
        msgDownloading = nonEmptyOr(intent != null ? intent.getStringExtra(EXTRA_MSG_DOWNLOADING) : null,
                Translator.getOrDefault(Keys.UpdateDownloading, "Downloading update..."));
        msgFailed = nonEmptyOr(intent != null ? intent.getStringExtra(EXTRA_MSG_FAILED) : null,
                Translator.getOrDefault(Keys.UpdatePrepareFailed, "Failed to prepare update package"));
        msgRestrictedHint = nonEmptyOr(intent != null ? intent.getStringExtra(EXTRA_MSG_RESTRICTED_HINT) : null,
                Translator.getOrDefault(Keys.UpdateRestrictedSettingsHint, "(Settings -> Apps -> ⋮ -> Allow restricted settings)"));
        surfaceMaterial = SurfaceMaterial.fromId(intent != null ? intent.getIntExtra(EXTRA_UI_STYLE, SurfaceMaterial.CLEAN.id) : SurfaceMaterial.CLEAN.id);
        lightThemeOverride = (intent != null && intent.hasExtra(EXTRA_LIGHT_THEME))
                ? intent.getBooleanExtra(EXTRA_LIGHT_THEME, true)
                : null;
    }

    private void handleIncomingIntent(Intent intent) {
        if (intent == null) {
            finishSilently();
            return;
        }

        String version = intent.getStringExtra(EXTRA_VERSION);
        expectedSha256 = trimToNull(intent.getStringExtra(EXTRA_SHA256));
        String downloadUrl = trimToNull(intent.getStringExtra(EXTRA_DOWNLOAD_URL));
        Uri sourceUri = intent.getData();
        initMessagesFromIntent(intent);

        if (sourceUri == null && !UpdateVersion.isAllowedDownloadUrl(downloadUrl)) {
            finishSilently();
            return;
        }
        if (downloadUrl != null && !UpdateVersion.isAllowedDownloadUrl(downloadUrl)) {
            finishSilently();
            return;
        }

        File updatesDir = new File(getCacheDir(), "updates");
        if (!updatesDir.exists() && !updatesDir.mkdirs()) {
            showToastAndFinish(msgFailed);
            return;
        }
        File targetApk = new File(updatesDir,
                "TeleVip-Next-" + UpdateVersion.sanitizeVersionToken(version) + ".apk");

        processing = true;
        if (sourceUri == null && !targetApk.exists()) {
            showProgressDialog(msgDownloading);
        }

        executor.execute(() -> {
            try {
                boolean ready = false;
                if (verifyCandidateFile(targetApk)) {
                    ready = true;
                } else {
                    deleteQuietly(targetApk);
                    if (sourceUri != null && copyFromUri(sourceUri, targetApk, updatesDir)) {
                        ready = true;
                    } else if (UpdateVersion.isAllowedDownloadUrl(downloadUrl)
                            && downloadFromUrl(downloadUrl, targetApk, updatesDir)) {
                        ready = true;
                    }
                }

                if (!ready) {
                    if (!isDestroyed() && !isFinishing()) {
                        MainThread.post(() -> {
                            dismissProgressDialog();
                            showToastAndFinish(msgFailed);
                        });
                    }
                    return;
                }

                pruneOtherApks(updatesDir, targetApk);
                MainThread.post(() -> {
                    dismissProgressDialog();
                    processing = false;
                    launchSystemInstaller(targetApk);
                });
            } catch (SignatureMismatchException e) {
                deleteQuietly(targetApk);
                MainThread.post(() -> {
                    dismissProgressDialog();
                    showToastAndFinish(msgSignMismatch);
                });
            } catch (Throwable t) {
                deleteQuietly(targetApk);
                MainThread.post(() -> {
                    dismissProgressDialog();
                    showToastAndFinish(msgFailed);
                });
            }
        });
    }

    private boolean copyFromUri(Uri uri, File targetApk, File updatesDir) throws SignatureMismatchException {
        // Keep the .apk suffix so PackageManager.getPackageArchiveInfo() works on Android 11+.
        File staging = new File(updatesDir, ".tmp-" + targetApk.getName());
        deleteQuietly(staging);
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return false;
            try (FileOutputStream out = new FileOutputStream(staging)) {
                byte[] buf = new byte[16 * 1024];
                int read;
                while ((read = in.read(buf)) != -1) {
                    out.write(buf, 0, read);
                }
                out.flush();
            }
            if (!verifyCandidateFile(staging)) {
                deleteQuietly(staging);
                return false;
            }
            return moveIntoPlace(staging, targetApk);
        } catch (SignatureMismatchException e) {
            deleteQuietly(staging);
            throw e;
        } catch (Throwable ignored) {
            deleteQuietly(staging);
            return false;
        }
    }

    private boolean downloadFromUrl(String url, File targetApk, File updatesDir) throws SignatureMismatchException {
        if (!UpdateVersion.isAllowedDownloadUrl(url)) {
            return false;
        }
        File staging = new File(updatesDir, ".tmp-" + targetApk.getName());
        deleteQuietly(staging);

        MainThread.post(() -> showProgressDialog(msgDownloading));

        Request request = new Request.Builder()
                .url(url)
                .header("User-Agent", "TeleVip-Next/" + BuildConfig.VERSION_NAME)
                .build();

        Call call = DOWNLOAD_HTTP.newCall(request);
        activeCall = call;
        try (Response response = call.execute()) {
            if (!response.isSuccessful()) return false;
            ResponseBody body = response.body();
            if (body == null) return false;

            try (InputStream in = body.byteStream(); FileOutputStream out = new FileOutputStream(staging)) {
                byte[] buf = new byte[16 * 1024];
                int read;
                while ((read = in.read(buf)) != -1) {
                    out.write(buf, 0, read);
                }
                out.flush();
            }

            if (!verifyCandidateFile(staging)) {
                deleteQuietly(staging);
                return false;
            }
            return moveIntoPlace(staging, targetApk);
        } catch (SignatureMismatchException e) {
            deleteQuietly(staging);
            throw e;
        } catch (Throwable ignored) {
            deleteQuietly(staging);
            return false;
        } finally {
            activeCall = null;
        }
    }

    private boolean verifyCandidateFile(File apkFile) throws SignatureMismatchException {
        if (apkFile == null || !apkFile.isFile() || apkFile.length() < MIN_APK_BYTES) {
            return false;
        }
        if (expectedSha256 != null && expectedSha256.length() == 64) {
            String actualSha = computeFileSha256(apkFile);
            if (actualSha == null || !expectedSha256.equalsIgnoreCase(actualSha)) {
                return false;
            }
        }
        PackageManager pm = getPackageManager();
        int flags = PackageManager.GET_SIGNING_CERTIFICATES;
        PackageInfo archiveInfo = pm.getPackageArchiveInfo(apkFile.getAbsolutePath(), flags);
        if (archiveInfo == null || !getPackageName().equals(archiveInfo.packageName)) {
            return false;
        }
        Set<String> installedCerts = extractCertHashes(getInstalledPackageInfo(pm, flags));
        Set<String> candidateCerts = extractCertHashes(archiveInfo);
        if (installedCerts.isEmpty() || candidateCerts.isEmpty() || !installedCerts.equals(candidateCerts)) {
            throw new SignatureMismatchException();
        }
        return true;
    }

    private PackageInfo getInstalledPackageInfo(PackageManager pm, int flags) {
        try {
            return pm.getPackageInfo(getPackageName(), flags);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Set<String> extractCertHashes(PackageInfo info) {
        Set<String> hashes = new HashSet<>();
        if (info == null) return hashes;
        SigningInfo si = info.signingInfo;
        if (si != null) {
            Signature[] signers = si.hasMultipleSigners()
                    ? si.getApkContentsSigners()
                    : si.getSigningCertificateHistory();
            addSignatureHashes(hashes, signers);
        }
        return hashes;
    }

    private static void addSignatureHashes(Set<String> out, Signature[] signatures) {
        if (signatures == null) return;
        for (Signature sig : signatures) {
            if (sig == null) continue;
            String hash = sha256Hex(sig.toByteArray());
            if (hash != null) out.add(hash);
        }
    }

    private void launchSystemInstaller(File apkFile) {
        if (isFinishing() || isDestroyed() || apkFile == null || !apkFile.isFile()) return;
        pendingApkFile = apkFile;
        if (!getPackageManager().canRequestPackageInstalls()) {
            waitingUnknownSourcesPerm = true;
            persistPendingApk(apkFile);
            Toast.makeText(this, msgAllowUnknown, Toast.LENGTH_LONG).show();
            try {
                Intent perm = new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName()));
                startActivityForResult(perm, REQ_UNKNOWN_SOURCES);
            } catch (Throwable t) {
                waitingUnknownSourcesPerm = false;
                clearPersistedPendingApk();
                showToastAndFinish(msgFailed);
            }
            return;
        }

        installLaunched = true;
        clearPersistedPendingApk();
        launchViaPackageInstallerSession(apkFile);
    }

    private void launchViaPackageInstallerSession(File apkFile) {
        abandonActiveSessionQuietly();
        pendingApkFile = apkFile;
        executor.execute(() -> {
            PackageInstaller.Session session = null;
            int sessionId = -1;
            try {
                PackageInstaller pi = getPackageManager().getPackageInstaller();
                PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                        PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(getPackageName());
                params.setSize(apkFile.length());

                sessionId = pi.createSession(params);
                activeSessionId = sessionId;
                session = pi.openSession(sessionId);

                try (InputStream in = new FileInputStream(apkFile);
                     OutputStream out = session.openWrite("base.apk", 0, apkFile.length())) {
                    byte[] buf = new byte[32 * 1024];
                    int read;
                    while ((read = in.read(buf)) != -1) {
                        out.write(buf, 0, read);
                    }
                    session.fsync(out);
                }

                Intent statusIntent = buildSessionStatusIntent(this, sessionCallbackNonce);
                int piFlags = PendingIntent.FLAG_UPDATE_CURRENT
                        | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? PendingIntent.FLAG_MUTABLE : 0);
                PendingIntent sender = PendingIntent.getBroadcast(this, sessionId, statusIntent, piFlags);
                session.commit(sender.getIntentSender());
                session.close();
                session = null;
            } catch (Throwable t) {
                if (session != null) {
                    try { session.abandon(); } catch (Throwable ignored) {}
                    try { session.close(); } catch (Throwable ignored) {}
                } else if (sessionId >= 0) {
                    try { getPackageManager().getPackageInstaller().abandonSession(sessionId); } catch (Throwable ignored) {}
                }
                MainThread.post(() -> launchViaActionView(apkFile));
            }
        });
    }

    public static Intent buildSessionStatusIntent(Context context, String nonce) {
        Intent statusIntent = new Intent(context, UpdateSessionStatusReceiver.class);
        statusIntent.setAction(ACTION_INSTALL_SESSION_STATUS);
        statusIntent.putExtra(EXTRA_SESSION_NONCE, nonce);
        return statusIntent;
    }

    public static void onSessionStatusBroadcast(Intent intent) {
        if (intent == null || !ACTION_INSTALL_SESSION_STATUS.equals(intent.getAction())) {
            return;
        }
        String nonce = intent.getStringExtra(EXTRA_SESSION_NONCE);
        if (nonce == null || nonce.isEmpty()) {
            return;
        }
        WeakReference<UpdateInstallerActivity> ref = ACTIVE_SESSION_INSTANCES.get(nonce);
        UpdateInstallerActivity act = ref != null ? ref.get() : null;
        if (act == null || act.isFinishing() || act.isDestroyed()) {
            return;
        }
        MainThread.runOrPost(() -> {
            if (!act.isFinishing() && !act.isDestroyed()) {
                act.handleSessionStatusIntent(intent);
            }
        });
    }

    private void handleSessionStatusIntent(Intent intent) {
        if (intent == null || !ACTION_INSTALL_SESSION_STATUS.equals(intent.getAction())) {
            return;
        }
        int receivedSession = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1);
        if (activeSessionId < 0
                || receivedSession != activeSessionId
                || !sessionCallbackNonce.equals(intent.getStringExtra(EXTRA_SESSION_NONCE))) {
            return;
        }
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            if (isFinishing() || isDestroyed()) return;
            @SuppressWarnings("deprecation")
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (isTrustedInstallerConfirmIntent(confirm)) {
                try {
                    startActivity(confirm);
                    return;
                } catch (Throwable ignored) {}
            }
            fallbackToActionViewOnce(pendingApkFile);
        } else if (status == PackageInstaller.STATUS_SUCCESS
                || status == PackageInstaller.STATUS_FAILURE_ABORTED) {
            clearPersistedPendingApk();
            finishSilently();
        } else if (status == PackageInstaller.STATUS_FAILURE_CONFLICT
                || status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE) {
            clearPersistedPendingApk();
            showToastAndFinish(msgSignMismatch);
        } else {
            fallbackToActionViewOnce(pendingApkFile);
        }
    }

    private boolean isTrustedInstallerConfirmIntent(Intent confirm) {
        if (confirm == null) return false;
        int grantFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        if ((confirm.getFlags() & grantFlags) != 0) return false;
        ResolveInfo ri = getPackageManager().resolveActivity(confirm, 0);
        if (ri == null || ri.activityInfo == null || ri.activityInfo.applicationInfo == null) {
            return false;
        }
        if (getPackageName().equals(ri.activityInfo.packageName)) return false;
        int flags = ri.activityInfo.applicationInfo.flags;
        return (flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0;
    }

    private void fallbackToActionViewOnce(File apkFile) {
        if (!sessionFallbackUsed && apkFile != null && apkFile.isFile()) {
            sessionFallbackUsed = true;
            launchViaActionView(apkFile);
        } else {
            showToastAndFinish(msgFailed);
        }
    }

    private void abandonActiveSessionQuietly() {
        int id = activeSessionId;
        activeSessionId = -1;
        if (id >= 0) {
            try {
                getPackageManager().getPackageInstaller().abandonSession(id);
            } catch (Throwable ignored) {}
        }
    }

    private void launchViaActionView(File apkFile) {
        if (isFinishing() || isDestroyed() || apkFile == null || !apkFile.isFile()) return;
        try {
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".fileprovider", apkFile);
            Intent install = new Intent(Intent.ACTION_VIEW);
            install.setDataAndType(uri, "application/vnd.android.package-archive");
            install.setClipData(ClipData.newRawUri("televipnext_update", uri));
            install.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            install.putExtra(Intent.EXTRA_RETURN_RESULT, true);
            try {
                startActivityForResult(install, REQ_INSTALL);
            } catch (Throwable firstErr) {
                Intent fallback = new Intent(Intent.ACTION_VIEW);
                fallback.setDataAndType(uri, "application/vnd.android.package-archive");
                fallback.setClipData(ClipData.newRawUri("televipnext_update", uri));
                fallback.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(fallback);
                finishSilently();
            }
        } catch (Throwable t) {
            showToastAndFinish(msgFailed);
        }
    }

    private void persistPendingApk(File apkFile) {
        if (apkFile == null) return;
        try {
            SharedPreferences sp = getSharedPreferences(PREFS_UPDATER_STATE, MODE_PRIVATE);
            sp.edit()
                    .putString(KEY_PENDING_APK_PATH, apkFile.getAbsolutePath())
                    .putLong(KEY_PENDING_APK_TS, System.currentTimeMillis())
                    .apply();
        } catch (Throwable ignored) {}
    }

    private File readPersistedPendingApk() {
        try {
            SharedPreferences sp = getSharedPreferences(PREFS_UPDATER_STATE, MODE_PRIVATE);
            String path = sp.getString(KEY_PENDING_APK_PATH, null);
            long ts = sp.getLong(KEY_PENDING_APK_TS, 0L);
            if (path == null || path.isEmpty()) return null;
            if (System.currentTimeMillis() - ts > PENDING_STATE_TTL_MS) {
                clearPersistedPendingApk();
                return null;
            }
            File f = new File(path);
            return f.isFile() ? f : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private void clearPersistedPendingApk() {
        try {
            SharedPreferences sp = getSharedPreferences(PREFS_UPDATER_STATE, MODE_PRIVATE);
            sp.edit().remove(KEY_PENDING_APK_PATH).remove(KEY_PENDING_APK_TS).apply();
        } catch (Throwable ignored) {}
    }

    private void showProgressDialog(String message) {
        if (isFinishing() || isDestroyed() || progressDialog != null) return;
        try {
            Dialog d = new Dialog(this);
            d.requestWindowFeature(Window.FEATURE_NO_TITLE);
            d.setCancelable(false);

            LinearLayout box = new LinearLayout(this);
            box.setOrientation(LinearLayout.HORIZONTAL);
            box.setGravity(Gravity.CENTER_VERTICAL);
            int pad = dp(20);
            box.setPadding(pad, dp(16), pad, dp(16));

            boolean night = (getResources().getConfiguration().uiMode
                    & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
            boolean light = lightThemeOverride != null ? lightThemeOverride : !night;
            UiDesign.Palette p = UiDesign.Palette.of(light, surfaceMaterial);
            box.setBackground(UiDesign.createDialogDrawable(p, dp(p.dialogRadiusDp)));
            box.setClipToOutline(true);

            ProgressBar pb = new ProgressBar(this);
            pb.setIndeterminateTintList(ColorStateList.valueOf(p.accentBlue));
            LinearLayout.LayoutParams pbLp = new LinearLayout.LayoutParams(dp(26), dp(26));
            pbLp.rightMargin = dp(14);
            box.addView(pb, pbLp);

            TextView tv = new TextView(this);
            tv.setText(message);
            tv.setTextColor(p.textPrimary);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            box.addView(tv);

            d.setContentView(box);
            if (d.getWindow() != null) {
                d.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }
            d.show();
            progressDialog = d;
        } catch (Throwable ignored) {}
    }

    private void dismissProgressDialog() {
        if (progressDialog != null) {
            try {
                if (progressDialog.isShowing()) progressDialog.dismiss();
            } catch (Throwable ignored) {}
            progressDialog = null;
        }
    }

    private void showToastAndFinish(String msg) {
        if (!isFinishing() && !isDestroyed()) {
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
        }
        finishSilently();
    }

    private void finishSilently() {
        processing = false;
        if (!isFinishing()) {
            finish();
            overridePendingTransition(0, 0);
        }
    }

    public static boolean moveIntoPlace(File part, File target) {
        if (target.exists() && !target.delete()) {
            return false;
        }
        return part.renameTo(target);
    }

    public static void pruneOtherApks(File dir, File keep) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (!f.equals(keep)) {
                deleteQuietly(f);
            }
        }
    }

    private static void deleteQuietly(File file) {
        if (file != null && file.exists()) {
            //noinspection ResultOfMethodCallIgnored
            file.delete();
        }
    }

    public static String computeFileSha256(File file) {
        try (InputStream in = new FileInputStream(file)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[16 * 1024];
            int read;
            while ((read = in.read(buf)) != -1) {
                md.update(buf, 0, read);
            }
            return toHex(md.digest());
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return toHex(md.digest(bytes));
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format(Locale.ROOT, "%02x", b & 0xff));
        }
        return sb.toString();
    }

    private static String trimToNull(String s) {
        if (s == null) return null;
        String trimmed = s.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String nonEmptyOr(String s, String fallback) {
        String t = trimToNull(s);
        return t != null ? t : fallback;
    }

    private int dp(float v) {
        return AndroidHelpers.dp(this, v);
    }

    private static final class SignatureMismatchException extends Exception {}
}
