package com.golda.patchertiktok;

import android.app.Activity;
import android.view.View;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Long-press the date on 48.x. Preserve an existing tap and any action on the flag. */
final class VideoInfoTap implements View.OnClickListener, View.OnLongClickListener,
        View.OnAttachStateChangeListener, Runnable {
    private static final String KEY = "com.golda.patchertiktok.videoInfo";
    private final WeakReference<TextView> target;
    private WeakReference<Object> owner;
    private WeakReference<Object> bound;
    private Method current;
    private String date;
    private boolean open;
    private boolean addedTap;

    private VideoInfoTap(TextView label) {
        target = new WeakReference<>(label);
    }

    static void bind(TextView label, Object panel, Method reader, Object post) {
        if (!Prefs.on(Prefs.VIDEO_INFO) || !label.isAttachedToWindow() || post == null || reader == null) return;
        String date = RegionFlag.without(label.getText().toString());
        if (!FeedDate.hasContent(date)) return;
        Object old = Hooks.getExtra(label, KEY);
        VideoInfoTap tap;
        if (old instanceof VideoInfoTap) tap = (VideoInfoTap) old;
        else {
            if (label.isLongClickable() || label.isTextSelectable()
                    || Reflect.get(Reflect.get(label, "mListenerInfo"), "mOnLongClickListener") != null) return;
            tap = new VideoInfoTap(label);
            Hooks.setExtra(label, KEY, tap);
            tap.addedTap = !label.isClickable() && !label.hasOnClickListeners() && label.getMovementMethod() == null;
            if (tap.addedTap) label.setOnClickListener(tap);
            label.setOnLongClickListener(tap);
            label.addOnAttachStateChangeListener(tap);
            Prefs.listen(tap);
        }
        tap.owner = new WeakReference<>(panel);
        tap.bound = new WeakReference<>(post);
        tap.current = reader;
        tap.date = date;
    }

    static boolean boundTo(TextView label, Object post) {
        if (label == null || !label.isAttachedToWindow() || !label.isShown() || !label.isLongClickable()) return false;
        Object extra = Hooks.getExtra(label, KEY);
        if (!(extra instanceof VideoInfoTap)) return false;
        VideoInfoTap tap = (VideoInfoTap) extra;
        return tap.bound != null && tap.bound.get() == post
                && tap.date.equals(RegionFlag.without(label.getText().toString()));
    }

    @Override public void run() {
        if (Prefs.on(Prefs.VIDEO_INFO)) return;
        TextView view = target.get();
        if (view == null) Prefs.unlisten(this);
        else if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) clear(view);
        else view.post(() -> { if (!Prefs.on(Prefs.VIDEO_INFO)) clear(view); });
    }

    @Override public void onViewAttachedToWindow(View view) { }
    @Override public void onViewDetachedFromWindow(View view) { clear(view); }

    private void clear(View view) {
        Prefs.unlisten(this);
        view.removeOnAttachStateChangeListener(this);
        if (Hooks.getExtra(view, KEY) != this) return;
        Hooks.setExtra(view, KEY, null);
        // TikTok can install its own handler on reuse. Never remove someone else's click.
        Object listeners = Reflect.get(view, "mListenerInfo");
        if (Reflect.get(listeners, "mOnLongClickListener") == this) {
            view.setOnLongClickListener(null);
            view.setLongClickable(false);
        }
        if (addedTap && Reflect.get(listeners, "mOnClickListener") == this) {
            view.setOnClickListener(null);
            view.setClickable(false);
        }
    }

    @Override public boolean onLongClick(View view) {
        if (open || !Prefs.on(Prefs.VIDEO_INFO)) return false;
        onClick(view);
        return open;
    }

    @Override public void onClick(View view) {
        if (open || !Prefs.on(Prefs.VIDEO_INFO) || !view.isShown() || Hooks.getExtra(view, KEY) != this) return;
        try {
            TextView label = target.get();
            if (label != view || !date.equals(RegionFlag.without(label.getText().toString()))) return;
            Object post = bound.get(), panel = owner.get();
            if (post == null || panel == null || current.invoke(panel) != post) return;
            Activity activity = Views.activity(view.getContext());
            if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
            List<VideoInfo.Fact> facts = VideoInfo.read(post, view.getResources().getConfiguration()
                    .getLocales().get(0), System.currentTimeMillis());
            if (facts.isEmpty()) return;
            List<DownloadSheet.Row> rows = new ArrayList<>(facts.size());
            for (VideoInfo.Fact fact : facts) {
                DownloadSheet.Row row = new DownloadSheet.Row(I18n.get(fact.name), fact.value, null, 0, false);
                row.arrow = false;
                if (fact.flag != null) row.image = new FlagDot(fact.flag,
                        Math.round(18 * view.getResources().getDisplayMetrics().density));
                rows.add(row);
            }
            open = true;
            DownloadSheet.showFacts(activity, rows, index -> RegionCard.copy(activity, facts.get(index).copy),
                    () -> open = false);
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ignored) {
            open = false;
        }
    }
}
