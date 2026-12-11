package com.mrmaba.technews;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.view.WindowCompat;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The saved-for-later list, kept on the device. */
public class SavedActivity extends Activity implements NewsAdapter.OnSaveToggle, NewsAdapter.OnItemOpen {

    private SavedStore store;
    private NewsAdapter adapter;
    private TextView empty;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_saved);
        InsetsUtil.apply(findViewById(R.id.root));

        store = new SavedStore(this);
        adapter = new NewsAdapter(this, this, this);
        ListView list = findViewById(R.id.list);
        empty = findViewById(R.id.empty);
        ImageButton back = findViewById(R.id.back);
        back.setOnClickListener(v -> finish());

        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                onOpen(adapter.getItem(position));
            }
        });
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        List<NewsItem> items = store.all();
        adapter.setItems(items);
        adapter.setSaved(links(items));
        empty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private Set<String> links(List<NewsItem> items) {
        Set<String> links = new HashSet<>();
        for (NewsItem item : items) {
            if (item.link != null) {
                links.add(item.link);
            }
        }
        return links;
    }

    @Override
    public void onOpen(NewsItem item) {
        if (item == null || item.link == null) {
            return;
        }
        Intent intent = new Intent(SavedActivity.this, ArticleActivity.class);
        intent.putExtra(ArticleActivity.EXTRA_URL, item.link);
        intent.putExtra(ArticleActivity.EXTRA_TITLE, item.title);
        startActivity(intent);
    }

    @Override
    public void onSaveToggle(NewsItem item) {
        store.remove(item.link);
        load();
        Toast.makeText(this, R.string.removed_toast, Toast.LENGTH_SHORT).show();
    }
}
