package com.mrmaba.technews;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Message;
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
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.view.WindowCompat;

import java.io.ByteArrayInputStream;
import java.util.Locale;
import java.util.Map;

/**
 * Reads a story inside the app with ads, trackers and popups handled in two ways:
 * blocked hosts answer with a harmless substitute instead of a failure, so the
 * page's own ad code believes the ad loaded, and the page gets a DOM pass that
 * removes the leftovers.
 *
 * Two rules keep the article itself safe: the top-level document is never touched,
 * and if the page still renders blank the reader reloads it with everything off
 * and says so, every time.
 */
public class ArticleActivity extends Activity {

    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TITLE = "title";

    /** 1x1 transparent GIF, served in place of a blocked image. */
    private static final byte[] TRANSPARENT_GIF = {
            0x47, 0x49, 0x46, 0x38, 0x39, 0x61, 0x01, 0x00, 0x01, 0x00, (byte) 0x80, 0x00, 0x00,
            0x00, 0x00, 0x00, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0x21, (byte) 0xF9, 0x04, 0x01,
            0x00, 0x00, 0x00, 0x00, 0x2C, 0x00, 0x00, 0x00, 0x00, 0x01, 0x00, 0x01, 0x00, 0x00,
            0x02, 0x02, 0x44, 0x01, 0x00, 0x3B
    };
    private static final byte[] EMPTY_SCRIPT =
            "/* served locally */\nvar __nabdNoop=function(){return null};\n".getBytes();
    private static final byte[] EMPTY_HTML =
            "<!doctype html><html><head><meta charset=\"utf-8\"></head><body></body></html>".getBytes();

    private static final String BLANK_CHECK =
            "(function(){try{var b=document.body;if(!b)return '0|0';"
                    + "var t=(b.innerText||'').replace(/\\s+/g,' ').trim().length;"
                    + "var h=Math.max(b.scrollHeight,document.documentElement.scrollHeight||0);"
                    + "return t+'|'+h;}catch(e){return '0|0';}})()";

    private static final int MIN_TEXT = 200;
    private static final int MIN_HEIGHT = 500;
    private static final int MAX_CHECKS = 3;

