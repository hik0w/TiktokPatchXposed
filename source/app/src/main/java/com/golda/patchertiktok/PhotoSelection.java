package com.golda.patchertiktok;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;

/** The displayed order is also the save order, even after selecting in reverse. */
final class PhotoSelection {
    final List<DownloadModels.Item> photos;
    private final BitSet checked = new BitSet();

    PhotoSelection(List<DownloadModels.Item> items) {
        if (!available(items)) throw new IllegalArgumentException("No carousel previews");
        photos = Collections.unmodifiableList(new ArrayList<>(items));
    }

    static boolean available(List<DownloadModels.Item> items) {
        if (items == null || items.size() < 2 || items.size() > 100) return false;
        for (int i = 0; i < items.size(); i++) {
            DownloadModels.Item item = items.get(i);
            if (item == null || item.kind != DownloadFormat.Kind.PHOTO || item.previews.isEmpty()
                    || item.photoNumber != i + 1 || item.photoTotal != items.size()) return false;
        }
        return true;
    }

    void toggle(int index) {
        if (index >= 0 && index < photos.size()) checked.flip(index);
    }

    void toggleAll() {
        if (all()) checked.clear();
        else checked.set(0, photos.size());
    }

    boolean all() { return count() == photos.size(); }
    boolean has(int index) { return index >= 0 && checked.get(index); }
    int count() { return checked.cardinality(); }

    List<DownloadModels.Item> selected() {
        List<DownloadModels.Item> result = new ArrayList<>(count());
        for (int i = checked.nextSetBit(0); i >= 0; i = checked.nextSetBit(i + 1)) result.add(photos.get(i));
        return Collections.unmodifiableList(result);
    }
}
