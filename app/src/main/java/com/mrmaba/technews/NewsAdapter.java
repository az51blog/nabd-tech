package com.mrmaba.technews;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Row renderer for the headline list. The picture arrives late: the row keeps its
 * placeholder, and when the link resolver finds an image the row is filled in.
 */
public class NewsAdapter extends BaseAdapter {

    public interface OnSaveToggle {
        void onSaveToggle(NewsItem item);
    }

    public interface OnItemOpen {
        void onOpen(NewsItem item);
    }

    private final LayoutInflater inflater;
    private final OnSaveToggle saveToggle;
    private final OnItemOpen openListener;
    private final LinkResolver resolver;
    private final List<NewsItem> items = new ArrayList<>();
    private final Set<String> saved = new HashSet<>();
    private final Map<String, WeakReference<ImageView>> bound = new ConcurrentHashMap<>();

    public NewsAdapter(Context context, OnSaveToggle saveToggle, OnItemOpen openListener) {
        this.inflater = LayoutInflater.from(context);
        this.saveToggle = saveToggle;
        this.openListener = openListener;
        this.resolver = LinkResolver.get(context);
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
            // A focusable child would swallow the row tap on some devices.
            holder.save.setFocusable(false);
            holder.save.setFocusableInTouchMode(false);
            view.setTag(holder);
        }
        Holder holder = (Holder) view.getTag();
        final NewsItem item = items.get(position);
        holder.headline.setText(item.title);
        holder.meta.setText(metaFor(item));
        bindThumb(item, holder.thumb);
        boolean isSaved = item.link != null && saved.contains(item.link);
        holder.save.setImageResource(isSaved ? R.drawable.ic_bookmark_filled : R.drawable.ic_bookmark);
        holder.save.setOnClickListener(v -> {
            if (saveToggle != null) {
                saveToggle.onSaveToggle(item);
            }
        });
        // Open from the row itself rather than relying on ListView item clicks.
        view.setOnClickListener(v -> {
            if (openListener != null) {
                openListener.onOpen(item);
            }
        });
        return view;
    }

    private void bindThumb(final NewsItem item, final ImageView thumb) {
        final String link = item.link;
        String image = item.imageUrl;
        if (image == null || image.isEmpty()) {
            String[] known = resolver.cached(link);
            if (known != null && known[1] != null && !known[1].isEmpty()) {
                image = known[1];
            }
        }
        ImageLoader.get().load(image, thumb, link == null ? item.title : link);
        if ((image == null || image.isEmpty()) && link != null) {
            bound.put(link, new WeakReference<>(thumb));
            resolver.request(link, (resolvedLink, resolvedUrl, imageUrl) -> {
                if (imageUrl == null || imageUrl.isEmpty()) {
                    return;
                }
                WeakReference<ImageView> reference = bound.get(resolvedLink);
                ImageView view = reference == null ? null : reference.get();
                if (view != null) {
                    ImageLoader.get().load(imageUrl, view, resolvedLink);
                }
            });
        }
    }

    private CharSequence metaFor(NewsItem item) {
        String when = ArabicTime.relative(item.publishedAt);
        return when.isEmpty() ? item.source : item.source + " \u00B7 " + when;
    }

    private static class Holder {
        TextView headline;
        TextView meta;
        ImageView thumb;
        ImageButton save;
    }
}