    private WebView web;
    private ProgressBar progress;
    private TextView note;
    private Prefs prefs;
    private AdBlocker blocker;
    private String domScript;
    private String articleUrl;
    private String currentUrl;
    private String currentHost;
    private boolean blocking;
    private boolean retriedWithoutBlocking;
    private boolean articleRendered;
    private int blankChecks;
    private final Handler handler = new Handler(Looper.getMainLooper());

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
        note = findViewById(R.id.note);
        note.setOnClickListener(v -> openInBrowser());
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
        settings.setMediaPlaybackRequiresUserGesture(true);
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
                                          Message resultMsg) {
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

    private void openInBrowser() {
        try {
            String target = currentUrl != null ? currentUrl : articleUrl;
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(target)));
        } catch (Exception ignored) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void fallbackWithoutBlocking() {
        if (!blocking || retriedWithoutBlocking) {
            return;
        }
        retriedWithoutBlocking = true;
        blocking = false;
        domScript = null;
        articleRendered = false;
        blankChecks = 0;
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        showNote(getString(R.string.adblock_fallback));
        Toast.makeText(this, R.string.adblock_fallback, Toast.LENGTH_LONG).show();
        load();
    }

    private void showNote(String text) {
        if (note == null) {
            return;
        }
        note.setText(text + " " + getString(R.string.open_in_browser));
        note.setVisibility(View.VISIBLE);
    }

    /**
     * A page can finish "loading" and still be empty: a redirect that never ran, a
     * script that the blocklist broke, or an anti-adblock wall. Only a page with real
     * text and real height counts as rendered.
     */
    private void checkRendered() {
        if (!blocking || web == null) {
            return;
        }
        web.evaluateJavascript(BLANK_CHECK, value -> {
            int text = 0;
            int height = 0;
            try {
                String clean = value == null ? "" : value.replace("\"", "");
                String[] parts = clean.split("\\|");
                if (parts.length == 2) {
                    text = (int) Double.parseDouble(parts[0].trim());
                    height = (int) Double.parseDouble(parts[1].trim());
                }
            } catch (Exception ignored) {
                text = 0;
                height = 0;
            }
            if (text >= MIN_TEXT || height >= MIN_HEIGHT) {
                articleRendered = true;
                return;
            }
            blankChecks++;
            if (blankChecks < MAX_CHECKS) {
                handler.postDelayed(this::checkRendered, 1500);
            } else {
                fallbackWithoutBlocking();
            }
        });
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

    private static boolean looksLikeImage(String url) {
        return url.matches(".*\\.(png|jpe?g|gif|webp|bmp|svg|ico)(\\?.*)?$");
    }

    private static boolean looksLikeScript(String url) {
        return url.matches(".*\\.js(\\?.*)?$");
    }

    private static String acceptOf(WebResourceRequest request) {
        try {
            Map<String, String> headers = request.getRequestHeaders();
            if (headers == null) {
                return "";
            }
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                if (entry.getKey() != null && entry.getKey().equalsIgnoreCase("accept") && entry.getValue() != null) {
                    return entry.getValue().toLowerCase(Locale.ROOT);
                }
            }
        } catch (Exception ignored) {
            // no headers, no hint
        }
        return "";
    }

    /**
     * The substitute the page receives instead of a blocked request: a real 200 with
     * the MIME type the page expects, so its own ad code sees a successful load
     * rather than a failure and does not raise an adblock wall.
     */
    private WebResourceResponse substitute(WebResourceRequest request) {
        String url = request.getUrl() == null ? "" : request.getUrl().toString().toLowerCase(Locale.ROOT);
        String accept = acceptOf(request);
        WebResourceResponse response;
        if (accept.contains("image") || looksLikeImage(url)) {
            response = new WebResourceResponse("image/gif", null, new ByteArrayInputStream(TRANSPARENT_GIF));
        } else if (accept.contains("javascript") || accept.contains("ecmascript") || looksLikeScript(url)) {
            response = new WebResourceResponse("application/javascript", "utf-8",
                    new ByteArrayInputStream(EMPTY_SCRIPT));
        } else if (accept.contains("text/html") || request.isForMainFrame()) {
            response = new WebResourceResponse("text/html", "utf-8", new ByteArrayInputStream(EMPTY_HTML));
        } else {
            response = new WebResourceResponse("text/plain", "utf-8", new ByteArrayInputStream(new byte[0]));
        }
        try {
            response.setStatusCodeAndReasonPhrase(200, "OK");
        } catch (Exception ignored) {
            // older WebViews take the default status
        }
        return response;
    }

    private final class BlockingClient extends WebViewClient {

        @Override
        public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
            if (!blocking) {
                return null;
            }
            // The document itself always loads: blocking it is what left the reader blank.
            if (request.isForMainFrame()) {
                return null;
            }
            String url = request.getUrl() == null ? null : request.getUrl().toString();
            if (url != null && blocker.isBlocked(url)) {
                return substitute(request);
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
            // Google News hands the reader over to the publisher with a scripted
            // redirect, so a main-frame hop is allowed until the article is really
            // on screen. After that a cross-site hop is a popunder and is dropped.
            if (blocking && request.isForMainFrame() && articleRendered) {
                String host = BlockList.hostOf(url);
                if (host != null && currentHost != null && !sameSite(host, currentHost)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public void onPageStarted(WebView view, String url, Bitmap favicon) {
            super.onPageStarted(view, url, favicon);
            currentUrl = url;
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
            currentUrl = url;
            currentHost = BlockList.hostOf(url);
            inject();
            // Arabic pages that do not declare a direction get one.
            view.evaluateJavascript(
                    "(function(){var d=document.documentElement;if(d.getAttribute('dir')||"
                            + "(document.body&&document.body.getAttribute('dir')))return;"
                            + "var t=(document.body&&document.body.innerText)||'';"
                            + "var ar=(t.match(/[\\u0600-\\u06FF]/g)||[]).length;"
                            + "if(t.length>0&&ar>t.length*0.2){d.setAttribute('dir','rtl');}})();",
                    null);
            if (blocking && !retriedWithoutBlocking) {
                handler.postDelayed(ArticleActivity.this::checkRendered, 1200);
            }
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
        handler.removeCallbacksAndMessages(null);
        if (web != null) {
            web.destroy();
        }
        super.onDestroy();
    }
}
