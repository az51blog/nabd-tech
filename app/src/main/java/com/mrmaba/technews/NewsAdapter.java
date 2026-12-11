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
    private boolean repaintPosted;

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
            holder.summary = view.findViewById(R.id.summary);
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
        bindSummary(item, holder.summary);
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

    /** The three-line summary, when the article produced one worth showing. */
    private void bindSummary(NewsItem item, TextView view) {
        String summary = summaryFor(item);
        if (summary == null || summary.isEmpty()) {
            view.setVisibility(View.GONE);
            view.setText("");
        } else {
            view.setText(summary);
            view.setVisibility(View.VISIBLE);
        }
    }

    public String summaryFor(NewsItem item) {
        if (item == null || item.link == null) {
            return "";
        }
        String[] known = resolver.cached(item.link);
        return known != null && known.length > 3 ? known[3] : "";
    }

    /** The image this row would use right now, or null when it has none yet. */
    public String imageFor(NewsItem item) {
        if (item == null) {
            return null;
        }
        if (item.imageUrl != null && !item.imageUrl.isEmpty()) {
            return item.imageUrl;
        }
        String[] known = resolver.cached(item.link);
        if (known != null && known[1] != null && !known[1].isEmpty()) {
            return known[1];
        }
        return null;
    }

    /** A late picture has to reach the row even if its view was rebound meanwhile. */
    private void repaintSoon() {
        if (repaintPosted) {
            return;
        }
        repaintPosted = true;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> {
            repaintPosted = false;
            notifyDataSetChanged();
        }, 350);
    }

    private void bindThumb(final NewsItem item, final ImageView thumb) {
        final String link = item.link;
        final Object token = link == null ? item.title : link;
        String image = item.imageUrl;
        String[] known = link == null ? null : resolver.cached(link);
        if ((image == null || image.isEmpty()) && known != null && known[1] != null && !known[1].isEmpty()) {
            image = known[1];
        }
        ImageLoader.get().loadChain(chain(image, item.outletHost), thumb, token);
        if (link != null && (image == null || image.isEmpty() || summaryFor(item).isEmpty())) {
            if (link != null) {
                bound.put(link, new WeakReference<>(thumb));
                resolver.request(link, item.title, (resolvedLink, resolvedUrl, imageUrl, summary) -> {
                    WeakReference<ImageView> reference = bound.get(resolvedLink);
                    ImageView view = reference == null ? null : reference.get();
                    if (view != null && imageUrl != null && !imageUrl.isEmpty()) {
                        ImageLoader.get().loadChain(chain(imageUrl, item.outletHost), view, resolvedLink);
                    }
                    repaintSoon();
                });
            }
        }
    }

    /**
     * What to put in the picture box, in order: the real picture, then the outlet's
     * logo, so a row is never left as a plain grey box.
     */
    private static String[] chain(String image, String outletHost) {
        if (image != null && !image.isEmpty()) {
            // A real picture is never swapped for a logo in the same request: if it
            // fails, the row keeps its placeholder, the counter shows it, and the
            // next refresh tries again.
            return new String[]{image};
        }
        if (outletHost != null && !outletHost.isEmpty()) {
            return new String[]{logoUrl(outletHost)};
        }
        return new String[0];
    }

    private static String logoUrl(String host) {
        return "https://www.google.com/s2/favicons?sz=128&domain=" + host;
    }

    private CharSequence metaFor(NewsItem item) {
        String when = ArabicTime.relative(item.publishedAt);
        return when.isEmpty() ? item.source : item.source + " \u00B7 " + when;
    }

    private static class Holder {
        TextView headline;
        TextView meta;
        TextView summary;
        ImageView thumb;
        ImageButton save;
    }
}
