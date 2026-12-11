package com.mrmaba.technews;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity implements NewsAdapter.OnSaveToggle, NewsAdapter.OnItemOpen {

    private static final int REQ_NOTIFICATIONS = 101;

    private FeedRepository repository;
    private SavedStore savedStore;
    private Prefs prefs;
    private NewsAdapter adapter;
    private SwipeRefreshLayout swipe;
    private TextView status;
    private TextView empty;
    private ProgressBar progress;
    private EditText search;
    private LinearLayout tabsRow;
    private Categories.Category selectedCategory = Categories.Category.ALL;
    private final List<NewsItem> allItems = new ArrayList<>();
    private String statusBase = "";
    private final android.os.Handler ticker = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            updateStatusLine();
            ticker.postDelayed(this, 1500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        MrmabaCrash.install(this);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);
        InsetsUtil.apply(findViewById(R.id.root));

        repository = new FeedRepository(this);
        savedStore = new SavedStore(this);
        prefs = new Prefs(this);
        selectedCategory = Categories.Category.byId(prefs.preferredTab());
        adapter = new NewsAdapter(this, this, this);

        ListView list = findViewById(R.id.list);
        swipe = findViewById(R.id.swipe);
        status = findViewById(R.id.status);
        empty = findViewById(R.id.empty);
        progress = findViewById(R.id.progress);
        search = findViewById(R.id.search);
        tabsRow = findViewById(R.id.tabs);
        ImageButton refresh = findViewById(R.id.refresh);
        ImageButton settings = findViewById(R.id.settings);
        ImageButton saved = findViewById(R.id.saved);

        swipe.setColorSchemeColors(getColor(R.color.accent));
        swipe.setProgressBackgroundColorSchemeColor(getColor(R.color.surface));
        list.setAdapter(adapter);
        adapter.setSaved(savedLinks());
        buildTabs();

        swipe.setOnRefreshListener(new SwipeRefreshLayout.OnRefreshListener() {
            @Override
            public void onRefresh() {
                refresh(false);
            }
        });

        refresh.setOnClickListener(v -> refresh(true));
        settings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        saved.setOnClickListener(v -> startActivity(new Intent(this, SavedActivity.class)));

        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                applyFilter(s == null ? "" : s.toString());
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        clearCachesOnce();

        NotificationHelper.ensureChannels(this);
        Scheduler.apply(this);
        askForNotificationPermission();

        // Long-press the status line for the thumbnail log: what was resolved, what
        // failed and why, so a bad round is never guesswork.
        status.setOnLongClickListener(v -> {
            List<String> lines = LinkResolver.debugLog();
            String crash = MrmabaCrash.last(this);
            String text = (crash.isEmpty() ? "" : "آخر انهيار:\n" + crash + "\n---\n")
                    + (lines.isEmpty() ? "لا يوجد سجل بعد" : android.text.TextUtils.join("\n", lines));
            new AlertDialog.Builder(this)
                    .setTitle(R.string.thumbs_debug)
                    .setMessage(text)
                    .setPositiveButton(R.string.back, null)
                    .show();
            return true;
        });

        repository.loadCached(new FeedRepository.Callback() {
            @Override
            public void onLoaded(List<NewsItem> items, boolean fromCache, int sourcesOk, String error) {
                allItems.clear();
                allItems.addAll(items);
                applyFilter(search.getText().toString());
                setStatusBase(getString(R.string.offline_cached));
            }
        });

        refresh(true);
    }

    /**
     * A new build starts from nothing: build 2 and build 3 both left answers behind
     * that could keep a row on a logo for ever, and no cache is worth that.
     */
    private void clearCachesOnce() {
        int versionCode;
        try {
            versionCode = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return;
        }
        if (prefs.lastBuildCode() == versionCode) {
            return;
        }
        for (String name : new String[]{"news_cache.json", "news_cache3.json", "news_cache4.json",
                "link_cache.json", "link_cache3.json", "link_cache4.json"}) {
            try {
                new java.io.File(getFilesDir(), name).delete();
            } catch (Exception ignored) {
                // nothing to do
            }
        }
        LinkResolver.get(this).clearCache();
        ThumbLog.add("new build " + versionCode + ": every cache cleared");
        prefs.setLastBuildCode(versionCode);
    }

    /** "صور ٣/٩": how many rows on screen have a picture that actually downloaded. */
    private void updateStatusLine() {
        int total = adapter == null ? 0 : adapter.getCount();
        int with = 0;
        for (int i = 0; i < total; i++) {
            String image = adapter.imageFor(adapter.getItem(i));
            if (ImageLoader.get().succeeded(image)) {
                with++;
            }
        }
        String photos = "صور " + with + "/" + total;
        status.setText(statusBase.isEmpty() ? photos : statusBase + " · " + photos);
    }

    private void setStatusBase(String text) {
        statusBase = text;
        updateStatusLine();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ticker.removeCallbacks(tick);
        ticker.post(tick);
        adapter.setSaved(savedLinks());
        // Images resolved while he was reading are on disk now.
        adapter.notifyDataSetChanged();
    }

    private void buildTabs() {
        tabsRow.removeAllViews();
        for (final Categories.Category category : Categories.Category.values()) {
            boolean selected = category == selectedCategory;
            TextView chip = new TextView(this);
            chip.setText(category.label);
            chip.setTextSize(13f);
            int padH = dp(14);
            int padV = dp(8);
            chip.setPadding(padH, padV, padH, padV);
            GradientDrawable background = new GradientDrawable();
            background.setCornerRadius(dp(20));
            background.setColor(selected ? getColor(R.color.accent) : getColor(R.color.surface));
            chip.setBackground(background);
            chip.setTextColor(selected ? getColor(R.color.ink) : getColor(R.color.textMuted));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.setMarginEnd(dp(8));
            chip.setLayoutParams(params);
            chip.setOnClickListener(v -> {
                if (selectedCategory == category) {
                    return;
                }
                selectedCategory = category;
                prefs.incrementTab(category.id);
                buildTabs();
                applyFilter(search.getText().toString());
            });
            tabsRow.addView(chip);
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void askForNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !prefs.notifyNew()) {
            return;
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIFICATIONS) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            prefs.setNotifyNew(granted);
            Scheduler.apply(this);
            if (!granted) {
                Toast.makeText(this, R.string.permission_denied, Toast.LENGTH_LONG).show();
            }
        }
    }

    private Set<String> savedLinks() {
        Set<String> links = new HashSet<>();
        for (NewsItem item : savedStore.all()) {
            if (item.link != null) {
                links.add(item.link);
            }
        }
        return links;
    }

    @Override
    public void onSaveToggle(NewsItem item) {
        savedStore.toggle(item);
        adapter.setSaved(savedLinks());
        boolean nowSaved = savedStore.isSaved(item.link);
        Toast.makeText(this, nowSaved ? R.string.saved_toast : R.string.removed_toast, Toast.LENGTH_SHORT).show();
    }

    private void refresh(boolean showSpinner) {
        if (showSpinner) {
            progress.setVisibility(View.VISIBLE);
        }
        LinkResolver.get(this).startRefresh();
        setStatusBase(getString(R.string.loading));
        repository.refresh(new FeedRepository.Callback() {
            @Override
            public void onLoaded(List<NewsItem> items, boolean fromCache, int sourcesOk, String error) {
                progress.setVisibility(View.GONE);
                swipe.setRefreshing(false);
                if (items != null && !items.isEmpty()) {
                    allItems.clear();
                    allItems.addAll(items);
                    applyFilter(search.getText().toString());
                    String time = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
                    setStatusBase(getString(R.string.sources_label, sourcesOk) + " · " + time);
                } else {
                    String message = error != null ? getString(R.string.error_prefix) + error : getString(R.string.empty);
                    setStatusBase(message);
                    empty.setText(R.string.empty);
                    empty.setVisibility(adapter.getCount() == 0 ? View.VISIBLE : View.GONE);
                }
            }
        });
    }

    private void applyFilter(String query) {
        String q = query == null ? "" : query.trim();
        List<NewsItem> filtered = new ArrayList<>();
        for (NewsItem item : allItems) {
            boolean categoryOk = selectedCategory == Categories.Category.ALL
                    ? Categories.showsInAll(item)
                    : Categories.classify(item) == selectedCategory;
            if (!categoryOk) {
                continue;
            }
            if (q.isEmpty()
                    || (item.title != null && item.title.contains(q))
                    || (item.source != null && item.source.contains(q))) {
                filtered.add(item);
            }
        }
        adapter.setItems(filtered);
        if (filtered.isEmpty()) {
            empty.setText(q.isEmpty() ? R.string.category_empty : R.string.search_empty);
        }
        empty.setVisibility(filtered.isEmpty() ? View.VISIBLE : View.GONE);
    }

    @Override
    public void onOpen(NewsItem item) {
        if (item == null) {
            return;
        }
        if (item.link == null || item.link.isEmpty()) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            Intent intent = new Intent(this, ArticleActivity.class);
            // Google News links are resolved to the publisher's own address when the
            // thumbnail was fetched, which also skips Google's redirect page.
            String[] resolved = LinkResolver.get(this).cached(item.link);
            String target = resolved != null && resolved[0] != null && !resolved[0].isEmpty()
                    ? resolved[0] : item.link;
            intent.putExtra(ArticleActivity.EXTRA_URL, target);
            intent.putExtra(ArticleActivity.EXTRA_TITLE, item.title);
            startActivity(intent);
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.open_failed) + ": " + e.getClass().getSimpleName(),
                    Toast.LENGTH_LONG).show();
        }
    }
}
