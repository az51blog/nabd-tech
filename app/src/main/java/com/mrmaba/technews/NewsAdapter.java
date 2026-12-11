package com.mrmaba.technews;

import android.content.Context;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Row renderer for the headline list, with a save-for-later button. */
public class NewsAdapter extends BaseAdapter {

    public interface OnSaveToggle {
        void onSaveToggle(NewsItem item);
    }

    private final LayoutInflater inflater;
    private final OnSaveToggle saveToggle;
    private final List<NewsItem> items = new ArrayList<>();
    private final Set<String> saved = new HashSet<>();

    public NewsAdapter(Context context, OnSaveToggle saveToggle) {
        this.inflater = LayoutInflater.from(context);
        this.saveToggle = saveToggle;
    }

    public void setItems(List<NewsItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
        }
        notifyDataSetChanged();
    }

    public void setSaved(Set<String> links) {
        saved.clear();
        if (links != null) {
            saved.addAll(links);
        }
        notifyDataSetChanged();
    }

    public List<NewsItem> getItems() {
        return items;
    }

    @Override
    public int getCount() {
        return items.size();
    }

    @Override
    public NewsItem getItem(int position) {
        return items.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        View view = convertView;
        if (view == null) {
            view = inflater.inflate(R.layout.row_news, parent, false);
            Holder holder = new Holder();
            holder.headline = view.findViewById(R.id.headline);
            holder.meta = view.findViewById(R.id.meta);
            holder.thumb = view.findViewById(R.id.thumb);
            holder.save = view.findViewById(R.id.save);
            view.setTag(holder);
        }
        Holder holder = (Holder) view.getTag();
        final NewsItem item = items.get(position);
        holder.headline.setText(item.title);
        holder.meta.setText(metaFor(item));
        ImageLoader.get().load(item.imageUrl, holder.thumb);
        boolean isSaved = item.link != null && saved.contains(item.link);
        holder.save.setImageResource(isSaved ? R.drawable.ic_bookmark_filled : R.drawable.ic_bookmark);
        holder.save.setOnClickListener(v -> {
            if (saveToggle != null) {
                saveToggle.onSaveToggle(item);
            }
        });
        return view;
    }

    private CharSequence metaFor(NewsItem item) {
        long published = item.publishedAt;
        long now = System.currentTimeMillis();
        if (published > now) {
            published = now;
        }
        String when = published > 0
                ? DateUtils.getRelativeTimeSpanString(published, now, DateUtils.MINUTE_IN_MILLIS).toString()
                : "";
        return when.isEmpty() ? item.source : item.source + " · " + when;
    }

    private static class Holder {
        TextView headline;
        TextView meta;
        ImageView thumb;
        ImageButton save;
    }
}
