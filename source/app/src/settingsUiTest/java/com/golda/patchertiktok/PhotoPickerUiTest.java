package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.TextView;

import com.golda.patchertiktok.I18n.S;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowDialog;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Exercise the real grid and dialog with generated local test swatches and no network or disk saves. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {27, 35, 36}, qualifiers = "ru-rRU-w360dp-h800dp-notnight-xhdpi")
@LooperMode(LooperMode.Mode.PAUSED)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class PhotoPickerUiTest {
    private ActivityController<Activity> screen;
    private Activity activity;
    private Dialog dialog;
    private View root;
    private GridView grid;
    private final FakeLoader loader = new FakeLoader();
    private int cancellations;
    private final List<List<DownloadModels.Item>> jobs = new ArrayList<>();
    private boolean accepted = true;

    private static Bitmap swatch(int index) {
        int[] sky = {0xFF658AAE,0xFFC7684E,0xFF5A7773,0xFF454E78,0xFFA46646,0xFF4D7D9D};
        int[] mist = {0xFFFFDDBF,0xFFFFD796,0xFFD4D5AB,0xFFF5968A,0xFFFFEBAE,0xFFBAD2CF};
        int a = sky[index % sky.length], b = mist[index % mist.length];
        Bitmap frame = Bitmap.createBitmap(160, 200, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(frame);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0,0,45,165,a,b,Shader.TileMode.CLAMP));
        canvas.drawRect(0,0,160,200,paint);
        paint.setShader(null);
        paint.setColor(0xFFFFEACA);
        canvas.drawCircle(45 + index * 39 % 77, 60 + index * 21 % 43, 13 + index % 8, paint);
        for (int layer = 0; layer < 3; layer++) {
            android.graphics.Path ridge = new android.graphics.Path();
            ridge.moveTo(0, 200);
            for (int x = 0; x <= 160; x += 2) {
                double waves = Math.sin((x + index * 32 + layer * 24) / 33.0) * 18
                        + Math.cos((x - index * 42) / (14.0 + layer * 5)) * 8;
                ridge.lineTo(x, 117 + layer * 26 + (float) waves);
            }
            ridge.lineTo(160, 200);
            ridge.close();
            paint.setColor(a);
            canvas.drawPath(ridge, paint);
            paint.setColor((60 + layer * 55) << 24 | 0x00112639);
            canvas.drawPath(ridge, paint);
        }
        return frame;
    }

    private static final class FakeLoader implements PhotoPicker.Loader {
        int loads, closes;
        boolean defer;
        final List<Consumer<Bitmap>> tasks = new ArrayList<>();
        @Override public Runnable load(int position, List<String> urls, Consumer<Bitmap> display) {
            assertEquals("https://cdn.example/preview-" + (position + 1), urls.get(0));
            loads++;
            if (defer) tasks.add(display);
            else display.accept(swatch(position));
            return () -> { };
        }
        @Override public void close() { closes++; }
    }

    @Before public void setup() {
        screen = Robolectric.buildActivity(Activity.class).setup();
        activity = screen.get();
        I18n.use(Locale.forLanguageTag("ru-RU"));
    }

    @After public void cleanup() {
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
        idle();
        screen.close();
    }

    private static void idle() {
        shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
    }

    private void open(int size) {
        PhotoPicker picker = new PhotoPicker(activity, PhotoSelectionTest.photos(size),
                items -> { jobs.add(items); return accepted; }, () -> cancellations++, loader);
        DownloadSheet.showPhotos(activity, picker);
        idle();
        dialog = ShadowDialog.getLatestDialog();
        assertNotNull(dialog);
        assertTrue(dialog.isShowing());
        root = dialog.getWindow().getDecorView();
        grid = (GridView) find(root, null);
        assertNotNull(grid);
        assertEquals(size, grid.getCount());
        assertTrue(grid.getChildCount() > 0);
        assertTrue(loader.loads > 0 && loader.loads <= size);
    }

    private static View find(View view, String title) {
        if (title == null && view instanceof GridView) return view;
        if (title != null && ((view instanceof TextView && title.contentEquals(((TextView) view).getText()))
                || title.equals(view.getContentDescription()))) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                View result = find(group.getChildAt(i), title);
                if (result != null) return result;
            }
        }
        return null;
    }

    private View label(String text) {
        View target = find(root, text);
        assertNotNull(text, target);
        return target;
    }

    private void select(int position) {
        View tile = grid.getChildAt(position - grid.getFirstVisiblePosition());
        assertNotNull(tile);
        assertTrue(grid.performItemClick(tile, position, position));
        idle();
    }

    private void capture(String prefix) throws Exception {
        String path = System.getProperty("settings.screens");
        if (path == null) return;
        File dir = new File(path);
        assertTrue(dir.isDirectory() || dir.mkdirs());
        Bitmap shot = Bitmap.createBitmap(root.getWidth(), root.getHeight(), Bitmap.Config.ARGB_8888);
        try (FileOutputStream stream = new FileOutputStream(new File(dir,
                prefix + "-api" + android.os.Build.VERSION.SDK_INT + ".png"))) {
            root.draw(new Canvas(shot));
            assertTrue(shot.compress(Bitmap.CompressFormat.PNG, 100, stream));
        } finally { shot.recycle(); }
    }

    @Test public void visiblePreviewsAndAnExplicitConfirmationSaveOnlyOriginalsInOrder() throws Exception {
        open(8);
        assertFalse(label("Скачать (0)").isEnabled());
        assertTrue(jobs.isEmpty());
        select(4);
        select(1);
        assertTrue(grid.getChildAt(1).isActivated());
        assertFalse(grid.getChildAt(0).isActivated());
        assertTrue(jobs.isEmpty());
        assertEquals("Фото 2 из 8", grid.getChildAt(1).getContentDescription());
        assertTrue(grid.getChildAt(1).createAccessibilityNodeInfo().isChecked());
        capture("photo-picker-light");
        View go = label("Скачать (2)");
        assertTrue(go.performClick());
        go.performClick();
        idle();
        assertFalse(dialog.isShowing());
        assertEquals(1, jobs.size());
        assertEquals(2, jobs.get(0).size());
        assertEquals(2, jobs.get(0).get(0).photoNumber);
        assertEquals(5, jobs.get(0).get(1).photoNumber);
        assertEquals(0, cancellations);
        assertEquals(1, loader.closes);
    }

    @Test @Config(qualifiers = "ru-rRU-w320dp-h640dp-night-xhdpi")
    public void selectAllCanBeClearedAndCloseNeverDownloads() throws Exception {
        open(30);
        assertTrue(loader.loads < 30);
        label("Выбрать все").performClick();
        idle();
        assertTrue(label("Скачать (30)").isEnabled());
        label("Снять все").performClick();
        idle();
        assertFalse(label("Скачать (0)").isEnabled());
        select(0);
        select(2);
        capture("photo-picker-dark");
        label(I18n.get(S.CLOSE_PANEL)).performClick();
        idle();
        assertFalse(dialog.isShowing());
        assertTrue(jobs.isEmpty());
        assertEquals(1, cancellations);
        assertEquals(1, loader.closes);
    }

    @Test public void busyQueueLeavesTheSelectionOpenAndCancellationReleasesIt() {
        accepted = false;
        open(2);
        select(1);
        label("Скачать (1)").performClick();
        idle();
        assertEquals(1, jobs.size());
        assertTrue(dialog.isShowing());
        assertTrue(grid.getChildAt(1).isActivated());
        dialog.cancel();
        idle();
        assertEquals(1, cancellations);
        assertEquals(1, loader.closes);
    }

    @Test public void staleAndBrokenPreviewsCannotReplaceTheNextTileOrStartADownload() {
        loader.defer = true;
        open(4);
        ImageView first = (ImageView) grid.getChildAt(0);
        assertNull(first.getDrawable());
        int before = loader.tasks.size();
        View recycled = grid.getAdapter().getView(2, first, grid);
        assertSame(first, recycled);
        assertTrue(loader.tasks.size() > before);
        loader.tasks.get(0).accept(swatch(0));
        assertNull(first.getDrawable());
        loader.tasks.get(loader.tasks.size() - 1).accept(null);
        assertTrue(first.getContentDescription().toString().contains("Нет миниатюры"));
        dialog.cancel();
        idle();
        for (Consumer<Bitmap> task : loader.tasks) task.accept(null);
        assertEquals(1, loader.closes);
        assertTrue(jobs.isEmpty());
    }

    @Test public void decodeRejectsInvalidAndOversizedInputsAndSamplesLargeThumbnails() throws Exception {
        assertNull(PhotoPreviews.decode(new byte[0], 160));
        assertNull(PhotoPreviews.decode(new byte[800 * 1024], 160));
        assertNull(PhotoPreviews.decode(new byte[]{1, 2, 3}, 160));
        ByteArrayOutputStream data = new ByteArrayOutputStream();
        Bitmap image = Bitmap.createBitmap(1024, 800, Bitmap.Config.ARGB_8888);
        assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, data));
        image.recycle();
        Bitmap resized = PhotoPreviews.decode(data.toByteArray(), 144);
        assertNotNull(resized);
        assertTrue(resized.getWidth() >= 144 && resized.getWidth() < 288);
        assertTrue(resized.getHeight() < resized.getWidth());
        resized.recycle();
    }
}
