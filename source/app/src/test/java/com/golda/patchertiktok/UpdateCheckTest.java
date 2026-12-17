package com.golda.patchertiktok;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UpdateCheckTest {
    @Test public void manualCheckJoinsTheAutomaticOneAndCanRetryAfterFailure() {
        UpdateCheck.Checks checks = new UpdateCheck.Checks();
        java.util.ArrayDeque<Runnable> jobs = new java.util.ArrayDeque<>();
        java.util.concurrent.CompletableFuture<UpdateCheck.Result> auto = checks.start(jobs::add, () -> null);
        java.util.concurrent.CompletableFuture<UpdateCheck.Result> manual = checks.start(jobs::add,
                () -> { throw new AssertionError("ran twice"); });
        org.junit.Assert.assertSame(auto, manual);
        assertEquals(1, jobs.size());
        int[] callbacks = {0};
        manual.whenComplete((result, error) -> callbacks[0]++);
        jobs.remove().run();
        assertEquals(1, callbacks[0]);
        assertNull(manual.join());
        java.util.concurrent.CompletableFuture<UpdateCheck.Result> broken =
                checks.start(jobs::add, () -> { throw new IllegalStateException(); });
        jobs.remove().run();
        assertTrue(broken.isCompletedExceptionally());
        UpdateCheck.Result ok = UpdateCheck.parseRelease("{\"tag_name\":\"v5.0.0\"}", 54, "4.5.0");
        org.junit.Assert.assertSame(ok, checks.start(Runnable::run, () -> ok).join());
    }

    @Test public void autoCheckHonorsTheDayBoundaryAndClockChanges() {
        long day = 86_400_000L;
        assertTrue(UpdateCheck.due(0, 100));
        assertFalse(UpdateCheck.due(100, 100 + day - 1));
        assertTrue(UpdateCheck.due(100, 100 + day));
        assertTrue(UpdateCheck.due(100, 99));
    }

    @Test public void onlyTopLevelStableTagsOpenThisProjectsReleasePage() {
        String nested = "{\"author\":{\"html_url\":\"https://example.com\",\"tag_name\":\"v9.0.0\"},"
                + "\"tag_name\":\"55-v4.6.1\",\"body\":\"\\\"prerelease\\\":true\"}";
        UpdateCheck.Result result = UpdateCheck.parseRelease(nested, 54, "4.5.0");
        assertNotNull(result);
        assertEquals("4.6.1", result.versionName);
        assertEquals("https://github.com/hik0w/TiktokPatchXposed/releases/tag/55-v4.6.1", result.url);
        for (String invalid : new String[]{null, "", "{}", "{", "{\"tag_name\":\"v5.0.1-preview.2\"}",
                "{\"tag_name\":\"999999999999999999-5.0.0\"}", "{\"tag_name\":\"junk\"}",
                "{\"release\":{\"tag_name\":\"v9.0.0\"}}", "{\"tag_name\":\"v1.0/other\"}"}) {
            assertNull(invalid, UpdateCheck.parseRelease(invalid, 54, "4.5.0"));
        }
    }

    @Test public void prereleasesSortBeforeFinalAndLongNumericPartsDoNotThrow() {
        assertTrue(UpdateCheck.compareSemver("4.5.0-preview.9", "4.5.0") < 0);
        assertTrue(UpdateCheck.compareSemver("v4.5.0-preview.10", "4.5.0-preview.9") > 0);
        assertTrue(UpdateCheck.compareSemver("4.5.1-preview.1", "4.5.0") > 0);
        assertEquals(0, UpdateCheck.compareSemver("v4.5+1234", "4.5.0"));
        assertTrue(UpdateCheck.compareSemver("4.99999999999999999999999", "4.11.0") > 0);
        assertTrue(UpdateCheck.compareSemver(null, "4.5.0") < 0);
        assertFalse(UpdateCheck.parseRelease("{\"tag_name\":\"54-4.5.0\"}", 54, "4.5.0-preview.9").newer);
    }

    @Test public void cachedTagWithHigherBuildCodeSurvivesOfflineCheckButClearsWhenCurrent() {
        long oldTime = Prefs.number(Prefs.UPDATE_LAST_CHECK), oldCode = Prefs.number(Prefs.UPDATE_CODE);
        String oldName = Prefs.text(Prefs.UPDATE_AVAILABLE), oldUrl = Prefs.text(Prefs.UPDATE_URL);
        int[] changes = {0};
        Runnable listener = () -> changes[0]++;
        Prefs.listen(listener);
        try {
            int current = BuildConfig.VERSION_CODE;
            UpdateCheck.Result result = UpdateCheck.parseRelease("{\"tag_name\":\"" + (current + 1) + "-4.5.0\"}",
                    current, BuildConfig.VERSION_NAME);
            Prefs.cacheUpdate(100, result);
            Prefs.cacheUpdate(200, result);
            Prefs.cacheUpdate(250, null);
            assertEquals(1, changes[0]);
            assertEquals(250, Prefs.number(Prefs.UPDATE_LAST_CHECK));
            assertEquals("4.5.0", UpdateCheck.availableVersion());
            assertEquals(result.url, UpdateCheck.availableUrl());
            Prefs.cacheUpdate(300, new UpdateCheck.Result(false, current, "4.5.0", ""));
            assertEquals("", UpdateCheck.availableVersion());
            assertEquals(2, changes[0]);
            assertEquals(UpdateCheck.RELEASES_URL, UpdateCheck.availableUrl());
            Prefs.setText(Prefs.UPDATE_URL, "https://example.com/other");
            assertEquals(UpdateCheck.RELEASES_URL, UpdateCheck.availableUrl());
        } finally {
            Prefs.unlisten(listener);
            Prefs.setNumber(Prefs.UPDATE_LAST_CHECK, oldTime);
            Prefs.setNumber(Prefs.UPDATE_CODE, oldCode);
            Prefs.setText(Prefs.UPDATE_AVAILABLE, oldName);
            Prefs.setText(Prefs.UPDATE_URL, oldUrl);
        }
    }

    @Test
    public void detectsNewerReleaseByTagCode() {
        String json = "{\"tag_name\":\"55-4.6.0\",\"html_url\":\"https://github.com/hik0w/TiktokPatchXposed/releases/tag/55-4.6.0\",\"draft\":false,\"prerelease\":false}";
        UpdateCheck.Result r = UpdateCheck.parseRelease(json, 54, "4.5.0");
        assertNotNull(r);
        assertTrue(r.newer);
        assertEquals(55, r.versionCode);
        assertEquals("4.6.0", r.versionName);
    }

    @Test
    public void sameVersionIsNotNewer() {
        String json = "{\"tag_name\":\"54-4.5.0\",\"html_url\":\"https://example.com\",\"draft\":false,\"prerelease\":false}";
        UpdateCheck.Result r = UpdateCheck.parseRelease(json, 54, "4.5.0");
        assertNotNull(r);
        assertFalse(r.newer);
    }

    @Test
    public void ignoresPrereleasesAndDrafts() {
        assertNull(UpdateCheck.parseRelease("{\"tag_name\":\"56-4.6.1\",\"prerelease\":true}", 54, "4.5.0"));
        assertNull(UpdateCheck.parseRelease("{\"tag_name\":\"56-4.6.1\",\"draft\":true}", 54, "4.5.0"));
    }

    @Test
    public void fallsBackToSemverWhenTagHasNoCode() {
        String json = "{\"tag_name\":\"v4.6.0\",\"html_url\":\"https://example.com\"}";
        UpdateCheck.Result r = UpdateCheck.parseRelease(json, 54, "4.5.0");
        assertNotNull(r);
        assertTrue(r.newer);
        assertEquals("4.6.0", r.versionName);
    }

    @Test
    public void comparesSemverCorrectly() {
        assertTrue(UpdateCheck.compareSemver("4.6.0", "4.5.0") > 0);
        assertTrue(UpdateCheck.compareSemver("4.10.0", "4.6.0") > 0);
        assertEquals(0, UpdateCheck.compareSemver("4.5.0", "4.5.0"));
        assertTrue(UpdateCheck.compareSemver("4.4.4", "4.5.0") < 0);
    }
}
