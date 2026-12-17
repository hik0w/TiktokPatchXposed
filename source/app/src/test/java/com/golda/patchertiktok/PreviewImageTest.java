package com.golda.patchertiktok;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import org.junit.Test;
import static org.junit.Assert.*;

public class PreviewImageTest {
    @Test public void rejectsOversizeEmptyAndMisreportedPreviews() throws IOException {
        byte[] bytes = new byte[32769];
        assertNull(PreviewImage.read(new ByteArrayInputStream(bytes), -1, 32768));
        assertNull(PreviewImage.read(new ByteArrayInputStream(bytes), 1, 32768));
        ByteArrayInputStream source = new ByteArrayInputStream(bytes);
        assertNull(PreviewImage.read(source, bytes.length, 1000));
        assertEquals(bytes.length, source.available());
        assertArrayEquals(bytes, PreviewImage.read(source, -1, bytes.length));
        assertNull(PreviewImage.read(source, 0, bytes.length));
    }

    @Test public void decodingBoundsRespectPortraitLandscapeAndSmallSources() throws IOException {
        assertEquals(1, PreviewImage.sample(80, 80, 160));
        assertEquals(8, PreviewImage.sample(1280, 900, 160));
        assertEquals(16, PreviewImage.sample(1200, 2600, 160));
        assertEquals(1 << 30, PreviewImage.sample(Integer.MAX_VALUE, 1, 1));
        assertThrows(IOException.class, () -> PreviewImage.sample(-1, 90, 160));
    }

    @Test public void interruptedActivityDoesNotReadTheNextPicture() throws IOException {
        ByteArrayInputStream source = new ByteArrayInputStream(new byte[8]);
        try {
            Thread.currentThread().interrupt();
            assertNull(PreviewImage.read(source, 8, 8));
            assertEquals(8, source.available());
        } finally {
            Thread.interrupted();
        }
    }
}
