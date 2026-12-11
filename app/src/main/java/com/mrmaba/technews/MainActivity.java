package com.mrmaba.technews;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.ImageButton;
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

public class MainActivity extends Activity implements NewsAdapter.OnSaveToggle {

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
    private final List<NewsItem> allItems = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);
        InsetsUtil.apply(findViewById(R.id.root));

        repository = new FeedRepository(this);
        savedStore = new SavedStore(this);
        prefs = new Prefs(this);
        adapter = new NewsAdapter(this, this);

        ListView list = findViewById(R.id.list);
        swipe = findViewById(R.id.swipe);
        status = findViewById(R.id.status);
        empty = findViewById(R.id.empty);
        progress = findViewById(R.id.progress);
        search = findViewById(R.id.search);
        ImageButton refresh = findViewById(R.id.refresh);
        ImageButton settings = findViewById(R.id.settings);
        ImageButton saved = findViewById(R.id.saved);

        swipe.setColorSchemeColors(getColor(R.color.accent));
        swipe.setProgressBackgroundColorSchemeColor(getColor(R.color.surface));
        list.setAdapter(adapter);
        adapter.setSaved(savedLinks());

        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                openArticle(adapter.getItem(position));
            }
        });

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

        NotificationHelper.ensureChannels(this);
        Scheduler.apply(this);
        askForNotificationPermission();

        repository.loadCached(new FeedRepository.Callback() {
            @Override
            public void onLoaded(List<NewsItem> items, boolean fromCache, int sourcesOk, String error) {
                allItems.clear();
                allItems.addAll(items);
                applyFilter(search.getText().toString());
                status.setText(getString(R.string.offline_cached));
            }
        });

        refresh(true);
    }

    @Override
    protected void onResume() {
        super.onResume();
        adapter.setSaved(savedLinks());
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
        status.setText(R.string.loading);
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
                    status.setText(getString(R.string.sources_label, sourcesOk) + " · " + time);
                } else {
                    String message = error != null ? getString(R.string.error_prefix) + error : getString(R.string.empty);
                    status.setText(message);
                    empty.setText(R.string.empty);
                    empty.setVisibility(adapter.getCount() == 0 ? View.VISIBLE : View.GONE);
                }
            }
        });
    }

    private void applyFilter(String query) {
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            adapter.setItems(allItems);
        } else {
            List<NewsItem> filtered = new ArrayList<>();
            for (NewsItem item : allItems) {
                if ((item.title != null && item.title.contains(q))
                        || (item.source != null && item.source.contains(q))) {
                    filtered.add(item);
                }
            }
            adapter.setItems(filtered);
        }
        empty.setText(q.isEmpty() ? R.string.empty : R.string.search_empty);
        empty.setVisibility(adapter.getCount() == 0 ? View.VISIBLE : View.GONE);
    }

    private void openArticle(NewsItem item) {
        if (item == null || item.link == null) {
            Toast.makeText(this, R.string.open_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(this, ArticleActivity.class);
        intent.putExtra(ArticleActivity.EXTRA_URL, item.link);
        intent.putExtra(ArticleActivity.EXTRA_TITLE, item.title);
        startActivity(intent);
    }
}
