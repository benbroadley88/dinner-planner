package uk.mealprep.dinners;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Bundle;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * Hosts the planner page in a WebView and keeps it up to date from the main branch on GitHub.
 * Page updates (index.html) are downloaded in the background and applied on reload.
 * App updates (version.json + DinnerPlanner.apk) are installed through Android's own update prompt.
 */
public class MainActivity extends Activity {
  static final String BASE = "https://raw.githubusercontent.com/benbroadley88/dinner-planner/main/";
  static final String PAGE_URL = "file:///android_asset/index.html";
  static final String INSTALL_RESULT = "uk.mealprep.dinners.INSTALL_RESULT";

  private WebView web;
  private SharedPreferences prefs;
  private volatile String loaded = "";
  private volatile boolean installing;

  public class Bridge {
    @JavascriptInterface
    public void copy(String text) {
      ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
      cm.setPrimaryClip(ClipData.newPlainText("Dinner planner", text));
    }

    @JavascriptInterface
    public String version() {
      try {
        return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
      } catch (Exception e) {
        return "";
      }
    }

    @JavascriptInterface
    public void reload() {
      runOnUiThread(new Runnable() { public void run() { loadPage(); } });
    }

    @JavascriptInterface
    public void checkUpdates() {
      new Thread(new Runnable() { public void run() { check(true); } }).start();
    }

    @JavascriptInterface
    public void installUpdate() {
      new Thread(new Runnable() { public void run() { installApk(); } }).start();
    }
  }

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(state);
    getWindow().setStatusBarColor(0xFFD33A20);
    prefs = getSharedPreferences("updates", MODE_PRIVATE);
    web = new WebView(this);
    WebSettings s = web.getSettings();
    s.setJavaScriptEnabled(true);
    s.setDomStorageEnabled(true);
    s.setDatabaseEnabled(true);
    web.addJavascriptInterface(new Bridge(), "Android");
    web.setWebViewClient(new WebViewClient() {
      @Override
      public boolean shouldOverrideUrlLoading(WebView v, String url) {
        if (url.startsWith("http://") || url.startsWith("https://")) {
          try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (Exception e) { }
          return true;
        }
        return false;
      }
    });
    setContentView(web);
    loadPage();
    new Thread(new Runnable() { public void run() { check(false); } }).start();
  }

  private int code() {
    try {
      return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
    } catch (Exception e) {
      return 0;
    }
  }

  private File cacheFile() { return new File(getFilesDir(), "index.html"); }

  private static String readAll(InputStream in) throws IOException {
    try {
      ByteArrayOutputStream b = new ByteArrayOutputStream();
      byte[] buf = new byte[16384];
      int n;
      while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
      return b.toString("UTF-8");
    } finally {
      in.close();
    }
  }

  /** The downloaded page if it was fetched by this app version, otherwise the page bundled in the APK. */
  private String currentHtml() {
    File f = cacheFile();
    if (f.exists() && prefs.getInt("pageFor", -1) == code()) {
      try { return readAll(new FileInputStream(f)); } catch (IOException e) { }
    }
    try {
      return readAll(getAssets().open("index.html"));
    } catch (IOException e) {
      return "<!DOCTYPE html><p>Could not load the planner.</p>";
    }
  }

  private void loadPage() {
    loaded = currentHtml();
    // Same base URL as before, so the page keeps the same saved data.
    web.loadDataWithBaseURL(PAGE_URL, loaded, "text/html", "utf-8", null);
  }

  private HttpURLConnection open(String url) throws IOException {
    HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
    c.setConnectTimeout(15000);
    c.setReadTimeout(30000);
    c.setUseCaches(false);
    if (c.getResponseCode() != 200) throw new IOException("GitHub answered " + c.getResponseCode());
    return c;
  }

  private void check(boolean manual) {
    try {
      boolean found = false;
      // 1. App update: needs Android's install prompt.
      JSONObject v = new JSONObject(readAll(open(BASE + "version.json?t=" + System.currentTimeMillis()).getInputStream()));
      if (v.optInt("versionCode", 0) > code()) {
        js("apk", v.optString("versionName", "") + (v.has("notes") ? ": " + v.optString("notes") : ""));
        found = true;
      }
      // 2. Page update: applied on reload.
      String html = readAll(open(BASE + "index.html?t=" + System.currentTimeMillis()).getInputStream());
      if (html.contains("dinnerPlanner.v1") && html.contains("</html>") && !html.equals(loaded)) {
        FileOutputStream out = new FileOutputStream(cacheFile());
        out.write(html.getBytes("UTF-8"));
        out.close();
        prefs.edit().putInt("pageFor", code()).apply();
        if (!found) js("page", "");
        found = true;
      }
      if (manual && !found) js("none", "");
    } catch (Exception e) {
      if (manual) js("error", "could not reach GitHub (" + e.getMessage() + ")");
    }
  }

  private void installApk() {
    if (installing) return;
    installing = true;
    try {
      PackageInstaller pi = getPackageManager().getPackageInstaller();
      PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
      params.setAppPackageName(getPackageName());
      int id = pi.createSession(params);
      PackageInstaller.Session session = pi.openSession(id);
      HttpURLConnection c = open(BASE + "DinnerPlanner.apk?t=" + System.currentTimeMillis());
      InputStream in = c.getInputStream();
      OutputStream out = session.openWrite("DinnerPlanner.apk", 0, -1);
      byte[] buf = new byte[65536];
      int n;
      while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
      session.fsync(out);
      out.close();
      in.close();
      Intent i = new Intent(this, MainActivity.class).setAction(INSTALL_RESULT);
      // 0x02000000 = PendingIntent.FLAG_MUTABLE, needed so the installer can add its result.
      PendingIntent p = PendingIntent.getActivity(this, 1, i, PendingIntent.FLAG_UPDATE_CURRENT | 0x02000000);
      session.commit(p.getIntentSender());
      session.close();
    } catch (Exception e) {
      js("error", "download failed (" + e.getMessage() + ")");
    } finally {
      installing = false;
    }
  }

  @Override
  protected void onNewIntent(Intent i) {
    super.onNewIntent(i);
    if (!INSTALL_RESULT.equals(i.getAction())) return;
    int st = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
    if (st == PackageInstaller.STATUS_PENDING_USER_ACTION) {
      Intent confirm = (Intent) i.getParcelableExtra(Intent.EXTRA_INTENT);
      if (confirm != null) startActivity(confirm);
    } else if (st != PackageInstaller.STATUS_SUCCESS) {
      String m = i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
      js("error", m == null ? "the update was not installed" : m);
    }
  }

  private void js(final String kind, final String msg) {
    runOnUiThread(new Runnable() {
      public void run() {
        web.evaluateJavascript("window.onAppUpdate&&onAppUpdate(" + JSONObject.quote(kind) + "," + JSONObject.quote(msg) + ")", null);
      }
    });
  }

  @Override
  public void onBackPressed() { if (web.canGoBack()) web.goBack(); else super.onBackPressed(); }
}
