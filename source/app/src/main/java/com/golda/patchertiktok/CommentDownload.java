package com.golda.patchertiktok;

import android.app.Activity;
import android.app.Application;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;

import com.golda.patchertiktok.I18n.S;

import java.util.Arrays;
import java.util.List;

/** Both controls run on the main thread. The worker keeps no reference to the post or its activity. */
final class CommentDownload {
    private static CommentExport active;

    private CommentDownload() { }

    static Runnable addRow(List<DownloadSheet.Row> rows, Activity activity, Object post, DownloadName.Info info,
            boolean photo) {
        if (Build.VERSION.SDK_INT < 29 || !CommentRecord.validId(info.id)) return null;
        CommentExport running = active;
        boolean same = running != null && running.videoId.equals(info.id);
        String detail = same ? I18n.get(S.DL_COMMENTS) + " · " + ExactCounts.full(running.total())
                : I18n.get(S.DL_ONLY_JSON) + "  /  " + I18n.get(S.DL_WITH_FILES);
        DownloadSheet.Row row = new DownloadSheet.Row(I18n.get(same ? S.DL_COMMENTS_STOP : S.DL_COMMENTS), detail,
                Glyph.Kind.COMMENT, DownloadSheet.VIDEO_TILE, false);
        row.arrow = false;
        rows.add(row);
        if (same) return () -> { if (running == active) running.stop(); };
        return () -> {
            if (active != null) {
                DownloadsPlus.toast(activity, I18n.get(S.DL_BUSY));
                return;
            }
            DownloadSheet.Row json = new DownloadSheet.Row(I18n.get(S.DL_ONLY_JSON), "comments.json",
                    Glyph.Kind.COMMENT, DownloadSheet.VIDEO_TILE, false);
            DownloadSheet.Row media = new DownloadSheet.Row(I18n.get(S.DL_WITH_FILES), I18n.get(S.DL_FILE_TYPES),
                    Glyph.Kind.IMAGE, DownloadSheet.PHOTO_TILE, false);
            DownloadSheet.show(activity, I18n.get(S.DL_COMMENTS), Environment.DIRECTORY_DOWNLOADS + "/comments_" + info.id,
                    Arrays.asList(json, media), index -> start(activity, post, info, photo, index == 1), null);
        };
    }

    private static void start(Activity activity, Object post, DownloadName.Info info, boolean photo, boolean files) {
        Application app = activity.getApplication();
        if (active != null) {
            DownloadsPlus.toast(app, I18n.get(S.DL_BUSY));
            return;
        }
        try {
            CommentExport job = new CommentExport(post, info, photo);
            ClassLoader loader = post.getClass().getClassLoader();
            CommentProgress progress = new CommentProgress(app, job, info.author);
            active = job;
            new Thread(Safe.run("comments", () -> download(app, loader, job, progress, files)),
                    "tiktok-comment-download").start();
            Safe.run("comment progress", () -> progress.start(activity)).run();
        } catch (Exception | LinkageError error) {
            active = null;
            DownloadsPlus.toast(app, I18n.get(S.DL_FAILED));
        }
    }

    private static void download(Application app, ClassLoader loader, CommentExport job, CommentProgress progress,
            boolean files) {
        String path = null;
        try {
            CommentStorage storage = new CommentStorage(app.getContentResolver(), job);
            path = storage.write(new CommentApi(loader, job), files);
        } catch (Exception | LinkageError error) {
            if (!job.stopped || job.total() > 0) RuntimeLog.log("comment export failed: " + error.getClass().getSimpleName());
        } finally {
            String result = path;
            new Handler(Looper.getMainLooper()).post(Safe.run("comments", () -> {
                active = null;
                progress.finish(result);
            }));
        }
    }
}
