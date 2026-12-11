package com.mrmaba.technews;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import android.widget.Toast;

import androidx.core.view.WindowCompat;

/** Reads the story inside the app, exactly as the site publishes it. */
public class ArticleActivity extends Activity {

    public static final String EXTRA_URL = "url";
    public static final String EXTRA_TITLE = "title";

    private WebView web;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_article);
        InsetsUtil.apply(findViewById(R.id.root));

        String url = getIntent().getStringExtra(EXTRA_URL);
        String title = getIntent().getStringExtra(EXTRA_TITLE);
        if (title != null) {
            setTitle(title);
        }

        final ProgressBar progress = findViewById(R.id.progress);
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

        web.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String loadedUrl) {
                super.onPageFinished(view, loadedUrl);
                view.evaluateJavascript(
                        "(function(){var d=document.documentElement;if(d.getAttribute('dir')||"
                                + "(document.body&&document.body.getAttribute('dir')))return;"
                                + "var t=(document.body&&document.body.innerText)||'';"
                                + "var ar=(t.match(/[\\u0600-\\u06FF]/g)||[]).length;"
                                + "if(t.length>0&&ar>t.length*0.2){d.setAttribute('dir','rtl');}})();",
                        null);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView view, int newProgress) {
                progress.setProgress(newProgress);
                progress.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }
        });

        if (url == null || url.isEmpty()) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        try {
            web.loadUrl(url);
        } catch (Exception e) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_SHORT).show();
            finish();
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
