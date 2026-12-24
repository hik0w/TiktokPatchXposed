package com.golda.patchertiktok;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** Menu silhouettes and controls share a 24-unit grid. Build paths once per drawable. */
final class Glyph extends Drawable {
    enum Kind { BACK, CHEVRON, EXPAND, COLLAPSE, CHECK, SEARCH, FEED, PLAY, PALETTE, DOWNLOAD, COMMENT, GLOBE, GHOST, FLAME, ACCOUNT, INFO, INFO_FILLED, NOTE, IMAGE, SCROLL, FLASK, TEXT, TUNE, CLOSE, PLUS, RESET, BOOKMARK, BOOKMARK_FILLED, SORT, CALENDAR }

    private final Kind kind;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final int size;

    Glyph(Kind kind, int color, int sizePx) {
        this(kind, color, sizePx, false);
    }

    private Glyph(Kind kind, int color, int sizePx, boolean category) {
        this.kind = kind;
        this.size = sizePx;
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        if (category) categoryPath();
        else outline();
    }

    /** Filled category silhouettes for hosts missing the matching scalable icon. */
    static Glyph category(Kind kind, int color, int sizePx) {
        return new Glyph(kind, color, sizePx, true);
    }

    private void categoryPath() {
        paint.setStyle(Paint.Style.FILL);
        path.setFillType(Path.FillType.EVEN_ODD);
        switch (kind) {
            case ACCOUNT:
                path.addCircle(12f, 7.3f, 4.1f, Path.Direction.CW);
                path.moveTo(3.8f, 20.7f);
                path.cubicTo(3.8f, 16.4f, 7.4f, 14f, 12f, 14f);
                path.cubicTo(16.6f, 14f, 20.2f, 16.4f, 20.2f, 20.7f);
                path.close();
                break;
            case FEED:
                path.addRoundRect(4, 2, 20, 22, 3.5f, 3.5f, Path.Direction.CW);
                path.addRoundRect(6.5f, 15, 11, 16.5f, 0.75f, 0.75f, Path.Direction.CW);
                path.addRoundRect(6.5f, 18, 13, 19.5f, 0.75f, 0.75f, Path.Direction.CW);
                for (int i = 0; i < 3; i++) path.addCircle(16.5f, 11 + i * 3.5f, 1.15f, Path.Direction.CW);
                break;
            case PLAY:
                path.addCircle(12, 12, 10, Path.Direction.CW);
                path.moveTo(9.5f, 8);
                path.quadTo(9.5f, 7, 10.4f, 7.5f);
                path.lineTo(17, 11.4f);
                path.quadTo(18, 12, 17, 12.6f);
                path.lineTo(10.4f, 16.5f);
                path.quadTo(9.5f, 17, 9.5f, 16);
                path.close();
                break;
            case PALETTE:
                path.moveTo(12, 2.5f);
                path.cubicTo(5.5f, 2.5f, 1.5f, 7.1f, 1.5f, 12.5f);
                path.cubicTo(1.5f, 18, 6, 21.5f, 11.5f, 21.5f);
                path.cubicTo(14.5f, 21.5f, 15, 20, 13.9f, 18);
                path.cubicTo(12.7f, 15.8f, 14.4f, 14.6f, 17, 14.6f);
                path.cubicTo(24.4f, 14.6f, 23.8f, 8.5f, 19.1f, 4.9f);
                path.quadTo(16.3f, 2.5f, 12, 2.5f);
                path.close();
                path.addCircle(5.6f, 12, 1.5f, Path.Direction.CW);
                path.addCircle(8.5f, 7.6f, 1.6f, Path.Direction.CW);
                path.addCircle(13.9f, 6.7f, 1.6f, Path.Direction.CW);
                path.addCircle(18.5f, 9.7f, 1.5f, Path.Direction.CW);
                break;
            case COMMENT:
                path.moveTo(12, 2.5f);
                path.cubicTo(18, 2.5f, 22.5f, 6.5f, 22.5f, 11.3f);
                path.cubicTo(22.5f, 16.8f, 16.8f, 20.7f, 11.4f, 22);
                path.quadTo(10.4f, 22.2f, 10.7f, 21.1f);
                path.lineTo(11, 19.8f);
                path.cubicTo(5.5f, 19.5f, 1.5f, 16, 1.5f, 11.3f);
                path.cubicTo(1.5f, 6.5f, 6, 2.5f, 12, 2.5f);
                path.close();
                for (int i = 0; i < 3; i++) path.addCircle(7.5f + i * 4.5f, 11.2f, 1.35f, Path.Direction.CW);
                break;
            case DOWNLOAD:
                path.moveTo(10, 2.5f);
                path.lineTo(14, 2.5f);
                path.lineTo(14, 10);
                path.lineTo(19, 10);
                path.quadTo(20, 10, 19.3f, 11);
                path.lineTo(12.6f, 18);
                path.quadTo(12, 18.6f, 11.4f, 18);
                path.lineTo(4.7f, 11);
                path.quadTo(4, 10, 5, 10);
                path.lineTo(10, 10);
                path.close();
                path.addRoundRect(4, 19.5f, 20, 22, 1.25f, 1.25f, Path.Direction.CW);
                break;
            case GHOST:
                // The row is named Privacy. Match the lock metaphor used by the host.
                path.addRoundRect(3.5f, 9, 20.5f, 22, 3, 3, Path.Direction.CW);
                path.moveTo(6.5f, 9);
                path.lineTo(6.5f, 7.5f);
                path.cubicTo(6.5f, 0, 17.5f, 0, 17.5f, 7.5f);
                path.lineTo(17.5f, 9);
                path.lineTo(15, 9);
                path.lineTo(15, 7.5f);
                path.cubicTo(15, 3.3f, 9, 3.3f, 9, 7.5f);
                path.lineTo(9, 9);
                path.close();
                path.addRoundRect(11, 13, 13, 18, 1, 1, Path.Direction.CW);
                break;
            case GLOBE:
                // Filled meridians, with open gaps legible even at 18dp.
                path.addCircle(12, 12, 10, Path.Direction.CW);
                Path cuts = new Path();
                cuts.addRect(1, 8, 23, 9.4f, Path.Direction.CW);
                cuts.addRect(1, 14.6f, 23, 16, Path.Direction.CW);
                Path meridians = new Path();
                meridians.setFillType(Path.FillType.EVEN_ODD);
                meridians.addOval(6.4f, 0.8f, 17.6f, 23.2f, Path.Direction.CW);
                meridians.addOval(7.9f, 2, 16.1f, 22, Path.Direction.CW);
                path.op(cuts, Path.Op.DIFFERENCE);
                path.op(meridians, Path.Op.DIFFERENCE);
                break;
            case FLAME:
                path.moveTo(14, 1.4f);
                path.cubicTo(9, 4.4f, 9.4f, 8, 7.9f, 10.6f);
                path.quadTo(6.5f, 9.5f, 6.3f, 7.7f);
                path.cubicTo(1, 12, 2.6f, 21.8f, 12, 22);
                path.cubicTo(21, 22, 23.2f, 12.6f, 18.6f, 6.6f);
                path.quadTo(17.9f, 9.7f, 15.6f, 11.2f);
                path.cubicTo(16.2f, 7.6f, 13.9f, 6.3f, 14, 1.4f);
                path.close();
                break;
            case FLASK:
                path.moveTo(8, 2);
                path.lineTo(16, 2);
                path.lineTo(16, 4.5f);
                path.lineTo(15, 4.5f);
                path.lineTo(15, 9);
                path.lineTo(21, 18.5f);
                path.quadTo(23, 22, 19.4f, 22);
                path.lineTo(4.6f, 22);
                path.quadTo(1, 22, 3, 18.5f);
                path.lineTo(9, 9);
                path.lineTo(9, 4.5f);
                path.lineTo(8, 4.5f);
                path.close();
                path.moveTo(10.9f, 4.5f);
                path.lineTo(13.1f, 4.5f);
                path.lineTo(13.1f, 9.7f);
                path.lineTo(16.3f, 15);
                path.quadTo(13, 13.1f, 10, 14.7f);
                path.quadTo(8.8f, 15.3f, 7.6f, 15);
                path.lineTo(10.9f, 9.7f);
                path.close();
                break;
            default:
                paint.setStyle(Paint.Style.STROKE);
                outline();
        }
    }

