package com.golda.patchertiktok;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.BaseAdapter;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.golda.patchertiktok.I18n.S;

import java.util.List;
import java.util.function.Consumer;

/** Choose original photos using separate low-resolution previews. Nothing is saved on a tile tap. */
final class PhotoPicker {
    interface Save { boolean submit(List<DownloadModels.Item> items); }
    interface Loader {
        Runnable load(int position, List<String> urls, Consumer<Bitmap> display);
        void close();
    }

    private final Activity host;
    private final PhotoSelection selection;
    private final Save save;
    private final Runnable cancel;
    private final Loader loader;
    private GridView grid;
    private TextView all, download;
    private boolean closed, submitted;
    private Palette palette;

    PhotoPicker(Activity host, List<DownloadModels.Item> items, Save save, Runnable cancel, Loader loader) {
        this.host = host;
        this.selection = new PhotoSelection(items);
        this.save = save;
        this.cancel = cancel;
        this.loader = loader;
    }

    static boolean show(Activity host, List<DownloadModels.Item> items, Save save, Runnable cancel) {
        if (host == null || host.isFinishing() || host.isDestroyed() || !PhotoSelection.available(items)) return false;
        ActivityManager memory = host.getSystemService(ActivityManager.class);
        PhotoPreviews loader = new PhotoPreviews(memory != null && memory.isLowRamDevice());
        try {
            DownloadSheet.showPhotos(host, new PhotoPicker(host, items, save, cancel, loader));
            return true;
        } catch (RuntimeException | LinkageError failure) {
            loader.close();
            return false;
        }
    }

    void dismissed() {
        if (closed) return;
        closed = true;
        try { loader.close(); }
        finally { if (!submitted) cancel.run(); }
    }

