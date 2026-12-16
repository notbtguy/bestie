package com.sanidhya.bestie;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * Bestie: an Instagram client that only does DMs.
 * Opens straight into the DM inbox, hides feed / explore / reels, and locks a reel
 * opened from a chat so it cannot be swiped past.
 */
public class MainActivity extends Activity {

    static final String START_URL = "https://www.instagram.com/direct/inbox/";
    static final String ACTIVITY_URL = "https://www.instagram.com/notifications/";
    static final String UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/126.0.0.0 Mobile Safari/537.36";
    static final int REQ_UNLOCK = 71;
    static final int TAB_ACTIVE = 0xFFFFFFFF;
    static final int TAB_IDLE = 0xFF8E8E8E;

    private WebView web;
    private LinearLayout bar;
    private final ImageButton[] tabs = new ImageButton[4];
    private FrameLayout root;
    private View lockOverlay;
    private String tab = "chat";
    private String coreJs;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setBackgroundDrawableResource(android.R.color.black);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setFitsSystemWindows(true);

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        wlp.bottomMargin = dp(56);
        root.addView(web, wlp);

        bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Color.BLACK);
        FrameLayout.LayoutParams blp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56), Gravity.BOTTOM);
        root.addView(bar, blp);

        int[] icons = {R.drawable.ic_chat, R.drawable.ic_heart, R.drawable.ic_person, R.drawable.ic_lock};
        String[] keys = {"chat", "activity", "profile", "lock"};
        for (int i = 0; i < icons.length; i++) {
            ImageButton ib = new ImageButton(this);
            ib.setImageResource(icons[i]);
            ib.setBackgroundColor(Color.TRANSPARENT);
            ib.setScaleType(ImageView.ScaleType.FIT_CENTER);
            ib.setPadding(0, dp(11), 0, dp(11));
            ib.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));
            final String key = keys[i];
            ib.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { onTab(key); }
            });
            bar.addView(ib);
            tabs[i] = ib;
        }

        setContentView(root);
        coreJs = readAsset("bestie.js");
        setupWeb();
        paintTabs();
        web.loadUrl(START_URL);
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    private String readAsset(String name) {
        try {
            InputStream in = getAssets().open(name);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            in.close();
            return out.toString("UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private void setupWeb() {
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setUserAgentString(UA);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setSupportMultipleWindows(false);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setTextZoom(100);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        if (Build.VERSION.SDK_INT >= 33) {
            s.setAlgorithmicDarkeningAllowed(true);
        } else if (Build.VERSION.SDK_INT >= 29) {
            s.setForceDark(WebSettings.FORCE_DARK_ON);
        }

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);

        web.addJavascriptInterface(new Bridge(), "BestieNative");

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                return handle(request.getUrl());
            }

            @Override
            @SuppressWarnings("deprecation")
            public boolean shouldOverrideUrlLoading(WebView view, String url) {
                return handle(Uri.parse(url));
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                inject();
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                inject();
            }
        });

        web.setWebChromeClient(new WebChromeClient());
    }

    private boolean handle(Uri u) {
        if (u == null) return false;
        String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase();
        String host = u.getHost() == null ? "" : u.getHost().toLowerCase();
        if (!scheme.equals("http") && !scheme.equals("https")) {
            openOutside(u);
            return true;
        }
        if (UrlPolicy.isInstagramHost(host)) {
            if (UrlPolicy.blocked(u.getPath())) {
                web.loadUrl(START_URL);
                return true;
            }
            return false;
        }
        openOutside(u);
        return true;
    }

    private void openOutside(Uri u) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (Exception ignored) {
        }
    }

    private void inject() {
        if (coreJs == null || coreJs.length() == 0) return;
        web.evaluateJavascript(coreJs, null);
    }

    private void paintTabs() {
        String[] keys = {"chat", "activity", "profile", "lock"};
        for (int i = 0; i < tabs.length; i++) {
            boolean on = keys[i].equals(tab);
            if (tabs[i] != null) {
                tabs[i].setColorFilter(on ? TAB_ACTIVE : TAB_IDLE);
                tabs[i].setAlpha(on ? 1f : 0.95f);
            }
        }
    }

    private void onTab(String key) {
        if (key.equals("lock")) {
            lockApp();
            return;
        }
        tab = key;
        paintTabs();
        navigate(key);
    }

    /** Prefer clicking Instagram's own nav link (survives SPA routing); fall back to a URL. */
    private void navigate(final String key) {
        String fallback;
        if (key.equals("chat")) {
            fallback = START_URL;
        } else if (key.equals("activity")) {
            fallback = ACTIVITY_URL;
        } else {
            fallback = profileUrl();
        }
        final String fb = fallback;
        String js = "(function(){try{return !!(window.__bestie&&window.__bestie.nav('"
                + key + "'));}catch(e){return false;}})()";
        web.evaluateJavascript(js, new android.webkit.ValueCallback<String>() {
            @Override public void onReceiveValue(String value) {
                if (value == null || !value.contains("true")) {
                    web.loadUrl(fb);
                }
            }
        });
    }

    private String profileUrl() {
        try {
            String cookies = CookieManager.getInstance().getCookie("https://www.instagram.com/");
            if (cookies != null) {
                for (String part : cookies.split(";")) {
                    String[] kv = part.trim().split("=", 2);
                    if (kv.length == 2 && kv[0].equals("ds_user")) {
                        return "https://www.instagram.com/" + kv[1] + "/";
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return START_URL;
    }

    private void lockApp() {
        KeyguardManager km = (KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        boolean secure = Build.VERSION.SDK_INT >= 23 ? (km != null && km.isDeviceSecure())
                : (km != null && km.isKeyguardSecure());
        if (secure) {
            try {
                Intent i = km.createConfirmDeviceCredentialIntent("Bestie is locked",
                        "Unlock to open your DMs");
                if (i != null) {
                    startActivityForResult(i, REQ_UNLOCK);
                    return;
                }
            } catch (Exception ignored) {
            }
        }
        showLockOverlay(true);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_UNLOCK) {
            if (resultCode == RESULT_OK) hideLockOverlay();
            else Toast.makeText(this, "Still locked", Toast.LENGTH_SHORT).show();
        }
    }

    private void showLockOverlay(boolean noDeviceLock) {
        if (lockOverlay != null) return;
        FrameLayout ov = new FrameLayout(this);
        ov.setBackgroundColor(0xFF000000);
        ov.setClickable(true);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        ov.addView(col, clp);

        ImageView icon = new ImageView(this);
        icon.setImageResource(R.drawable.ic_lock);
        icon.setColorFilter(0xFFFFFFFF);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(48), dp(48));
        ilp.bottomMargin = dp(18);
        col.addView(icon, ilp);

        TextView t = new TextView(this);
        t.setText("Bestie is locked");
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(20f);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setGravity(Gravity.CENTER);
        col.addView(t);

        TextView sub = new TextView(this);
        sub.setText(noDeviceLock
                ? "Set a screen lock on your phone to use app lock."
                : "DMs are hidden until you unlock.");
        sub.setTextColor(0xFF8E8E8E);
        sub.setTextSize(14f);
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(8);
        col.addView(sub, slp);

        TextView btn = new TextView(this);
        btn.setText(noDeviceLock ? "Close" : "Unlock");
        btn.setTextColor(0xFFFFFFFF);
        btn.setTextSize(16f);
        btn.setGravity(Gravity.CENTER);
        btn.setBackgroundColor(0xFF7C3AED);
        btn.setPadding(dp(28), dp(12), dp(28), dp(12));
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp2.topMargin = dp(22);
        col.addView(btn, blp2);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                hideLockOverlay();
                if (!noDeviceLock) lockApp();
            }
        });

        root.addView(ov, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        lockOverlay = ov;
    }

    private void hideLockOverlay() {
        if (lockOverlay != null) {
            root.removeView(lockOverlay);
            lockOverlay = null;
        }
    }

    @Override
    public void onBackPressed() {
        if (lockOverlay != null) {
            hideLockOverlay();
            return;
        }
        if (web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        try {
            if (web != null) web.destroy();
        } catch (Exception ignored) {
        }
        super.onDestroy();
    }

    /** Small JS bridge so the injected script can send the app to a URL. */
    class Bridge {
        @JavascriptInterface
        public void open(final String url) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    if (url != null && url.startsWith("https://www.instagram.com/")) web.loadUrl(url);
                }
            });
        }

        @JavascriptInterface
        public void toast(final String msg) {
            runOnUiThread(new Runnable() {
                @Override public void run() {
                    Toast.makeText(MainActivity.this, String.valueOf(msg), Toast.LENGTH_SHORT).show();
                }
            });
        }
    }
}
