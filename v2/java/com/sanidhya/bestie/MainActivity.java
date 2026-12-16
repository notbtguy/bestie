package com.sanidhya.bestie;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/**
 * Bestie: an Instagram client that only does DMs.
 *
 * The page is Instagram's own mobile web inside a WebView; the app draws the bottom
 * bar itself (DM, notifications, profile) so there is always exactly one footer, on
 * every screen. Feed, explore and the reels feed are blocked, and a reel opened from a
 * chat cannot be swiped past.
 */
public class MainActivity extends Activity {

    static final String START_URL = "https://www.instagram.com/direct/inbox/";
    static final String ACTIVITY_URL = "https://www.instagram.com/notifications/";
    static final String UA =
            "Mozilla/5.0 (Linux; Android 14; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) "
                    + "Chrome/126.0.0.0 Mobile Safari/537.36";

    private static final int ORANGE = 0xFFFF7A00;
    private static final int IDLE = 0xFF8E8E8E;

    private WebView web;
    private FrameLayout root;
    private String coreJs;
    private final ImageButton[] tabs = new ImageButton[3];
    private final View[] markers = new View[3];
    private String tab = "chat";
    private int barHeight;
    private boolean retriedOnce;
    private View retryView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setBackgroundDrawableResource(android.R.color.black);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        barHeight = dp(56);

        root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        root.setFitsSystemWindows(true);

        web = new WebView(this);
        web.setBackgroundColor(Color.BLACK);
        FrameLayout.LayoutParams wlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        wlp.bottomMargin = barHeight;
        root.addView(web, wlp);

        root.addView(buildBar(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, barHeight, Gravity.BOTTOM));

