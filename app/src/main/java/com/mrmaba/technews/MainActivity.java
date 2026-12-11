package com.mrmaba.technews;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private FeedRepository repository;
    private NewsAdapter adapter;
    private SwipeRefreshLayout swipe;
    private TextView status;
    private TextView empty;
    private ProgressBar progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        repository = new FeedRepository(getApplicationContext());
        adapter = new NewsAdapter(this);

        ListView list = findViewById(R.id.list);
        swipe = findViewById(R.id.swipe);
        status = findViewById(R.id.status);
        empty = findViewById(R.id.empty);
        progress = findViewById(R.id.progress);
        ImageButton refresh = findViewById(R.id.refresh);

        swipe.setColorSchemeColors(getColor(R.color.accent));
        swipe.setProgressBackgroundColorSchemeColor(getColor(R.color.surface));
        list.setAdapter(adapter);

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

        refresh.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refresh(true);
            }
        });

        repository.loadCached(new FeedRepository.Callback() {
            @Override
            public void onLoaded(List<NewsItem> items, boolean fromCache, int sourcesOk, String error) {
                show(items);
                status.setText(getString(R.string.offline_cached));
            }
        });

        refresh(true);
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
                    show(items);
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

    private void show(List<NewsItem> items) {
        adapter.setItems(items);
        empty.setVisibility(items == null || items.isEmpty() ? View.VISIBLE : View.GONE);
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
