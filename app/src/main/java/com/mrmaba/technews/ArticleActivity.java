package com.mrmaba.technews;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.core.view.WindowCompat;

import java.io.ByteArrayInputStream;
import java.util.Locale;

/**
 * Reads the story inside the app with ads, trackers and popups blocked.
 * Blocking can be switched off globally, and a page that fails with blocking on is
 * loaded again without it.
 */
public class ArticleActivity extends Activity {

    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TITLE = "title";

    private WebView web;
    private ProgressBar progress;
    private Prefs prefs;
    private AdBlocker blocker;
    private String domScript;
    private String articleUrl;
    private String currentHost;
    private boolean loadedOnce;
    private boolean blocking;
    private boolean retriedWithoutBlocking;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_article);
        InsetsUtil.apply(findViewById(R.id.root));

        articleUrl = getIntent().getStringExtra(EXTRA_URL);
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        if (title != null) {
            setTitle(title);
        }
        if (articleUrl == null || articleUrl.isEmpty()) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        prefs = new Prefs(this);
        blocker = new AdBlocker(this);
        blocking = prefs.adBlockEnabled();
        domScript = blocking ? blocker.script() : null;

        progress = findViewById(R.id.progress);
        web = findViewById(R.id.web);
        web.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setLoadWithOverviewMode(true);
        settings.setUseWideViewPort(true);
        settings.setSupportZoom(true);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setDefaultTextEncodingName("UTF-8");
        // No new windows can ever be created by the page.
        settings.setSupportMultipleWindows(true);
        settings.setJavaScriptCanOpenWindowsAutomatically(false);

        if (blocking) {
            CookieManager.getInstance().setAcceptThirdPartyCookies(web, false);
        }

        web.setWebViewClient(new BlockingClient());
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onCreateWindow(WebView view, boolean isDialog, boolean isUserGesture,
                                          android.os.Message resultMsg) {
                // Returning false drops window.open() and every popunder with it.
                return false;
            }

            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }
        });

        load();
    }

    private void load() {
        try {
            web.loadUrl(articleUrl);
        } catch (Exception e) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_SHORT).show();
            finish();
        }
    }

    private void inject() {
        if (!blocking || domScript == null || web == null) {
            return;
        }
        try {
            web.evaluateJavascript(domScript, null);
        } catch (Exception ignored) {
            // injection is best effort
        }
    }

    private void fallbackWithoutBlocking() {
        if (!blocking || retriedWithoutBlocking) {
            return;
        }
        retriedWithoutBlocking = true;
        blocking = false;
        domScript = null;
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        Toast.makeText(this, R.string.adblock_fallback, Toast.LENGTH_LONG).show();
        load();
    }

    private static boolean sameSite(String a, String b) {
        if (a == null || b == null) {
            return true;
        }
        return lastTwo(a).equals(lastTwo(b));
    }

    private static String lastTwo(String host) {
        String[] parts = host.toLowerCase(Locale.ROOT).split("\\.");
        if (parts.length <= 2) {
            return host.toLowerCase(Locale.ROOT);
        }
        return parts[parts.length - 2] + "." + parts[parts.length - 1];
    }

    private final class BlockingClient extends WebViewClient {

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            if (!blocking) {
                return null;
            }
            String url = request.getUrl() == null ? null : request.getUrl().toString();
            if (url != null && blocker.isBlocked(url)) {
                return new WebResourceResponse("text/plain", "utf-8",
                        new ByteArrayInputStream(new byte[0]));
            }
            return null;
        }

        @Override
        public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
            String url = request.getUrl() == null ? null : request.getUrl().toString();
            if (url == null) {
                return false;
            }
            if (blocking && blocker.isBlocked(url)) {
                return true;
            }
            if (blocking && loadedOnce) {
                String host = BlockList.hostOf(url);
                // Anything that tries to pull the reader off the article's own site,
                // which is what a popunder or an ad redirect does, never loads.
                if (host != null && currentHost != null && !sameSite(host, currentHost)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            super.onPageStarted(view, url, favicon);
            inject();
        }

        @Override
        public void onPageCommitVisible(WebView view, String url) {
            super.onPageCommitVisible(view, url);
            inject();
        }

        @Override
        public void onPageFinished(WebView view, String url) {
            super.onPageFinished(view, url);
            currentHost = BlockList.hostOf(url);
            loadedOnce = true;
            inject();
            // Arabic pages that do not declare a direction get one.
            view.evaluateJavascript(
                    "(function(){var d=document.documentElement;if(d.getAttribute('dir')||"
                            + "(document.body&&document.body.getAttribute('dir')))return;"
                            + "var t=(document.body&&document.body.innerText)||'';"
                            + "var ar=(t.match(/[\\u0600-\\u06FF]/g)||[]).length;"
                            + "if(t.length>0&&ar>t.length*0.2){d.setAttribute('dir','rtl');}})();",
                    null);
        }

        @Override
        public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
            super.onReceivedError(view, request, error);
            if (request.isForMainFrame()) {
                fallbackWithoutBlocking();
            }
        }

        @Override
        public void onReceivedHttpError(WebView view, WebResourceRequest request,
                                        WebResourceResponse errorResponse) {
            super.onReceivedHttpError(view, request, errorResponse);
            if (request.isForMainFrame() && errorResponse != null && errorResponse.getStatusCode() >= 400) {
                fallbackWithoutBlocking();
            }
        }
    }

    @Override
    public void onBackPressed() {
        if (web != null && web.canGoBack()) {
            web.goBack();
        } else {
            super.onBackPressed();
        }
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.destroy();
        }
        super.onDestroy();
    }
}
