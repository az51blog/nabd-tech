package com.mrmaba.technews;

import android.content.Context;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Row renderer for the headline list. */
public class NewsAdapter extends BaseAdapter {

    private final LayoutInflater inflater;
    private final List<NewsItem> items = new ArrayList<>();

    public NewsAdapter(Context context) {
        this.inflater = LayoutInflater.from(context);
    }

    public void setItems(List<NewsItem> newItems) {
        items.clear();
        if (newItems != null) {
            items.addAll(newItems);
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
            view.setTag(holder);
        }
        Holder holder = (Holder) view.getTag();
        NewsItem item = items.get(position);
        holder.headline.setText(item.title);
        holder.meta.setText(metaFor(item));
        ImageLoader.get().load(item.imageUrl, holder.thumb);
        return view;
    }

    private CharSequence metaFor(NewsItem item) {
        String when = item.publishedAt > 0
                ? DateUtils.getRelativeTimeSpanString(item.publishedAt, System.currentTimeMillis(),
                DateUtils.MINUTE_IN_MILLIS).toString()
                : "";
        return when.isEmpty() ? item.source : item.source + " · " + when;
    }

    private static class Holder {
        TextView headline;
        TextView meta;
        ImageView thumb;
    }
}