    @Override public int getIntrinsicWidth() { return size; }

    @Override public int getIntrinsicHeight() { return size; }

    @Override
    public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        float unit = Math.min(bounds.width(), bounds.height()) / 24f;
        canvas.save();
        canvas.translate(bounds.left + (bounds.width() - 24 * unit) / 2f, bounds.top + (bounds.height() - 24 * unit) / 2f);
        canvas.scale(unit, unit);
        if ((kind == Kind.BACK || kind == Kind.CHEVRON)
                && getLayoutDirection() == android.view.View.LAYOUT_DIRECTION_RTL) {
            canvas.scale(-1, 1, 12, 12);
        }
        canvas.drawPath(path, paint);
        canvas.restore();
    }

    private void outline() {
        switch (kind) {
            case BACK:
                paint.setStrokeWidth(2.2f);
                path.moveTo(20.5f, 12f);
                path.lineTo(3.5f, 12f);
                path.moveTo(10.5f, 4.5f);
                path.lineTo(3.2f, 12f);
                path.lineTo(10.5f, 19.5f);
                break;
            case EXPAND:
            case COLLAPSE:
                paint.setStrokeWidth(2f);
                boolean down = kind == Kind.EXPAND;
                path.moveTo(5f, down ? 9f : 15f);
                path.lineTo(12f, down ? 16f : 8f);
                path.lineTo(19f, down ? 9f : 15f);
                break;
            case CHEVRON:
                paint.setStrokeWidth(1.9f);
                path.moveTo(9f, 5f);
                path.lineTo(16f, 12f);
                path.lineTo(9f, 19f);
                break;
            case CHECK:
                paint.setStrokeWidth(2.5f);
                path.moveTo(4f, 12f);
                path.lineTo(9.5f, 17.5f);
                path.lineTo(20f, 7f);
                break;
            case TUNE:
                paint.setStrokeWidth(1.9f);
                path.moveTo(3f, 7f);
                path.lineTo(6f, 7f);
                path.addCircle(8.5f, 7f, 2.5f, Path.Direction.CW);
                path.moveTo(11f, 7f);
                path.lineTo(21f, 7f);
                path.moveTo(3f, 17f);
                path.lineTo(13f, 17f);
                path.addCircle(15.5f, 17f, 2.5f, Path.Direction.CW);
                path.moveTo(18f, 17f);
                path.lineTo(21f, 17f);
                break;
            case RESET:
                paint.setStrokeWidth(1.9f);
                path.moveTo(4, 4);
                path.lineTo(4, 10);
                path.lineTo(10, 10);
                path.moveTo(4.3f, 9.5f);
                path.cubicTo(5.4f, 5.2f, 10.1f, 2.8f, 14.4f, 4.1f);
                path.cubicTo(18.9f, 5.4f, 21.3f, 10f, 20f, 14.5f);
                path.cubicTo(18.2f, 21f, 9.6f, 22.7f, 5.3f, 17.1f);
                break;
            case BOOKMARK:
            case BOOKMARK_FILLED:
                paint.setStrokeWidth(1.9f);
                if (kind == Kind.BOOKMARK_FILLED) paint.setStyle(Paint.Style.FILL_AND_STROKE);
                path.moveTo(5, 5);
                path.quadTo(5, 3, 7, 3);
                path.lineTo(17, 3);
                path.quadTo(19, 3, 19, 5);
                path.lineTo(19, 21);
                path.lineTo(12, 16.4f);
                path.lineTo(5, 21);
                path.close();
                break;
            case SORT:
                paint.setStrokeWidth(2.1f);
                path.moveTo(7.5f, 19.5f);
                path.lineTo(7.5f, 4.5f);
                path.moveTo(3.5f, 8.5f);
                path.lineTo(7.5f, 4.5f);
                path.lineTo(11.5f, 8.5f);
                path.moveTo(16.5f, 4.5f);
                path.lineTo(16.5f, 19.5f);
                path.moveTo(12.5f, 15.5f);
                path.lineTo(16.5f, 19.5f);
                path.lineTo(20.5f, 15.5f);
                break;
            case CALENDAR:
                paint.setStrokeWidth(1.9f);
                path.addRoundRect(3.5f, 5, 20.5f, 20.5f, 3, 3, Path.Direction.CW);
                path.moveTo(3.5f, 10);
                path.lineTo(20.5f, 10);
                path.moveTo(8, 3);
                path.lineTo(8, 6.5f);
                path.moveTo(16, 3);
                path.lineTo(16, 6.5f);
                break;
            case PLUS:
                paint.setStrokeWidth(2.1f);
                path.moveTo(4f, 12f);
                path.lineTo(20f, 12f);
                path.moveTo(12f, 4f);
                path.lineTo(12f, 20f);
                break;
            case CLOSE:
                paint.setStrokeWidth(2f);
                path.moveTo(5.5f, 5.5f);
                path.lineTo(18.5f, 18.5f);
                path.moveTo(18.5f, 5.5f);
                path.lineTo(5.5f, 18.5f);
                break;
            case SEARCH:
                paint.setStrokeWidth(2f);
                path.addCircle(10.5f, 10.5f, 6.5f, Path.Direction.CW);
                path.moveTo(15.5f, 15.5f);
                path.lineTo(20.5f, 20.5f);
                break;
            case FEED:
                // Stacked cards: the feed.
                paint.setStrokeWidth(2f);
                path.addRoundRect(6f, 3.5f, 18f, 16.5f, 2.5f, 2.5f, Path.Direction.CW);
                path.moveTo(8f, 20.5f);
                path.lineTo(16f, 20.5f);
                break;
            case PLAY:
                paint.setStrokeWidth(2f);
                path.moveTo(8f, 5f);
                path.lineTo(19f, 12f);
                path.lineTo(8f, 19f);
                path.close();
                break;
            case PALETTE:
                paint.setStrokeWidth(2f);
                path.addRoundRect(3.5f, 5f, 20.5f, 19f, 3f, 3f, Path.Direction.CW);
                path.moveTo(3.5f, 9.5f);
                path.lineTo(20.5f, 9.5f);
                path.moveTo(9f, 9.5f);
                path.lineTo(9f, 19f);
                break;
            case DOWNLOAD:
                paint.setStrokeWidth(2f);
                path.moveTo(12f, 3.5f);
                path.lineTo(12f, 15f);
                path.moveTo(7f, 10.5f);
                path.lineTo(12f, 15.5f);
                path.lineTo(17f, 10.5f);
                path.moveTo(4.5f, 20f);
                path.lineTo(19.5f, 20f);
                break;
            case IMAGE:
                paint.setStrokeWidth(2f);
                path.addRoundRect(3.5f, 4.5f, 20.5f, 19.5f, 3f, 3f, Path.Direction.CW);
                path.moveTo(4f, 17f);
                path.lineTo(9f, 12f);
                path.lineTo(13f, 16f);
                path.lineTo(15.5f, 13.5f);
                path.lineTo(20f, 18f);
                path.addCircle(15.5f, 9f, 1.5f, Path.Direction.CW);
                break;
            case SCROLL:
                paint.setStrokeWidth(2f);
                path.moveTo(6.5f, 5.5f);
                path.lineTo(12f, 11f);
                path.lineTo(17.5f, 5.5f);
                path.moveTo(6.5f, 13f);
                path.lineTo(12f, 18.5f);
                path.lineTo(17.5f, 13f);
                break;
            case NOTE:
                paint.setStrokeWidth(2f);
                path.moveTo(9f, 17.5f);
                path.lineTo(9f, 5.5f);
                path.lineTo(19f, 3.5f);
                path.lineTo(19f, 15.5f);
                path.addCircle(6.5f, 17.5f, 2.5f, Path.Direction.CW);
                path.addCircle(16.5f, 15.5f, 2.5f, Path.Direction.CW);
                break;
            case TEXT:
                paint.setStrokeWidth(2f);
                path.moveTo(4.5f, 6.5f);
                path.lineTo(19.5f, 6.5f);
                path.moveTo(4.5f, 12f);
                path.lineTo(19.5f, 12f);
                path.moveTo(4.5f, 17.5f);
                path.lineTo(13.5f, 17.5f);
                break;
            case COMMENT:
                paint.setStrokeWidth(2f);
                path.moveTo(5.5f, 4.5f);
                path.lineTo(18.5f, 4.5f);
                path.quadTo(20.5f, 4.5f, 20.5f, 6.5f);
                path.lineTo(20.5f, 14f);
                path.quadTo(20.5f, 16f, 18.5f, 16f);
                path.lineTo(10f, 16f);
                path.lineTo(5.5f, 20f);
                path.lineTo(5.5f, 16f);
                path.quadTo(3.5f, 16f, 3.5f, 14f);
                path.lineTo(3.5f, 6.5f);
                path.quadTo(3.5f, 4.5f, 5.5f, 4.5f);
                path.close();
                break;
            case GLOBE:
                paint.setStrokeWidth(1.9f);
                path.addCircle(12f, 12f, 8.5f, Path.Direction.CW);
                path.addOval(8.2f, 3.5f, 15.8f, 20.5f, Path.Direction.CW);
                path.moveTo(3.5f, 12f);
                path.lineTo(20.5f, 12f);
                break;
            case GHOST:
                paint.setStrokeWidth(2f);
                path.moveTo(5f, 20f);
                path.lineTo(5f, 11f);
                path.cubicTo(5f, 2f, 19f, 2f, 19f, 11f);
                path.lineTo(19f, 20f);
                path.lineTo(16.5f, 18f);
                path.lineTo(14f, 20f);
                path.lineTo(12f, 18f);
                path.lineTo(10f, 20f);
                path.lineTo(7.5f, 18f);
                path.close();
                path.addCircle(9.5f, 10.5f, 0.6f, Path.Direction.CW);
                path.addCircle(14.5f, 10.5f, 0.6f, Path.Direction.CW);
                break;
            case FLAME:
                paint.setStrokeWidth(2f);
                path.moveTo(12f, 21f);
                path.cubicTo(7f, 21f, 5f, 17.5f, 5.5f, 14f);
                path.cubicTo(6f, 10.5f, 9f, 9f, 9.5f, 5f);
                path.cubicTo(12f, 7f, 13f, 9f, 12.5f, 11.5f);
                path.cubicTo(14f, 10.5f, 15f, 9.5f, 15.5f, 8f);
                path.cubicTo(18f, 10.5f, 19f, 13f, 18.5f, 15.5f);
                path.cubicTo(18f, 19f, 15.5f, 21f, 12f, 21f);
                path.close();
                break;
            case ACCOUNT:
                paint.setStrokeWidth(1.9f);
                path.addCircle(12f, 7.3f, 4.1f, Path.Direction.CW);
                path.moveTo(3.8f, 20.7f);
                path.cubicTo(3.8f, 16.4f, 7.4f, 14f, 12f, 14f);
                path.cubicTo(16.6f, 14f, 20.2f, 16.4f, 20.2f, 20.7f);
                path.close();
                break;
            case INFO_FILLED:
                paint.setStyle(Paint.Style.FILL);
                path.setFillType(Path.FillType.EVEN_ODD);
                path.addCircle(12f, 12f, 9.5f, Path.Direction.CW);
                path.addCircle(12f, 7.8f, 1.25f, Path.Direction.CW);
                path.addRoundRect(11, 10.4f, 13, 17.5f, 1, 1, Path.Direction.CW);
                break;
            case INFO:
                paint.setStrokeWidth(2f);
                path.addCircle(12f, 12f, 8.5f, Path.Direction.CW);
                path.moveTo(12f, 11f);
                path.lineTo(12f, 16.5f);
                path.addCircle(12f, 7.8f, 0.5f, Path.Direction.CW);
                break;
            case FLASK:
                // A lab flask: neck, wide base, a liquid line.
                paint.setStrokeWidth(2f);
                path.moveTo(9.5f, 3.5f);
                path.lineTo(14.5f, 3.5f);
                path.moveTo(10.5f, 3.5f);
                path.lineTo(10.5f, 9.5f);
                path.lineTo(5.2f, 18.2f);
                path.quadTo(4.5f, 20.5f, 7f, 20.5f);
                path.lineTo(17f, 20.5f);
                path.quadTo(19.5f, 20.5f, 18.8f, 18.2f);
                path.lineTo(13.5f, 9.5f);
                path.lineTo(13.5f, 3.5f);
                path.moveTo(7.5f, 14.5f);
                path.lineTo(16.5f, 14.5f);
                break;
        }
    }

    @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }

    @Override public void setColorFilter(ColorFilter filter) { paint.setColorFilter(filter); invalidateSelf(); }

    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