        setContentView(root);
        coreJs = readAsset("bestie.js");
        setupWeb();
        paintTabs();
        web.loadUrl(START_URL);
    }

    private int dp(int v) {
        return Math.round(getResources().getDisplayMetrics().density * v);
    }

    /** Hairline divider on top, then three equal cells, each with a marker and an icon. */
    private View buildBar() {
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.VERTICAL);
        bottom.setBackgroundColor(Color.BLACK);

        View divider = new View(this);
        divider.setBackgroundColor(0xFF262626);
        bottom.addView(divider, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        bottom.addView(row, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, barHeight - 1));

        int[] icons = {R.drawable.ic_chat, R.drawable.ic_heart, R.drawable.ic_person};
        final String[] keys = {"chat", "activity", "profile"};
        for (int i = 0; i < icons.length; i++) {
            LinearLayout cell = new LinearLayout(this);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f));

            View marker = new View(this);
            GradientDrawable pill = new GradientDrawable();
            pill.setColor(Color.TRANSPARENT);
            pill.setCornerRadius(dp(2));
            marker.setBackground(pill);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(dp(40), dp(3));
            mlp.gravity = Gravity.CENTER_HORIZONTAL;
            cell.addView(marker, mlp);
            markers[i] = marker;

            ImageButton ib = new ImageButton(this);
            ib.setImageResource(icons[i]);
            ib.setBackgroundColor(Color.TRANSPARENT);
            ib.setScaleType(ImageView.ScaleType.FIT_CENTER);
            ib.setPadding(0, dp(10), 0, dp(10));
            ib.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
            final String key = keys[i];
            ib.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { onTab(key); }
            });
            cell.addView(ib);
            tabs[i] = ib;

            row.addView(cell);
        }
        return bottom;
    }

    private void paintTabs() {
        String[] keys = {"chat", "activity", "profile"};
        for (int i = 0; i < tabs.length; i++) {
            boolean on = keys[i].equals(tab);
            if (tabs[i] != null) tabs[i].setColorFilter(on ? ORANGE : IDLE);
            if (markers[i] != null) {
                GradientDrawable g = new GradientDrawable();
                g.setColor(on ? ORANGE : Color.TRANSPARENT);
                g.setCornerRadius(dp(2));
                markers[i].setBackground(g);
            }
        }
    }

    private void onTab(String key) {
        tab = key;
        paintTabs();
        navigate(key);
    }

    /** Prefer Instagram's own nav link (an in-app route change); fall back to a URL. */
    private void navigate(String key) {
        final String fallback = key.equals("chat") ? START_URL
                : key.equals("activity") ? ACTIVITY_URL
                : profileUrl();
        final String k = key;
        String js = "(function(){try{return !!(window.__bestie&&window.__bestie.nav('"
                + key + "'));}catch(e){return false;}})()";
        web.evaluateJavascript(js, new android.webkit.ValueCallback<String>() {
            @Override public void onReceiveValue(String value) {
                if (value != null && value.contains("true")) return;
                if (!k.equals("profile")) {
                    web.loadUrl(fallback);
                    return;
                }
                /* Profile: ask the page who is logged in before going anywhere. */
                String who = "(function(){try{return (window.__bestie&&window.__bestie.whoami&&window.__bestie.whoami())||'';}catch(e){return '';}})()";
                web.evaluateJavascript(who, new android.webkit.ValueCallback<String>() {
                    @Override public void onReceiveValue(String name) {
                        String u = name == null ? "" : name.replace("\"", "").trim();
                        if (u.length() > 0 && !u.equals("null")) {
                            web.loadUrl("https://www.instagram.com/" + u + "/");
                        } else {
                            android.widget.Toast.makeText(MainActivity.this,
                                    "Could not find your profile yet. Open Instagram once, then try again.",
                                    android.widget.Toast.LENGTH_SHORT).show();
                        }
                    }
                });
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

        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                if (!request.isForMainFrame()) return false;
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
                syncTab(url);
                if (retryView != null) {
                    root.removeView(retryView);
                    retryView = null;
                }
            }

            @Override
            public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
                inject();
                syncTab(url);
            }

            @Override
            public void onReceivedError(WebView view, WebResourceRequest request,
                                        android.webkit.WebResourceError error) {
                if (request == null || !request.isForMainFrame()) return;
                if (!retriedOnce) {
                    retriedOnce = true;
                    view.postDelayed(new Runnable() {
                        @Override public void run() { web.loadUrl(START_URL); }
                    }, 900);
                } else {
                    showRetry();
                }
            }
        });

        web.setWebChromeClient(new WebChromeClient());
    }

    /** Keep the highlighted tab in step with the page, whoever navigated. */
    private void syncTab(String url) {
        String t = "chat";
        if (url != null) {
            String p = Uri.parse(url).getPath();
            if (p != null && p.length() > 0) {
                if (p.startsWith("/direct")) {
                    t = "chat";
                } else if (p.startsWith("/notifications") || p.startsWith("/accounts/activity")
                        || p.startsWith("/your_activity")) {
                    t = "activity";
                } else if (p.length() > 1 && p.indexOf('/', 1) < 0) {
                    t = "profile";
                }
            }
        }
        if (!t.equals(tab)) {
            tab = t;
            paintTabs();
        }
    }

    private boolean handle(Uri u) {
        if (u == null) return false;
        String current = web.getUrl();
        if (current != null && current.equals(u.toString())) return false;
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

    /** Never leave a blank screen: a load failure gets a tap-to-retry card. */
    private void showRetry() {
        if (retryView != null) return;
        android.widget.TextView t = new android.widget.TextView(this);
        t.setText("Instagram did not load. Tap to try again.");
        t.setTextColor(0xFFFFFFFF);
        t.setTextSize(16f);
        t.setGravity(Gravity.CENTER);
        t.setBackgroundColor(Color.BLACK);
        t.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (retryView != null) {
                    root.removeView(retryView);
                    retryView = null;
                }
                retriedOnce = false;
                web.loadUrl(START_URL);
            }
        });
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        lp.bottomMargin = barHeight;
        root.addView(t, lp);
        retryView = t;
    }

    @Override
    public void onBackPressed() {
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
}
