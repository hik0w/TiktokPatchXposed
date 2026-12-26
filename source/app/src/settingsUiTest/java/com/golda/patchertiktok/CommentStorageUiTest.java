package com.golda.patchertiktok;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.net.Uri;
import android.provider.MediaStore;
import android.provider.MediaStore.MediaColumns;

import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowContentResolver;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Collections;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {35, 36})
public class CommentStorageUiTest {
    private static final String ID = "7601015743739628822";
    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private ContentResolver resolver;
    private ShadowContentResolver store;
    private Uri row;
    private CommentExport job;

    @Before public void setup() throws Exception {
        resolver = RuntimeEnvironment.getApplication().getContentResolver();
        store = shadowOf(resolver);
        store.setNextDatabaseIdForInserts(0);
        row = Uri.withAppendedPath(MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), "1");
        store.registerOutputStream(row, bytes);
        job = new CommentExport(new Object(), new DownloadName.Info("user", null, ID, 0), false);
    }

    @Test public void publishesUtf8JsonInDownloadsOnlyAfterFinishing() throws Exception {
        String path = new CommentStorage(resolver, job).write((parent, cursor) -> {
            assertTrue(store.getUpdateStatements().isEmpty());
            return new JSONObject("{'status_code':0,'comments':[{'cid':'1','text':'Привет 🙂'}],'has_more':0}");
        }, true);
        assertEquals("Download/comments_" + ID, path);
        ContentValues metadata = store.getInsertStatements().get(0).getContentValues();
        assertEquals("comments.json", metadata.getAsString(MediaColumns.DISPLAY_NAME));
        assertEquals("application/json", metadata.getAsString(MediaColumns.MIME_TYPE));
        assertEquals(path, metadata.getAsString(MediaColumns.RELATIVE_PATH));
        assertEquals(1, metadata.getAsInteger(MediaColumns.IS_PENDING).intValue());
        JSONObject json = new JSONObject(bytes.toString("UTF-8"));
        assertEquals("Привет 🙂", json.getJSONArray("comments").getJSONObject(0).getString("text"));
        assertEquals(1, store.getUpdateStatements().size());
        ShadowContentResolver.UpdateStatement publish = store.getUpdateStatements().get(0);
        assertEquals(row, publish.getUri());
        assertEquals(0, publish.getContentValues().getAsInteger(MediaColumns.IS_PENDING).intValue());
        assertTrue(store.getDeletedUris().isEmpty());
    }

    @Test public void refusesToPublishWhenTheFirstPageFails() {
        assertThrows(IOException.class, () -> new CommentStorage(resolver, job).write((parent, cursor) -> null, false));
        assertTrue(store.getUpdateStatements().isEmpty());
        assertEquals(Collections.singletonList(row), store.getDeletedUris());
    }

    @Test public void removesPendingFileWhenWritingFails() {
        store.registerOutputStream(row, new OutputStream() {
            @Override public void write(int value) throws IOException { throw new IOException("full"); }
        });
        assertThrows(IOException.class, () -> new CommentStorage(resolver, job).write((parent, cursor) ->
                new JSONObject("{'status_code':0,'comments':[],'has_more':0}"), false));
        assertTrue(store.getUpdateStatements().isEmpty());
        assertEquals(Collections.singletonList(row), store.getDeletedUris());
    }
}
