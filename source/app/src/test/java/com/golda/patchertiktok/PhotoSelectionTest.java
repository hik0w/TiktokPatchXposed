package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TimeZone;

public class PhotoSelectionTest {
    static final class Frame {
        DownloadModelsTest.Address thumbnail, displayImageNoWatermark, labelThumb, labelLarge;
        Frame(int i) {
            thumbnail = new DownloadModelsTest.Address("preview-" + i);
            displayImageNoWatermark = new DownloadModelsTest.Address("original-" + i);
        }
    }

    static List<DownloadModels.Item> photos(int count) {
        List<Frame> frames = new ArrayList<>();
        for (int i = 1; i <= count; i++) frames.add(new Frame(i));
        return DownloadModels.photos(frames);
    }

    @Test public void savingASubsetPreservesOriginalNamesAndOrderRegardlessOfTapOrder() {
        PhotoSelection selection = new PhotoSelection(photos(12));
        selection.toggle(10);
        selection.toggle(1);
        selection.toggle(99);
        selection.toggle(-1);
        assertEquals(2, selection.count());
        assertFalse(selection.all());
        List<DownloadModels.Item> chosen = selection.selected();
        assertSame(selection.photos.get(1), chosen.get(0));
        assertEquals(11, chosen.get(1).photoNumber);
        assertEquals("https://cdn.example/original-2", chosen.get(0).urls.get(0));
        assertEquals("https://cdn.example/preview-2", chosen.get(0).previews.get(0));
        assertEquals("clip_02.jpg", name(chosen.get(0), "clip"));
        assertEquals("slide-11.jpg", name(chosen.get(1), "slide-{n}"));
        selection.toggle(10);
        assertEquals("clip_02.jpg", name(selection.selected().get(0), "clip"));
        assertEquals(2, chosen.size());
        selection.toggleAll();
        assertTrue(selection.all());
        assertEquals(12, selection.count());
        selection.toggleAll();
        assertTrue(selection.selected().isEmpty());
    }

    private static String name(DownloadModels.Item item, String template) {
        return DownloadName.file(template, new DownloadName.Info("", "", "post", 0), item.kind, "",
                item.indexOr(1), item.countOr(1), "batch", "jpg", 0, TimeZone.getTimeZone("UTC"));
    }

    @Test public void incompleteOrDuplicatePreviewsLeaveTheOriginalPickerAvailable() {
        Frame frame = new Frame(1);
        Frame other = new Frame(2);
        frame.thumbnail = frame.displayImageNoWatermark;
        assertFalse(PhotoSelection.available(DownloadModels.photos(Arrays.asList(frame, other))));
        frame.thumbnail = new DownloadModelsTest.Address("hidden");
        frame.thumbnail.urlList = Arrays.asList("file:///local", "http://cdn.example/preview");
        List<DownloadModels.Item> set = DownloadModels.photos(Arrays.asList(frame, other));
        assertEquals(2, set.size());
        assertTrue(set.get(0).previews.isEmpty());
        assertFalse(PhotoSelection.available(set));
        assertFalse(PhotoSelection.available(photos(1)));
        assertFalse(PhotoSelection.available(photos(101)));
        assertFalse(PhotoSelection.available(Collections.emptyList()));
        assertFalse(PhotoSelection.available(null));
    }

    @Test public void anotherModelKeepsSeparateLargeAndThumbFieldsAndRejectsThumbOnly() {
        Frame other = new Frame(2);
        other.labelLarge = other.displayImageNoWatermark;
        other.displayImageNoWatermark = null;
        other.labelThumb = other.thumbnail;
        other.thumbnail = null;
        List<DownloadModels.Item> pair = DownloadModels.photos(Arrays.asList(new Frame(1), other));
        assertTrue(PhotoSelection.available(pair));
        assertTrue(pair.get(1).urls.get(0).endsWith("original-2"));
        assertTrue(pair.get(1).previews.get(0).endsWith("preview-2"));
        other.labelLarge = null;
        assertTrue(DownloadModels.photos(Arrays.asList(new Frame(1), other)).isEmpty());
    }

    @Test public void plainMediaStillUsesTheBatchPosition() {
        DownloadModels.Item single = photos(1).get(0);
        assertEquals(5, single.indexOr(5));
        assertEquals(18, single.countOr(18));
        assertFalse(PhotoSelection.available(Arrays.asList(single, single)));
    }
}