    View build(LinearLayout sheet, Palette colors, Runnable close) {
        palette = colors;
        android.widget.FrameLayout bar = new android.widget.FrameLayout(host);
        TextView title = label(I18n.get(S.DL_PICK_PHOTOS), 17);
        title.setPadding(dp(50), dp(8), dp(50), dp(8));
        if (android.os.Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        bar.addView(title, new android.widget.FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER));
        ImageView dismiss = new ImageView(host);
        dismiss.setImageDrawable(new Glyph(Glyph.Kind.CLOSE, colors.textPrimary, dp(22)));
        dismiss.setScaleType(ImageView.ScaleType.CENTER);
        dismiss.setContentDescription(I18n.get(S.CLOSE_PANEL));
        dismiss.setOnClickListener(Safe.click("photo picker", v -> close.run()));
        bar.addView(dismiss, new android.widget.FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER_VERTICAL | Gravity.END));
        sheet.addView(bar, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        int columns = Math.max(3, Math.min(6, host.getResources().getConfiguration().screenWidthDp / 112));
        int gap = dp(3);
        grid = new GridView(host) {
            @Override protected void onMeasure(int width, int height) {
                int available = MeasureSpec.getSize(width) - getPaddingLeft() - getPaddingRight();
                int size = Math.max(1, (available - gap * (columns - 1)) / columns);
                int rows = (selection.photos.size() + columns - 1) / columns;
                int desired = rows * tileHeight(size) + (rows - 1) * gap;
                int limit = Math.round(getResources().getDisplayMetrics().heightPixels * 0.57f);
                if (MeasureSpec.getMode(height) != MeasureSpec.UNSPECIFIED)
                    limit = Math.min(limit, Math.max(0, MeasureSpec.getSize(height) - dp(80)));
                super.onMeasure(width, MeasureSpec.makeMeasureSpec(Math.min(desired, limit), MeasureSpec.EXACTLY));
            }
        };
        grid.setPadding(dp(12), 0, dp(12), 0);
        grid.setNumColumns(columns);
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setHorizontalSpacing(gap);
        grid.setVerticalSpacing(gap);
        grid.setVerticalScrollBarEnabled(false);
        grid.setSelector(new ColorDrawable(0));
        grid.setAdapter(new Pictures());
        grid.setOnItemClickListener((parent, tile, position, id) -> {
            if (closed || submitted) return;
            selection.toggle(position);
            refresh();
        });
        sheet.addView(grid, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        LinearLayout actions = new LinearLayout(host);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(dp(12), dp(12), dp(12), 0);
        all = label("", 15);
        all.setBackground(button(colors.field));
        all.setOnClickListener(Safe.click("photo picker", v -> {
            if (closed || submitted) return;
            selection.toggleAll();
            refresh();
        }));
        download = label("", 15);
        download.setOnClickListener(Safe.click("photo picker", v -> {
            if (closed || submitted || selection.count() == 0 || host.isFinishing() || host.isDestroyed()) return;
            submitted = true;
            boolean accepted = false;
            try { accepted = save.submit(selection.selected()); }
            finally {
                submitted = accepted;
                if (accepted) close.run();
            }
        }));
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(0, MATCH_PARENT, 1f);
        first.setMarginEnd(dp(8));
        actions.addView(all, first);
        actions.addView(download, new LinearLayout.LayoutParams(0, MATCH_PARENT, 1.12f));
        sheet.addView(actions, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        refresh();
        return grid;
    }

    private void refresh() {
        all.setText(I18n.get(selection.all() ? S.PICK_NONE : S.PICK_ALL));
        int count = selection.count();
        download.setText(String.format(I18n.labelLocale(), I18n.get(S.PICK_DOWNLOAD), count));
        boolean ready = count > 0;
        download.setEnabled(ready);
        download.setTextColor(ready ? 0xFFFFFFFF : palette.textTertiary);
        download.setBackground(button(ready ? palette.accent : palette.field));
        for (int i = 0; i < grid.getChildCount(); i++) {
            View view = grid.getChildAt(i);
            if (view instanceof Tile) ((Tile) view).sync();
        }
    }

    private TextView label(String value, int sp) {
        TextView label = new TextView(host);
        label.setGravity(Gravity.CENTER);
        label.setText(value);
        label.setTextColor(palette.textPrimary);
        label.setTextSize(sp);
        label.setTypeface(Fonts.bold(host));
        label.setMinimumHeight(dp(48));
        label.setPadding(dp(6), dp(8), dp(6), dp(8));
        label.setIncludeFontPadding(false);
        return label;
    }

    private RippleDrawable button(int color) {
        GradientDrawable fill = new GradientDrawable();
        fill.setCornerRadius(dp(10));
        fill.setColor(color);
        return new RippleDrawable(ColorStateList.valueOf(0x22000000), fill, null);
    }

    private int dp(float value) { return Math.round(host.getResources().getDisplayMetrics().density * value); }
    private static int tileHeight(int size) { return Math.round(size * 1.24f); }

    private final class Pictures extends BaseAdapter {
        @Override public int getCount() { return selection.photos.size(); }
        @Override public DownloadModels.Item getItem(int position) { return selection.photos.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean hasStableIds() { return true; }
        @Override public View getView(int position, View recycled, ViewGroup parent) {
            Tile tile = recycled instanceof Tile ? (Tile) recycled : new Tile();
            tile.bind(position);
            return tile;
        }
    }

    /** The row and its index are checked again when a late image arrives after a fast scroll. */
    private final class Tile extends ImageView {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Glyph tick = new Glyph(Glyph.Kind.CHECK, 0xFFFFFFFF, dp(15));
        private final Glyph missing = new Glyph(Glyph.Kind.IMAGE, palette.textSecondary, dp(27));
        private final android.graphics.RectF badge = new android.graphics.RectF();
        private int position = -1;
        private int generation;
        private Runnable stop;
        private boolean unavailable;
        private boolean checked;
        private String number;

        Tile() {
            super(host);
            setScaleType(ScaleType.CENTER_CROP);
            setBackgroundColor(palette.field);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
            setFocusable(false);
            paint.setTypeface(Fonts.bold(host));
            paint.setTextAlign(Paint.Align.CENTER);
        }

        @Override protected void onMeasure(int width, int height) {
            int size = MeasureSpec.getSize(width);
            setMeasuredDimension(size, tileHeight(size));
        }

        void bind(int index) {
            if (position != index) {
                reset();
                position = index;
                number = String.format(I18n.labelLocale(), "%d", index + 1);
                description();
            }
            sync();
            if (isAttachedToWindow()) request();
        }

        private void request() {
            if (closed || position < 0 || getDrawable() != null || unavailable || stop != null) return;
            int request = ++generation;
            int index = position;
            stop = loader.load(index, selection.photos.get(index).previews, image -> {
                if (closed || request != generation || index != position) return;
                unavailable = image == null;
                setImageBitmap(image);
                description();
                invalidate();
            });
        }

        private void description() {
            String label = String.format(I18n.labelLocale(), I18n.get(S.PICK_POSITION), position + 1,
                    selection.photos.size());
            setContentDescription(unavailable ? label + ". " + I18n.get(S.PICK_NO_PREVIEW) : label);
        }

        void sync() {
            checked = selection.has(position);
            setActivated(checked);
            invalidate();
        }

        private void reset() {
            generation++;
            if (stop != null) stop.run();
            stop = null;
            setImageDrawable(null);
            unavailable = false;
        }

        @Override protected void onAttachedToWindow() {
            super.onAttachedToWindow();
            request();
        }

        @Override protected void onDetachedFromWindow() {
            reset();
            super.onDetachedFromWindow();
        }

        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo node) {
            super.onInitializeAccessibilityNodeInfo(node);
            node.setClassName("android.widget.CheckBox");
            node.setCheckable(true);
            node.setChecked(checked);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            int w = getWidth(), h = getHeight();
            if (position < 0) return;
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            if (unavailable) {
                int half = dp(14);
                missing.setBounds(w / 2 - half, h / 2 - half, w / 2 + half, h / 2 + half);
                missing.draw(canvas);
            }
            if (checked) canvas.drawColor(0x31000000);
            float x = rtl ? dp(18) : w - dp(18);
            float y = dp(18);
            float r = dp(10);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(checked ? palette.accent : 0x44000000);
            canvas.drawCircle(x, y, r, paint);
            paint.setColor(0xFFFFFFFF);
            paint.setStrokeWidth(dp(1.5f));
            paint.setStyle(Paint.Style.STROKE);
            canvas.drawCircle(x, y, r, paint);
            if (checked) {
                int half = dp(7);
                tick.setBounds((int) x - half, (int) y - half, (int) x + half, (int) y + half);
                tick.draw(canvas);
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setTextSize(dp(12));
            float width = Math.max(dp(21), paint.measureText(number) + dp(10));
            float start = rtl ? w - width - dp(6) : dp(6);
            badge.set(start, h - dp(25), start + width, h - dp(6));
            paint.setColor(0x8C000000);
            canvas.drawRoundRect(badge, dp(5), dp(5), paint);
            paint.setColor(0xFFFFFFFF);
            canvas.drawText(number, badge.centerX(), badge.centerY() - (paint.ascent() + paint.descent()) / 2, paint);
        }
    }
}
