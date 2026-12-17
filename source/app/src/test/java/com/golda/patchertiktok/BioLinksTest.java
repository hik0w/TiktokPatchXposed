package com.golda.patchertiktok;

import static org.junit.Assert.*;

import java.util.Arrays;
import java.util.Collections;
import org.junit.Test;

public class BioLinksTest {
    @Test public void extractsTheActualHostAndKeepsTheOriginalPathAndQuery() {
        assertEquals(Arrays.asList("https://example.com", "http://www.example.org:8080/a?b=1&c=2#q",
                        "https://example.org/a_(b)"),
                BioLinks.find("Сайт: example.com,\n«http://www.example.org:8080/a?b=1&c=2#q» (https://example.org/a_(b))."));
        assertEquals("www.example.org:8080", BioLinks.label("HTTP://WWW.EXAMPLE.ORG:8080/a"));
        assertEquals(Collections.singletonList("https://example.com"),
                BioLinks.find("example.com https://example.com example.com"));
        assertEquals("xn--e1afmkfd.xn--p1ai", BioLinks.label("https://xn--e1afmkfd.xn--p1ai/"));
    }

    @Test public void neitherDeepLinksNorTrackingTextAreReinterpretedAsWebDestinations() {
        for (String value : new String[]{null, "", "@username.test", "somebody@example.org", "https://",
                "intent://example.org/#Intent;scheme=https;end", "file://example.org/x",
                "https://tiktok.com", "www.tiktok.com/path?url=https://example.com", "//example.org",
                "javascript:https://test.org", "https://trusted.example@bad.example.org/path", "hello...world",
                "https://good.org:90000/path", "example.org:0/test", "https://example.com:", "example.com:/a",
                "127.0.0.1", "https://not_a_host.com",
                "https://ex.org/\u202Eexample.org", "https://example.com\\@not.example", "www.a.2",
                "https://example.net/%zz", "v4.6.0", "https://example.org/" + "a".repeat(2050)}) {
            assertTrue(value, BioLinks.find(value).isEmpty());
        }
    }

    @Test public void selectionIsBoundedForVeryLongOrRepeatedDescriptions() {
        assertEquals(6, BioLinks.find("a.example b.example c.example d.example e.example f.example g.example").size());
        assertTrue(BioLinks.find("example.org ".repeat(800)).isEmpty());
        assertNull(BioLinks.label("not a url"));
    }
}
