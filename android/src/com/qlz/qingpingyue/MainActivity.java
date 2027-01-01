package com.qlz.qingpingyue;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentValues;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.Context;
import android.content.BroadcastReceiver;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Build.VERSION;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.webkit.WebViewClient;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;
import java.util.Set;

// build-tag: v1.9.8.9.3-20270101
public class MainActivity extends Activity {

    private static final String LIVE = "https://yuzhi1003.github.io/qlz-data/index.html";
    private static final String LOCAL = "https://qlz.local/index.html";

    private WebView web;
    private ValueCallback<Uri[]> filePathCallback;
    private static final int REQ_FILE = 1001;
    private boolean fellBack = false;
    private boolean loadedOk = false;
    private final Handler main = new Handler(Looper.getMainLooper());

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        web = new WebView(this);
        setContentView(web);

        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setAllowFileAccess(true);
        s.setAllowContentAccess(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_ALWAYS_ALLOW);

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                String scheme = u.getScheme() == null ? "" : u.getScheme();
                String host = u.getHost() == null ? "" : u.getHost();
                if ("qlz.local".equals(host)) return false;
                if ("yuzhi1003.github.io".equals(host)) return false;
                if (scheme.startsWith("http") || scheme.startsWith("mailto") || scheme.startsWith("tel")) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, u)); } catch (Exception e) { }
                    return true;
                }
                return false;
            }

            @Override
            public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (r.isForMainFrame() && !fellBack) {
                    fellBack = true;
                    v.loadUrl(LOCAL);
                }
            }

            @Override
            public void onReceivedHttpError(WebView v, WebResourceRequest r, WebResourceResponse resp) {
                try {
                    if (r.isForMainFrame() && resp != null && resp.getStatusCode() >= 400 && !fellBack) {
                        fellBack = true;
                        v.loadUrl(LOCAL);
                    }
                } catch (Exception e) { }
            }

            @Override
            public void onPageFinished(WebView v, String url) {
                if (url != null && url.indexOf("qlz.local") < 0) loadedOk = true;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("qlz.local".equals(u.getHost())) {
                    String path = u.getPath() == null ? "/index.html" : u.getPath();
                    if (path.startsWith("/")) path = path.substring(1);
                    if (path.isEmpty()) path = "index.html";
                    try {
                        InputStream in = getAssets().open(path);
                        String mime = path.endsWith(".js") ? "application/javascript"
                                : path.endsWith(".css") ? "text/css"
                                : path.endsWith(".png") ? "image/png"
                                : path.endsWith(".webp") ? "image/webp"
                                : path.endsWith(".mp3") ? "audio/mpeg"
                                : "text/html";
                        return new WebResourceResponse(mime, "utf-8", in);
                    } catch (IOException e) {
                        return null;
                    }
                }
                return null;
            }
        });

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, ValueCallback<Uri[]> cb,
                                             FileChooserParams params) {
                filePathCallback = cb;
                try {
                    Intent i = params.createIntent();
                    i.addCategory(Intent.CATEGORY_OPENABLE);
                    startActivityForResult(i, REQ_FILE);
                } catch (Exception e) {
                    filePathCallback = null;
                    return false;
                }
                return true;
            }
        });

        web.setDownloadListener(new android.webkit.DownloadListener() {
            @Override
            public void onDownloadStart(String url, String ua, String cd, String mime, long len) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) { }
            }
        });

        web.addJavascriptInterface(new Bridge(), "QLZNative");
        ensureChannel();
        web.loadUrl(LOCAL);   // 先开随包的那份，秒开；数据自会向云端取新
        // 网络慢到一直不出页面，也别一直白屏
        main.postDelayed(new Runnable() {
            @Override public void run() {
                if (!loadedOk && !fellBack && web != null) { fellBack = true; web.loadUrl(LOCAL); }
            }
        }, 15000);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        if (req == REQ_FILE) {
            Uri[] out = null;
            if (res == RESULT_OK && data != null) {
                if (data.getData() != null) out = new Uri[]{data.getData()};
                else if (data.getClipData() != null) {
                    int n = data.getClipData().getItemCount();
                    out = new Uri[n];
                    for (int i = 0; i < n; i++) out[i] = data.getClipData().getItemAt(i).getUri();
                }
            }
            if (filePathCallback != null) {
                filePathCallback.onReceiveValue(out);
                filePathCallback = null;
            }
            return;
        }
        super.onActivityResult(req, res, data);
    }

    private void handleBack() {
        if (web == null) { finish(); return; }
        web.evaluateJavascript(
            "(function(){try{return (typeof window.qlzBack==='function' && window.qlzBack())?'1':'0';}catch(err){return '0';}})()",
            new ValueCallback<String>() {
                @Override
                public void onReceiveValue(String value) {
                    boolean handled = value != null && value.indexOf('1') > -1;
                    if (handled) return;
                    if (web != null && web.canGoBack()) web.goBack();
                    else finish();
                }
            });
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_BACK) { handleBack(); return true; }
        return super.onKeyDown(code, e);
    }

    @Override
    public void onBackPressed() { handleBack(); }

    /* ---------- 原生桥：通知 / 备份 ---------- */
    public class Bridge {
        @JavascriptInterface
        public void notifyMsg(String title, String body, int count) {
            pushNotify(title, body, count);
        }
        @JavascriptInterface
        public void saveBackup(String name, String content) {
            writeBackup(name, content);
        }
        @JavascriptInterface
        public String platform() { return "android"; }

        @JavascriptInterface
        public String version() {
            try {
                PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
                return pi.versionName + "|" + pi.versionCode;
            } catch (Exception e) { return "|0"; }
        }

        @JavascriptInterface
        public void speak(final String s) {
            if (s == null || s.length() == 0) { return; }
            runOnUiThread(new Runnable() { @Override public void run() { say(s); } });
        }

        @JavascriptInterface
        public void stopSpeak() {
            runOnUiThread(new Runnable() { @Override public void run() {
                try { if (tts != null) tts.stop(); } catch (Exception e) { }
            }});
        }

        @JavascriptInterface
        public String voiceList() {
            try {
                if (tts == null) { initTts(); return "[]"; }
                if (!ttsReady) { return "[]"; }
                if (zhVoices == null) { buildVoices(); }
                StringBuilder sb = new StringBuilder("[");
                for (int i = 0; i < zhVoices.length; i++) {
                    Voice v = zhVoices[i];
                    boolean fem = false;
                    try { fem = v.getFeatures() != null && v.getFeatures().contains("female"); } catch (Exception e) { }
                    if (i > 0) { sb.append(","); }
                    sb.append("{\"i\":").append(i)
                      .append(",\"n\":\"").append(jesc(v.getName())).append("\"")
                      .append(",\"q\":").append(v.getQuality())
                      .append(",\"f\":").append(fem).append("}");
                }
                return sb.append("]").toString();
            } catch (Exception e) { return "[]"; }
        }

        @JavascriptInterface
        public String currentVoice() {
            try { if (tts != null && zhVoices != null && tts.getVoice() != null) { return tts.getVoice().getName(); } } catch (Exception e) { }
            return wantVoice == null ? "" : wantVoice;
        }

        @JavascriptInterface
        public void pickVoice(final int idx) {
            runOnUiThread(new Runnable() { @Override public void run() {
                try {
                    if (tts == null) { initTts(); return; }
                    if (!ttsReady) { return; }
                    if (zhVoices == null) { buildVoices(); }
                    if (zhVoices == null || idx < 0 || idx >= zhVoices.length) { return; }
                    Voice v = zhVoices[idx];
                    tts.setVoice(v);
                    wantVoice = v.getName();
                    getSharedPreferences("qh", 0).edit().putString("voice", wantVoice).commit();
                    tts.setSpeechRate(0.86f);
                    tts.setPitch(1.0f);
                    tts.stop();
                    tts.speak("东风夜放花千树，更吹落、星如雨。", TextToSpeech.QUEUE_FLUSH, null, "qh");
                } catch (Exception e) { toastOnUi("这个声音用不了"); }
            }});
        }

        @JavascriptInterface
        public void installApk(final String url) {
            if (url == null || !url.startsWith("https://")) { toastOnUi("地址不对"); return; }
            lastUrl = url;
            toastOnUi("正在取新册页…");
            new Thread(new Runnable() { @Override public void run() {
                InputStream in1 = null;
                try {
                    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                    c.setInstanceFollowRedirects(true);
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(60000);
                    c.connect();
                    if (c.getResponseCode() != 200) { toastOnUi("取不到（" + c.getResponseCode() + "）"); return; }
                    File out = new File(getCacheDir(), "update.apk");
                    InputStream in = c.getInputStream();
                    FileOutputStream os = new FileOutputStream(out);
                    byte[] buf = new byte[32768];
                    int n; long total = 0;
                    while ((n = in.read(buf)) > 0) { os.write(buf, 0, n); total += n; }
                    os.close(); in.close();
                    if (out.length() < 100000) { toastOnUi("包不完整，稍后再试"); return; }
                    final String path = out.getAbsolutePath();
                    runOnUiThread(new Runnable() { @Override public void run() { sessionInstall(path); } });
                } catch (Exception e) {
                    toastOnUi("下载失败：" + e.getMessage());
                }
            }}).start();
        }
    }

    private BroadcastReceiver installRx = null;

    private void sessionInstall(final String path) {
        try {
            if (VERSION.SDK_INT < 21) { openInBrowser(); return; }
            if (VERSION.SDK_INT >= 26 && !getPackageManager().canRequestPackageInstalls()) {
                Toast.makeText(this, "请在设置里允许「清欢」安装应用，回来再点更新", Toast.LENGTH_LONG).show();
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + getPackageName())));
                return;
            }
            PackageInstaller pi = getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams sp =
                    new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            sp.setAppPackageName(getPackageName());
            final int sid = pi.createSession(sp);
            PackageInstaller.Session sess = pi.openSession(sid);
            FileInputStream in = new FileInputStream(path);
            OutputStream out = sess.openWrite("base.apk", 0, -1);
            byte[] buf = new byte[32768];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            out.flush();
            sess.fsync(out);
            out.close(); in.close();

            watchInstallResult();
            Intent back = new Intent(INSTALL_RX).setPackage(getPackageName());
            int pf = PendingIntent.FLAG_UPDATE_CURRENT;
            if (VERSION.SDK_INT >= 31) pf |= 0x02000000; // FLAG_MUTABLE
            PendingIntent pending = PendingIntent.getBroadcast(this, sid, back, pf);
            sess.commit(pending.getIntentSender());
            toastOnUi("已备好，正在唤起安装");
        } catch (Exception e) {
            toastOnUi("包内安装不顺，改走浏览器");
            openInBrowser();
        }
    }

    private static final String INSTALL_RX = "com.qlz.qingpingyue.INSTALL_RESULT";
    private String lastUrl = "";

    private void watchInstallResult() {
        try {
            if (installRx != null) return;
            installRx = new BroadcastReceiver() {
                @Override public void onReceive(Context c, Intent i) {
                    try {
                        int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, -1);
                        String msg = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
                        if (st == PackageInstaller.STATUS_SUCCESS) toastOnUi("装好了，重新打开即是新册");
                        else if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                            Intent conf = (Intent) i.getParcelableExtra(Intent.EXTRA_INTENT);
                            if (conf != null) { conf.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(conf); }
                        } else toastOnUi("没装成：" + (msg == null ? "用户取消" : msg));
                    } catch (Exception e) { }
                }
            };
            registerReceiver(installRx, new IntentFilter(INSTALL_RX));
        } catch (Exception e) { }
    }

    private void openInBrowser() {
        try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(lastUrl))); }
        catch (Exception e) { toastOnUi("没能打开下载页"); }
    }

    private TextToSpeech tts = null;
    private boolean ttsReady = false;
    private String pendingSay = null;
    private Voice[] zhVoices = null;
    private String wantVoice = null;

    private static String jesc(String t) {
        if (t == null) { return ""; }
        return t.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private void buildVoices() {
        try {
            zhVoices = null;
            Set<Voice> vs = tts.getVoices();
            if (vs == null) { return; }
            ArrayList<Voice> list = new ArrayList<Voice>();
            for (Voice v : vs) {
                Locale vl = v.getLocale();
                if (vl != null && "zh".equals(vl.getLanguage())) { list.add(v); }
            }
            Collections.sort(list, new Comparator<Voice>() {
                @Override public int compare(Voice a, Voice b) { return b.getQuality() - a.getQuality(); }
            });
            zhVoices = list.toArray(new Voice[0]);
        } catch (Exception e) { zhVoices = null; }
    }

    private void applyWantVoice() {
        try {
            if (wantVoice == null || tts == null) { return; }
            if (zhVoices == null) { buildVoices(); }
            if (zhVoices == null) { return; }
            for (Voice v : zhVoices) {
                if (wantVoice.equals(v.getName())) { tts.setVoice(v); return; }
            }
        } catch (Exception e) { }
    }

    private void say(final String s) {
        try {
            if (tts == null) { pendingSay = s; initTts(); return; }
            if (!ttsReady) { pendingSay = s; return; }
            tts.stop();
            tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "qh");
        } catch (Exception e) { toastOnUi("这边念不出声"); }
    }

    private void initTts() {
        try {
            tts = new TextToSpeech(getApplicationContext(), new TextToSpeech.OnInitListener() {
                @Override public void onInit(int status) {
                    if (status != TextToSpeech.SUCCESS) { ttsReady = false; return; }
                    try {
                        int r = tts.setLanguage(Locale.SIMPLIFIED_CHINESE);
                        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                            tts.setLanguage(Locale.CHINESE);
                        }
                        wantVoice = getSharedPreferences("qh", 0).getString("voice", null);
                        buildVoices();
                        applyWantVoice();
                        if (tts.getVoice() == null && zhVoices != null && zhVoices.length > 0) {
                            Voice best = zhVoices[0];
                            for (Voice v : zhVoices) {
                                boolean fem = false;
                                try { fem = v.getFeatures() != null && v.getFeatures().contains("female"); } catch (Exception e) { }
                                if (fem) { best = v; break; }
                            }
                            tts.setVoice(best);
                        }
                        tts.setSpeechRate(0.86f);
                        tts.setPitch(1.0f);
                        ttsReady = true;
                        if (pendingSay != null) { String t = pendingSay; pendingSay = null; tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "qh"); }
                    } catch (Exception e) { }
                }
            });
        } catch (Exception e) { }
    }

    private void toastOnUi(final String m) {
        runOnUiThread(new Runnable() { @Override public void run() {
            try { Toast.makeText(MainActivity.this, m, Toast.LENGTH_SHORT).show(); } catch (Exception e) { }
        }});
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel("qlz_msg", "清平乐消息", NotificationManager.IMPORTANCE_HIGH);
            ch.setShowBadge(true);
            ch.setDescription("群聊与私聊提醒");
            ch.enableVibration(false);
            nm.createNotificationChannel(ch);
        }
    }

    private boolean askNotifyOnce() {
        if (Build.VERSION.SDK_INT < 33) return true;
        try {
            if (checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED) return true;
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 2002);
        } catch (Exception e) { }
        return false;
    }

    private void pushNotify(final String title, final String body, final int count) {
        if (!askNotifyOnce()) return;
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    ensureChannel();
                    NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                    if (nm == null) return;
                    Intent it = new Intent(MainActivity.this, MainActivity.class);
                    it.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    PendingIntent pi = PendingIntent.getActivity(MainActivity.this, 0, it,
                            PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                    Notification.Builder b = Build.VERSION.SDK_INT >= 26
                            ? new Notification.Builder(MainActivity.this, "qlz_msg")
                            : new Notification.Builder(MainActivity.this);
                    b.setSmallIcon(android.R.drawable.ic_dialog_info)
                            .setContentTitle(title == null ? "清平乐" : title)
                            .setContentText(body == null ? "有新消息" : body)
                            .setAutoCancel(true)
                            .setContentIntent(pi)
                            .setNumber(count < 0 ? 0 : count)
                            .setShowWhen(true);
                    if (Build.VERSION.SDK_INT >= 21) b.setColor(0xFF35695B);
                    nm.notify(1001, b.build());
                } catch (Exception e) { }
            }
        });
    }

    private void writeBackup(final String name, final String content) {
        try {
            byte[] data = content.getBytes("UTF-8");
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/json");
                v.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, "Download");
                Uri uri = getContentResolver().insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri == null) throw new IOException("无法创建文件");
                OutputStream os = getContentResolver().openOutputStream(uri);
                os.write(data); os.flush(); os.close();
                toast("备份已存到「下载」文件夹：" + name);
            } else {
                File dir = getExternalFilesDir(null);
                File f = new File(dir, name);
                FileOutputStream fo = new FileOutputStream(f);
                fo.write(data); fo.flush(); fo.close();
                toast("备份已存到：" + f.getAbsolutePath());
            }
        } catch (Exception e) {
            toast("备份失败：" + e.getMessage());
        }
    }

    private void toast(final String msg) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() { Toast.makeText(MainActivity.this, msg, Toast.LENGTH_LONG).show(); }
        });
    }

    @Override
    protected void onDestroy() {
        try { if (tts != null) { tts.stop(); tts.shutdown(); tts = null; } } catch (Exception e) { }
        if (installRx != null) { try { unregisterReceiver(installRx); } catch (Exception e) { } installRx = null; }
        if (web != null) {
            web.loadUrl("about:blank");
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
