package com.golda.patchertiktok;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.content.res.Resources;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.golda.patchertiktok.I18n.S;

/**
 * The module's settings screen. TikTok starts its own settings activity with
 * {@link #EXTRA}; {@link SettingsEntry} swaps in this class, so the screen lives in
 * TikTok's task and theme without a manifest entry of its own.
 */
public final class ModSettingsActivity extends Activity {
    static final String EXTRA = "com.golda.patchertiktok.SETTINGS";
    static final String EXTRA_DARK = "com.golda.patchertiktok.DARK";
    static final String SOURCE_URL = "https://github.com/hik0w/TiktokPatchXposed";

    private final ArrayDeque<View> pages = new ArrayDeque<>();
    private final Runnable prefsListener = this::onPrefsChanged;
    private Palette palette;
    private Locale locale;
    private FrameLayout stack;
    private View restartBar;
    private Object backCallback;
    private EditText settingsSearch;
    private boolean reserveRestartSpace;
    private String hostVersion;
    private FrameLayout root;
    private final TypedEdits edits = new TypedEdits(new TypedEdits.Queue() {
        @Override public boolean post(Runnable task, long delayMs) { return root.postDelayed(task, delayMs); }
        @Override public void remove(Runnable task) { root.removeCallbacks(task); }
    });
    /** The open bottom sheet's layer, or null. */
    private FrameLayout sheet;
    private Runnable sheetCleanup;

    private void stopSheetWork() {
        Runnable stop = sheetCleanup;
        sheetCleanup = null;
        if (stop != null) stop.run();
    }
    private Object sheetBack;
    /** Rebuilds the font sheet's rows after a file is picked. */
    private Runnable fontChanged;
    private static final int PICK_FONT = 41;
    private static final int SAVE_BACKUP = 42;
    private static final int OPEN_BACKUP = 43;
    private static final int SAVE_REPORT = 44;
    private static final int SAVE_FLAGS = 45;
    private int topInset;
    private int bottomInset;
    private boolean lowRam;

    @Override public void finish() {
        boolean closing = !isFinishing();
        super.finish();
        if (closing) SettingsTransition.apply(this, false);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        // The caller's window can replace the opening pair. Set it on the destination
        // while the first frame is still pending, never during a configuration change.
        if (saved == null) SettingsTransition.apply(this, true);
        Prefs.load(getApplicationContext());
        AbLab.init(getApplicationContext());
        locale = getResources().getConfiguration().getLocales().get(0);
        // Debug builds only: README screenshots in another language without changing TikTok's.
        if (BuildConfig.DEBUG && getIntent().hasExtra(EXTRA + ".LANG")) {
            locale = Locale.forLanguageTag(getIntent().getStringExtra(EXTRA + ".LANG"));
        }
        I18n.use(locale);
        android.app.ActivityManager activity = getSystemService(android.app.ActivityManager.class);
        lowRam = activity != null && activity.isLowRamDevice();
        refreshMotion();
        boolean dark = getIntent().hasExtra(EXTRA_DARK)
                ? getIntent().getBooleanExtra(EXTRA_DARK, true)
                : (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
        int accent = Prefs.on(Prefs.ACCENT) ? 0xFF000000 | (int) Prefs.number(Prefs.ACCENT_COLOR) : 0;
        palette = Palette.preview(dark, dark && Prefs.on(Prefs.AMOLED), accent);
        root = new FrameLayout(this);
        // The settings UI is hosted inside TikTok, so apply direction explicitly for Arabic.
        // START/END gravities and relative padding then mirror naturally in RTL.
        root.setLayoutDirection("ar".equals(locale.getLanguage()) ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setTextDirection("ar".equals(locale.getLanguage()) ? View.TEXT_DIRECTION_RTL : View.TEXT_DIRECTION_LTR);
        root.setBackgroundColor(palette.background);
        stack = new FrameLayout(this);
        root.addView(stack, new FrameLayout.LayoutParams(-1, -1));
        // Each page's toolbar paints the status bar area itself, so the hero glow shows under it.
        View statusScrim = new View(this);
        root.addView(statusScrim, new FrameLayout.LayoutParams(-1, 0, Gravity.TOP));
        restartBar = restartBar();
        FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
        root.addView(restartBar, barParams);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout());
                topInset = bars.top;
                bottomInset = Math.max(bars.bottom, insets.getInsets(WindowInsets.Type.ime()).bottom);
            } else {
                topInset = insets.getSystemWindowInsetTop();
                bottomInset = insets.getSystemWindowInsetBottom();
            }
            for (int index = 0; index < stack.getChildCount(); index++) applyInsets(stack.getChildAt(index));
            statusScrim.getLayoutParams().height = topInset;
            statusScrim.requestLayout();
            restartBar.setPadding(dp(12), dp(8), dp(12), dp(12) + bottomInset);
            if (sheet != null && sheet.getChildCount() > 1) {
                View panel = sheet.getChildAt(1);
                panel.setPadding(0, dp(10), 0, dp(12) + bottomInset);
            }
            return insets;
        });
        setContentView(root);
        // Some PhoneWindow implementations expect an installed DecorView in getInsetsController().
        setupWindow();
        push(mainPage(), false);
        updateRestartBar(false);
    }

    /**
     * TikTok serves part of its strings through its own Resources subclass, and its code asks the top
     * activity for them, e.g. for in-app message banners. With the plain activity resources such a
     * banner crashed TikTok while this screen was open.
     */
    @Override
    public Resources getResources() {
        try {
            Context app = getApplicationContext();
            if (app != null) return app.getResources();
        } catch (RuntimeException ignored) {
            // Not attached yet.
        }
        return super.getResources();
    }

    @Override
    protected void onStart() {
        super.onStart();
        refreshMotion();
        Prefs.listen(prefsListener);
    }

    private void refreshMotion() {
        android.os.PowerManager power = getSystemService(android.os.PowerManager.class);
        saving = lowRam || (power != null && power.isPowerSaveMode());
    }

    @Override
    protected void onPause() {
        edits.flush();
        super.onPause();
    }

    @Override
    protected void onStop() {
        Prefs.unlisten(prefsListener);
        super.onStop();
    }

    /** Used when TikTok has not opted into predictive back; otherwise {@link #syncBackCallback()} applies. */
    @Override
    @SuppressWarnings("deprecation")
    @android.annotation.SuppressLint("GestureBackNavigation")
    public void onBackPressed() {
        if (sheet != null) closeSheet();
        else if (canNavigateBack()) pop();
        else super.onBackPressed();
    }

    // ---- window ----------------------------------------------------------------------------

    @SuppressWarnings("deprecation")
    private void setupWindow() {
        Window window = getWindow();
        window.setBackgroundDrawable(new ColorDrawable(palette.background));
        window.setStatusBarColor(0);
        window.setNavigationBarColor(0);
        if (Build.VERSION.SDK_INT >= 29) {
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            window.setDecorFitsSystemWindows(false);
            int light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
            android.view.WindowInsetsController controller = window.getInsetsController();
            if (controller != null) controller.setSystemBarsAppearance(palette.dark ? 0 : light, light);
        } else {
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (!palette.dark) flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            window.getDecorView().setSystemUiVisibility(flags);
        }
    }

    // ---- navigation ------------------------------------------------------------------------

    /**
     * Opens a page with a shared-axis transition: the new page comes in a little from the right
     * while it fades in, and the old one drifts a little to the left as it fades out. Short and
     * quiet, because settings pages are opened many times a session.
     */
    private void push(View page, boolean animate) {
        edits.flush();
        View previous = pages.peek();
        pages.push(page);
        stack.addView(page, new FrameLayout.LayoutParams(-1, -1));
        applyInsets(page);
        if (previous != null) {
            if (animate && motion()) axis(page, previous, true, 0f, null);
            else previous.setVisibility(View.INVISIBLE);
        }
        syncBackCallback();
    }

    private boolean canNavigateBack() {
        return pages.size() > 1 || (settingsSearch != null && settingsSearch.length() != 0);
    }

    private void pop() {
        edits.flush();
        if (pages.size() < 2) {
            if (settingsSearch != null && settingsSearch.length() != 0) {
                hideKeyboard(settingsSearch);
                settingsSearch.setText("");
                settingsSearch.clearFocus();
            }
            return;
        }
        View page = pages.pop();
        View previous = pages.peek();
        hideKeyboard(page);
        if (previous.getTag() instanceof Runnable) ((Runnable) previous.getTag()).run();
        previous.setVisibility(View.VISIBLE);
        Runnable done = () -> {
            stack.removeView(page);
            restore(previous);
        };
        if (motion()) {
            // Starts from wherever a predictive back gesture has already taken the pages.
            axis(page, previous, false, Math.abs(page.getTranslationX()) / (float) dp(SHIFT_DP), done);
        } else {
            done.run();
        }
        syncBackCallback();
    }

    /** How far, in dp, a page travels in the shared-axis transition. */
    private static final int SHIFT_DP = 18;

    /** Battery saver is on: pages simply appear, as with animations off. */
    private static volatile boolean saving;

    /** Whether the system lets apps animate and the phone is not saving power; otherwise pages simply appear. */
    static boolean motion() {
        return ValueAnimator.areAnimatorsEnabled() && !saving;
    }

    /**
     * One shared-axis step between {@code page} (on top) and {@code previous}. At {@code t = 1}
     * the top page is in place and the previous one gone; at 0 the reverse. Both ways take
     * 150 ms with a short shift, so it stays light on slow phones too.
     */
    private void axis(View page, View previous, boolean in, float startOffset, Runnable end) {
        float shift = dp(SHIFT_DP);
        float from = in ? 0f : 1f - Math.min(1f, startOffset);
        ValueAnimator animator = ValueAnimator.ofFloat(from, in ? 1f : 0f);
        animator.setDuration(150);
        animator.setInterpolator(EASE);
        animator.addUpdateListener(animation -> {
            float t = (float) animation.getAnimatedValue();
            page.setTranslationX(shift * (1f - t));
            page.setAlpha(clamp(t * 1.4f - 0.2f));
            previous.setTranslationX(-shift * 0.5f * t);
            previous.setAlpha(1f - clamp(t * 1.6f));
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (in) {
                    restore(page);
                    previous.setVisibility(View.INVISIBLE);
                }
                if (end != null) end.run();
            }
        });
        animator.start();
    }

    private void restore(View page) {
        page.animate().cancel();
        page.setScaleX(1f);
        page.setScaleY(1f);
        page.setAlpha(1f);
        page.setTranslationX(0);
        page.setTranslationY(0);
        page.setVisibility(View.VISIBLE);
    }

    private static float lerp(float from, float to, float t) { return from + (to - from) * t; }

    private static float clamp(float value) { return Math.max(0f, Math.min(1f, value)); }

    static int blend(int from, int to, float amount) {
        int a = (int) (((from >>> 24) & 255) + (((to >>> 24) & 255) - ((from >>> 24) & 255)) * amount);
        int r = (int) (((from >> 16) & 255) + (((to >> 16) & 255) - ((from >> 16) & 255)) * amount);
        int g = (int) (((from >> 8) & 255) + (((to >> 8) & 255) - ((from >> 8) & 255)) * amount);
        int b = (int) ((from & 255) + ((to & 255) - (from & 255)) * amount);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    /**
     * The page on top always sits exactly in place once the screen is back in front: an
     * interrupted slide (a fast back, the app going to the background) would otherwise leave it
     * shifted, cutting off its left edge.
     */
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        View top = pages.peek();
        if (hasFocus && top != null && top.getAnimation() == null) {
            top.animate().cancel();
            top.setTranslationX(0);
            top.setVisibility(View.VISIBLE);
        }
    }

    /**
     * API 33+ dispatches back through callbacks when the host app opts into predictive back. On
     * 34+ the page follows the gesture along the same axis a pop uses, and a release either
     * finishes the pop from there or settles back.
     */
    private void syncBackCallback() {
        if (Build.VERSION.SDK_INT < 33) return;
        android.window.OnBackInvokedDispatcher dispatcher = getOnBackInvokedDispatcher();
        if (canNavigateBack() && backCallback == null) {
            android.window.OnBackInvokedCallback callback = Build.VERSION.SDK_INT >= 34 ? predictiveBack() : this::pop;
            dispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
            backCallback = callback;
        } else if (!canNavigateBack() && backCallback != null) {
            dispatcher.unregisterOnBackInvokedCallback((android.window.OnBackInvokedCallback) backCallback);
            backCallback = null;
        }
    }

    @android.annotation.TargetApi(34)
    private android.window.OnBackInvokedCallback predictiveBack() {
        return new android.window.OnBackAnimationCallback() {
            @Override public void onBackStarted(android.window.BackEvent event) {
                View previous = previousPage();
                if (previous != null && motion()) previous.setVisibility(View.VISIBLE);
            }

            @Override public void onBackProgressed(android.window.BackEvent event) {
                View page = pages.peek();
                View previous = previousPage();
                if (page == null || previous == null || !motion()) return;
                // The same shared axis as a pop, run by the finger: up to half of the way, so
                // a release still has a visible last step to finish.
                float t = 1f - 0.5f * event.getProgress();
                float shift = dp(SHIFT_DP);
                page.setTranslationX(shift * (1f - t));
                page.setAlpha(clamp(t * 1.4f - 0.2f));
                previous.setTranslationX(-shift * 0.5f * t);
                previous.setAlpha(1f - clamp(t * 1.6f));
            }

            @Override public void onBackInvoked() { pop(); }

            @Override public void onBackCancelled() {
                View page = pages.peek();
                View previous = previousPage();
                if (!motion()) {
                    if (page != null) restore(page);
                    if (previous != null) previous.setVisibility(View.INVISIBLE);
                    return;
                }
                if (page != null) page.animate().translationX(0).alpha(1f).setDuration(150).setInterpolator(EASE).start();
                if (previous != null) {
                    previous.animate().translationX(-dp(SHIFT_DP) * 0.5f).alpha(0f).setDuration(150).setInterpolator(EASE)
                            .withEndAction(() -> previous.setVisibility(View.INVISIBLE)).start();
                }
            }
        };
    }

    private View previousPage() {
        if (pages.size() < 2) return null;
        java.util.Iterator<View> iterator = pages.iterator();
        iterator.next();
        return iterator.next();
    }

    private void applyInsets(View page) {
        Object holder = page.getTag(R_ID_INSETS);
        if (holder instanceof Insettable) ((Insettable) holder).apply(topInset, bottomInset);
    }

    private interface Insettable { void apply(int top, int bottom); }

    private static final int R_ID_INSETS = 0x7f0b0001;
    private static final int R_ID_CONTENT = 0x7f0b0002;
    /** Strong ease-out: movement starts at once and settles softly. */
    private static final android.view.animation.Interpolator EASE =
            new android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f);
    /** The iOS-like drawer curve, cubic-bezier(0.32, 0.72, 0, 1): a page grows out of its tile. */
    private static final android.view.animation.Interpolator OPEN =
            new android.view.animation.PathInterpolator(0.32f, 0.72f, 0f, 1f);
    /** Even quicker start, for press feedback. */
    private static final android.view.animation.Interpolator PRESS =
            new android.view.animation.PathInterpolator(0.23f, 1f, 0.32f, 1f);
    private static final int[] AGE_HOUR_PRESETS = {3, 6, 12};
    private static final int[] AGE_DAYS = {7, 30, 90, 180, 365, 730};
    private static final S[] AGE_NAMES = {S.AGE_WEEK, S.AGE_MONTH, S.AGE_3_MONTHS, S.AGE_6_MONTHS, S.AGE_YEAR, S.AGE_2_YEARS};

    // ---- pages -----------------------------------------------------------------------------

    /** A group of settings with its own page; the main page lists the groups. */
    private enum Category {
        FEED(S.SECTION_FEED, Glyph.Kind.FEED, "feed_content_fill"),
        PLAYBACK(S.SECTION_PLAYBACK, Glyph.Kind.PLAY, "play_circle_fill"),
        INTERFACE(S.SECTION_INTERFACE, Glyph.Kind.PALETTE, "colors_fill"),
        SOCIAL(S.SECTION_SOCIAL, Glyph.Kind.COMMENT, "comment_fill"),
        SHARING(S.SECTION_SHARING, Glyph.Kind.DOWNLOAD, "download_fill"),
        GHOST(S.SECTION_PRIVACY, Glyph.Kind.GHOST, "lock_fill"),
        REGION(S.SECTION_REGION, Glyph.Kind.GLOBE, "globe_fill"),
        STREAKS(S.SECTION_STREAKS, Glyph.Kind.FLAME, "fire_fill"),
        ACCOUNT(S.ACCOUNT_TOOLS, Glyph.Kind.ACCOUNT, "person_fill"),
        LAB(S.SECTION_LAB, Glyph.Kind.FLASK, "beaker_fill");

        final S title;
        final Glyph.Kind icon;
        final String hostIcon;

        Category(S title, Glyph.Kind icon, String hostIcon) {
            this.title = title;
            this.icon = icon;
            this.hostIcon = hostIcon;
        }
    }

    /** A plain switch; listed on its group's page and found by the search on the main page. */
    private static final class Setting {
        final Category category;
        /** The heading of the card this switch sits in on its page; null for a page with one card. */
        final S group;
        final S title;
        final S description;
        final String key;

        Setting(Category category, S group, S title, S description, String key) {
            this.category = category;
            this.group = group;
            this.title = title;
            this.description = description;
            this.key = key;
        }
    }

    private static final Setting[] SETTINGS = {
            new Setting(Category.FEED, S.GROUP_REMOVE, S.ADS, S.ADS_DESC, Prefs.ADS),
            new Setting(Category.FEED, S.GROUP_REMOVE, S.LIVE, S.LIVE_DESC, Prefs.LIVE),
            new Setting(Category.FEED, S.GROUP_REMOVE, S.HIDE_PHOTOS, S.HIDE_PHOTOS_DESC, Prefs.HIDE_PHOTOS),
            new Setting(Category.FEED, S.GROUP_REMOVE, S.ACQUAINTANCES, S.ACQUAINTANCES_DESC, Prefs.ACQUAINTANCES),
            new Setting(Category.FEED, S.GROUP_REMOVE, S.PROMO, S.PROMO_DESC, Prefs.PROMO),
            new Setting(Category.FEED, S.GROUP_FILTERS, S.FILTER_LANGUAGE, S.FILTER_LANGUAGE_DESC, Prefs.FILTER_LANGUAGE),
            new Setting(Category.FEED, S.GROUP_FILTERS, S.AI_CONTENT, S.AI_CONTENT_DESC, Prefs.AI_CONTENT),
            new Setting(Category.FEED, S.GROUP_FILTERS, S.OLD_VIDEOS, S.OLD_VIDEOS_DESC, Prefs.OLD_VIDEOS),
            new Setting(Category.FEED, S.GROUP_FILTERS, S.HIDE_SEEN, S.HIDE_SEEN_DESC, Prefs.HIDE_SEEN),
            new Setting(Category.FEED, S.GROUP_FILTERS, S.CUSTOM_FILTER, S.CUSTOM_FILTER_DESC, Prefs.CUSTOM_FILTER),
            new Setting(Category.PLAYBACK, S.GROUP_PLAYBACK, S.AUTO_SCROLL, S.AUTO_SCROLL_DESC, Prefs.AUTO_SCROLL),
            new Setting(Category.PLAYBACK, S.GROUP_PLAYBACK, S.EXTRA_AUTO_SCROLL, S.EXTRA_AUTO_SCROLL_DESC, Prefs.EXTRA_AUTO_SCROLL),
            new Setting(Category.PLAYBACK, S.GROUP_PLAYBACK, S.REMEMBER_SPEED, S.REMEMBER_SPEED_DESC, Prefs.REMEMBER_SPEED),
            new Setting(Category.PLAYBACK, S.GROUP_PLAYBACK, S.SPEED_3X, S.SPEED_3X_DESC, Prefs.SPEED_3X),
            new Setting(Category.PLAYBACK, S.GROUP_PLAYBACK, S.EXTRA_GESTURES, S.EXTRA_GESTURES_DESC, Prefs.EXTRA_GESTURES),
            new Setting(Category.PLAYBACK, S.GROUP_PLAYBACK, S.RESUME_POSITION, S.RESUME_POSITION_DESC, Prefs.RESUME_POSITION),
            new Setting(Category.PLAYBACK, S.GROUP_PLAYBACK, S.UNMUTE, S.UNMUTE_DESC, Prefs.UNMUTE),
            new Setting(Category.PLAYBACK, S.GROUP_PLAYBACK, S.EXTRA_BACKGROUND_PLAY, null, Prefs.EXTRA_BACKGROUND_PLAY),
            new Setting(Category.PLAYBACK, S.GROUP_SCREEN, S.REMEMBER_CLEAN, S.REMEMBER_CLEAN_DESC, Prefs.REMEMBER_CLEAN),
            new Setting(Category.PLAYBACK, S.GROUP_SCREEN, S.SEEKBAR, S.SEEKBAR_DESC, Prefs.SEEKBAR),
            new Setting(Category.PLAYBACK, S.GROUP_SCREEN, S.EXACT_TIME, S.EXACT_TIME_DESC, Prefs.EXACT_TIME),
            new Setting(Category.PLAYBACK, S.GROUP_SCREEN, S.VIDEO_INFO, S.VIDEO_INFO_DESC, Prefs.VIDEO_INFO),
            new Setting(Category.PLAYBACK, S.GROUP_SCREEN, S.EXTRA_FEED_DATE, null, Prefs.EXTRA_FEED_DATE),
            new Setting(Category.PLAYBACK, S.GROUP_SCREEN, S.EXACT_COUNTS, S.EXACT_COUNTS_DESC, Prefs.EXACT_COUNTS),
            new Setting(Category.PLAYBACK, S.GROUP_SCREEN, S.PIP_FEED, S.PIP_FEED_DESC, Prefs.PIP_FEED),
            new Setting(Category.PLAYBACK, S.GROUP_QUALITY, S.PREFER_H264, S.PREFER_H264_DESC, Prefs.PREFER_H264),
            new Setting(Category.PLAYBACK, S.GROUP_QUALITY, S.NO_HDR, S.NO_HDR_DESC, Prefs.NO_HDR),
            new Setting(Category.PLAYBACK, S.GROUP_QUALITY, S.PHOTO_BEST, S.PHOTO_BEST_DESC, Prefs.PHOTO_BEST),
            new Setting(Category.INTERFACE, S.GROUP_COLORS, S.ACCENT, S.ACCENT_DESC, Prefs.ACCENT),
            new Setting(Category.INTERFACE, S.GROUP_COLORS, S.AMOLED, S.AMOLED_DESC, Prefs.AMOLED),
            new Setting(Category.INTERFACE, S.GROUP_COLORS, S.CLASSIC_EMOJI, S.CLASSIC_EMOJI_DESC, Prefs.CLASSIC_EMOJI),
            new Setting(Category.INTERFACE, S.GROUP_SCREEN, S.BURN_IN, S.BURN_IN_DESC, Prefs.BURN_IN),
            new Setting(Category.INTERFACE, S.GROUP_SCREEN, S.KEEP_BRIGHTNESS, S.KEEP_BRIGHTNESS_DESC, Prefs.KEEP_BRIGHTNESS),
            new Setting(Category.INTERFACE, S.GROUP_NAVIGATION, S.DIM_TOP_BAR, null, Prefs.DIM_TOP_BAR),
            new Setting(Category.INTERFACE, S.GROUP_NAVIGATION, S.DIM_BOTTOM_BAR, null, Prefs.DIM_BOTTOM_BAR),
            new Setting(Category.INTERFACE, S.GROUP_NAVIGATION, S.HIDE_FRIENDS_TAB, null, Prefs.HIDE_FRIENDS_TAB),
            new Setting(Category.INTERFACE, S.GROUP_NAVIGATION, S.HIDE_CREATE_TAB, null, Prefs.HIDE_CREATE_TAB),
            new Setting(Category.INTERFACE, S.GROUP_PROFILE, S.LIST_BAR, S.LIST_BAR_DESC, Prefs.LIST_BAR),
            new Setting(Category.INTERFACE, S.GROUP_PROFILE, S.NEW_PROFILE, S.NEW_PROFILE_DESC, Prefs.NEW_PROFILE),
            new Setting(Category.INTERFACE, S.GROUP_PROFILE, S.ACCOUNT_DATE, S.ACCOUNT_DATE_DESC, Prefs.ACCOUNT_DATE),
            new Setting(Category.INTERFACE, S.GROUP_PROFILE, S.HIDE_INBOX_STORIES, S.HIDE_INBOX_STORIES_DESC, Prefs.HIDE_INBOX_STORIES),
            new Setting(Category.INTERFACE, S.GROUP_PROFILE, S.HIDE_INBOX_SUGGESTED, S.HIDE_INBOX_SUGGESTED_DESC, Prefs.HIDE_INBOX_SUGGESTED),
            new Setting(Category.INTERFACE, S.GROUP_PROFILE, S.MESSAGE_TIME, S.MESSAGE_TIME_DESC, Prefs.MESSAGE_TIME),
            new Setting(Category.INTERFACE, S.GROUP_PROFILE, S.READ_ALL, S.READ_ALL_DESC, Prefs.READ_ALL),
            new Setting(Category.INTERFACE, S.GROUP_PROFILE, S.KEEP_UNSENT, S.KEEP_UNSENT_DESC, Prefs.KEEP_UNSENT),
            new Setting(Category.INTERFACE, S.GROUP_PROFILE, S.EXTRA_CHAT_ARCHIVE, null, Prefs.EXTRA_CHAT_ARCHIVE),
            new Setting(Category.SOCIAL, null, S.COPY_COMMENT, S.COPY_COMMENT_DESC, Prefs.COPY_COMMENT_TEXT),
            new Setting(Category.SOCIAL, null, S.AUTO_TRANSLATE, S.AUTO_TRANSLATE_DESC, Prefs.AUTO_TRANSLATE),
            new Setting(Category.SOCIAL, null, S.EXTRA_FAVORITES, S.EXTRA_FAVORITES_DESC, Prefs.EXTRA_FAVORITES),
            new Setting(Category.SOCIAL, null, S.EXTRA_COMMENT_MEDIA, S.EXTRA_COMMENT_MEDIA_DESC, Prefs.EXTRA_COMMENT_MEDIA),
            new Setting(Category.SOCIAL, null, S.EXTRA_COMMENT_TOOLS, null, Prefs.EXTRA_COMMENT_TOOLS),
            new Setting(Category.SOCIAL, null, S.COMMENT_PHOTOS, S.COMMENT_PHOTOS_DESC, Prefs.COMMENT_PHOTOS),
            new Setting(Category.SOCIAL, null, S.AUTHOR_REGION, S.AUTHOR_REGION_DESC, Prefs.AUTHOR_REGION),
            new Setting(Category.SOCIAL, null, S.REGION_DETAILS, S.REGION_DETAILS_DESC, Prefs.REGION_DETAILS),
            new Setting(Category.SOCIAL, null, S.COMMENT_HANDLE, S.COMMENT_HANDLE_DESC, Prefs.COMMENT_HANDLE),
            new Setting(Category.SOCIAL, null, S.COMMENT_NO_LIMIT, S.COMMENT_NO_LIMIT_DESC, Prefs.COMMENT_NO_LIMIT),
            new Setting(Category.SOCIAL, null, S.COPY_PROFILE, S.COPY_PROFILE_DESC, Prefs.COPY_PROFILE),
            new Setting(Category.SHARING, S.GROUP_MEDIA, S.NO_WATERMARK, null, Prefs.NO_WATERMARK),
            new Setting(Category.SHARING, S.GROUP_MEDIA, S.DOWNLOAD_ANY, S.DOWNLOAD_ANY_DESC, Prefs.DOWNLOAD_ANY),
            new Setting(Category.SHARING, S.GROUP_MEDIA, S.QUALITY_PICKER, S.QUALITY_PICKER_DESC, Prefs.QUALITY_PICKER),
            new Setting(Category.SHARING, S.GROUP_MEDIA, S.SAVE_ALL_PHOTOS, S.SAVE_ALL_PHOTOS_DESC, Prefs.SAVE_ALL_PHOTOS),
            new Setting(Category.SHARING, S.GROUP_MEDIA, S.COMMENT_MEDIA, S.COMMENT_MEDIA_DESC, Prefs.COMMENT_MEDIA),
            new Setting(Category.SHARING, S.GROUP_MEDIA, S.STORY_DOWNLOAD, S.STORY_DOWNLOAD_DESC, Prefs.STORY_DOWNLOAD),
            new Setting(Category.SHARING, S.GROUP_MEDIA, S.AVATAR_DOWNLOAD, S.AVATAR_DOWNLOAD_DESC, Prefs.AVATAR_DOWNLOAD),
            new Setting(Category.SHARING, S.GROUP_MEDIA, S.LIVE_RECORD, S.LIVE_RECORD_DESC, Prefs.LIVE_RECORD),
            new Setting(Category.SHARING, S.GROUP_MEDIA, S.OFFLINE_MORE, S.OFFLINE_MORE_DESC, Prefs.OFFLINE_MORE),
            new Setting(Category.SHARING, S.GROUP_MEDIA, S.CHAT_STICKER, S.CHAT_STICKER_DESC, Prefs.CHAT_STICKER),
            new Setting(Category.SHARING, S.GROUP_MEDIA, S.HD_UPLOAD, S.HD_UPLOAD_DESC, Prefs.HD_UPLOAD),
            new Setting(Category.SHARING, S.GROUP_MEDIA, S.UPLOAD_ORIGINAL, S.UPLOAD_ORIGINAL_DESC, Prefs.UPLOAD_ORIGINAL),
            new Setting(Category.SHARING, S.GROUP_LINKS, S.CLEAN_LINKS, S.CLEAN_LINKS_DESC, Prefs.CLEAN_LINKS),
            new Setting(Category.SHARING, S.GROUP_LINKS, S.EXTERNAL_BROWSER, S.EXTERNAL_BROWSER_DESC, Prefs.EXTERNAL_BROWSER),
            new Setting(Category.SHARING, S.GROUP_LINKS, S.BIO_LINKS, S.BIO_LINKS_DESC, Prefs.BIO_LINKS),
            new Setting(Category.SHARING, S.GROUP_LINKS, S.COMMENT_ACTIONS, S.COMMENT_ACTIONS_DESC, Prefs.COMMENT_ACTIONS),
            new Setting(Category.SHARING, S.GROUP_LINKS, S.MESSAGE_LINKS, S.MESSAGE_LINKS_DESC, Prefs.MESSAGE_LINKS),
            new Setting(Category.SHARING, S.GROUP_LINKS, S.SCREENSHOTS, S.SCREENSHOTS_DESC, Prefs.SCREENSHOTS),
            new Setting(Category.GHOST, S.GROUP_INVISIBLE, S.GHOST_STORIES, S.GHOST_STORIES_DESC, Prefs.GHOST_STORIES),
            new Setting(Category.GHOST, S.GROUP_INVISIBLE, S.GHOST_HIGHLIGHTS, S.GHOST_HIGHLIGHTS_DESC, Prefs.GHOST_HIGHLIGHTS),
            new Setting(Category.GHOST, S.GROUP_INVISIBLE, S.GHOST_PROFILE, S.GHOST_PROFILE_DESC, Prefs.GHOST_PROFILE),
            new Setting(Category.GHOST, S.GROUP_INVISIBLE, S.GHOST_POSTS, S.GHOST_POSTS_DESC, Prefs.GHOST_POSTS),
            new Setting(Category.GHOST, S.GROUP_INVISIBLE, S.GHOST_TYPING, S.GHOST_TYPING_DESC, Prefs.GHOST_TYPING),
            new Setting(Category.GHOST, S.GROUP_INVISIBLE, S.GHOST_ONLINE, S.GHOST_ONLINE_DESC, Prefs.GHOST_ONLINE),
            new Setting(Category.GHOST, S.GROUP_INVISIBLE, S.GHOST_READ, S.GHOST_READ_DESC, Prefs.GHOST_READ),
            new Setting(Category.GHOST, S.GROUP_INVISIBLE, S.READ_ON_REPLY, S.READ_ON_REPLY_DESC, Prefs.READ_ON_REPLY),
            new Setting(Category.GHOST, S.GROUP_DEVICE, S.BLOCK_LOCATION, S.BLOCK_LOCATION_DESC, Prefs.BLOCK_LOCATION),
            new Setting(Category.GHOST, S.GROUP_DEVICE, S.HIDE_VPN, S.HIDE_VPN_DESC, Prefs.HIDE_VPN),
            new Setting(Category.GHOST, S.GROUP_DEVICE, S.SPOOF_ANDROID_ID, S.SPOOF_ANDROID_ID_DESC, Prefs.SPOOF_ANDROID_ID),
            new Setting(Category.GHOST, S.GROUP_DEVICE, S.HIDE_ROOT, S.HIDE_ROOT_DESC, Prefs.HIDE_ROOT),
            new Setting(Category.GHOST, S.GROUP_DEVICE, S.NO_MOTION_SENSORS, S.NO_MOTION_SENSORS_DESC, Prefs.NO_MOTION_SENSORS),
            new Setting(Category.GHOST, S.GROUP_DEVICE, S.HIDE_PASSKEY, S.HIDE_PASSKEY_DESC, Prefs.HIDE_PASSKEY),
            new Setting(Category.GHOST, S.GROUP_ANALYTICS, S.NO_TRACKERS, S.NO_TRACKERS_DESC, Prefs.NO_TRACKERS),
            new Setting(Category.GHOST, S.GROUP_ANALYTICS, S.NO_TIKTOK_ANALYTICS, S.NO_TIKTOK_ANALYTICS_DESC, Prefs.NO_TIKTOK_ANALYTICS),
            new Setting(Category.REGION, null, S.REGION_LANGUAGE, S.REGION_LANGUAGE_DESC, Prefs.REGION_LANGUAGE),
            new Setting(Category.REGION, null, S.FEED_REGION_OWN, S.FEED_REGION_OWN_DESC, Prefs.FEED_REGION_OWN),
            new Setting(Category.STREAKS, null, S.AUTO_STREAK, S.AUTO_STREAK_DESC, Prefs.AUTO_STREAK),
            new Setting(Category.ACCOUNT, null, S.RECAP, S.RECAP_DESC, Prefs.RECAP),
            new Setting(Category.ACCOUNT, null, S.BLOCK_HOLD_REPOST, S.BLOCK_HOLD_REPOST_DESC, Prefs.BLOCK_HOLD_REPOST),
            new Setting(Category.ACCOUNT, null, S.COMMENT_REPOSTS, S.COMMENT_REPOSTS_DESC, Prefs.COMMENT_REPOSTS),
            new Setting(Category.ACCOUNT, null, S.SELF_REPOST, S.SELF_REPOST_DESC, Prefs.SELF_REPOST),
            new Setting(Category.LAB, null, S.NO_LOGIN_WALL, S.NO_LOGIN_WALL_DESC, Prefs.NO_LOGIN_WALL),
            new Setting(Category.LAB, null, S.NO_HASHTAG_LIMIT, S.NO_HASHTAG_LIMIT_DESC, Prefs.NO_HASHTAG_LIMIT),
            new Setting(Category.LAB, null, S.CAMERA_EXTRAS, S.CAMERA_EXTRAS_DESC, Prefs.CAMERA_EXTRAS),
            new Setting(Category.LAB, null, S.AB_LAB, S.AB_LAB_DESC, Prefs.AB_LAB),
    };

    /** A single destination from the profile menu. Diagnostic details stay below the sections. */
    private View mainPage() {
        Page page = new Page(I18n.get(S.MOD_SETTINGS));
        EditText search = searchBox(page.content);
        settingsSearch = search;
        LinearLayout groups = new LinearLayout(this);
        groups.setOrientation(LinearLayout.VERTICAL);
        page.content.addView(groups, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout list = optionsCard(groups, null);
        TextView selectedCountry = null;
        for (Category category : Category.values()) {
            TextView value = navigation(list, I18n.get(category.title), null, view -> {
                hideKeyboard(view);
                push(categoryPage(category), true);
            });
            LinearLayout row = (LinearLayout) value.getParent();
            if (category == Category.REGION) selectedCountry = value;
            row.setPaddingRelative(dp(16), dp(12), dp(16), dp(12));
            int side = dp(20);
            ImageView icon = HostIcons.create(this, category.hostIcon, side, palette.icon);
            if (icon == null) {
                icon = new ImageView(this);
                icon.setImageDrawable(Glyph.category(category.icon, palette.icon, side));
                icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(side, side);
            params.setMarginEnd(dp(8));
            row.addView(icon, 0, params);
        }
        TextView homeCountry = selectedCountry;
        updateCountry(homeCountry, Prefs.region(), S.OFF);
        // A shortcut never enables experiments or writes a flag. The switch remains in Experiments.
        TextView abShortcut = navigation(list, S.AB_LAB_TITLE, null, view -> {
            if (pages.peek() != page.root || !Prefs.on(Prefs.AB_LAB)) return;
            hideKeyboard(view);
            push(abLabPage(), true);
        });
        View shortcuts = (View) abShortcut.getParent();
        list.removeView(shortcuts);
        list.addView(shortcuts, Category.LAB.ordinal());
        shortcuts.setVisibility(Prefs.on(Prefs.AB_LAB) ? View.VISIBLE : View.GONE);
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        LinearLayout about = card(footer);
        LinearLayout status = row(about);
        TextView statusDetail = (TextView) texts(status, I18n.get(S.STATUS_TITLE), statusLineText()).getChildAt(1);
        ImageView arrow = new ImageView(this);
        arrow.setImageDrawable(new Glyph(Glyph.Kind.CHEVRON, palette.chevron, dp(18)));
        status.addView(arrow, new LinearLayout.LayoutParams(dp(18), dp(18)));
        status.setOnClickListener(Safe.click("settings", v -> {
            hideKeyboard(v);
            push(statusPage(), true);
        }));
        String update = UpdateCheck.availableVersion();
        String version = update.isEmpty() ? BuildConfig.VERSION_NAME : String.format(locale, I18n.get(S.UPDATE_FOUND), update);
        TextView moreVersion = navigation(about, I18n.get(S.MORE), version, view -> {
            hideKeyboard(view);
            push(morePage(), true);
        });
        boolean warn = SafeMode.active() || FeatureStatus.problems() > 0;
        LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, -2);
        if (warn) spacing.bottomMargin = dp(12);
        else spacing.topMargin = dp(12);
        groups.addView(footer, warn ? 0 : groups.getChildCount(), spacing);

        search.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            hideKeyboard(view);
            return true;
        });
        SearchResults results = new SearchResults(page, search, groups);
        search.addTextChangedListener(results);
        page.root.setTag((Runnable) () -> {
            // Going back preserves the query, scroll position and current prerequisites.
            if (search.length() > 0) results.notifyDataSetChanged();
            updateCountry(homeCountry, Prefs.region(), S.OFF);
            shortcuts.setVisibility(Prefs.on(Prefs.AB_LAB) ? View.VISIBLE : View.GONE);
            String latest = UpdateCheck.availableVersion();
            String caption = latest.isEmpty() ? BuildConfig.VERSION_NAME : String.format(locale, I18n.get(S.UPDATE_FOUND), latest);
            if (!TextUtils.equals(caption, moreVersion.getText())) moreVersion.setText(caption);
            String line = statusLineText();
            if (!TextUtils.equals(line, statusDetail.getText())) {
                statusDetail.setText(line);
                ((View) statusDetail.getParent()).setContentDescription(I18n.get(S.STATUS_TITLE) + ". " + line);
            }
        });
        return page.root;
    }

    /** Search is navigation only. Hidden children lead to their parent without enabling it. */
    private static final class SearchRow {
        final Category category;
        final S title;
        final S parent;
        final SettingsSearch match;

        SearchRow(Setting setting) {
            category = setting.category;
            title = setting.title;
            parent = category == Category.REGION ? S.REGION : null;
            S compact = SettingStyle.title(title);
            S hint = SettingStyle.hint(title, setting.description);
            match = new SettingsSearch(setting.key, I18n.get(title), I18n.get(category.title),
                    setting.description == null ? null : I18n.get(setting.description),
                    setting.group == null ? null : I18n.get(setting.group),
                    compact == title ? null : I18n.get(compact),
                    hint == null || hint == setting.description ? null : I18n.get(hint));
        }

        SearchRow(Category category, S title, S parent) {
            this.category = category;
            this.title = title;
            this.parent = parent;
            match = SettingsSearch.extra(title, section());
        }

        S section() { return category == null ? S.MORE : category.title; }
    }

    private static List<SearchRow> searchIndex() {
        List<SearchRow> index = new ArrayList<>();
        for (Setting setting : SETTINGS) {
            Category category = setting.category;
            if (Prefs.REGION_LANGUAGE.equals(setting.key)) index.add(new SearchRow(category, S.REGION, null));
            if (Prefs.AUTO_SCROLL.equals(setting.key)) index.add(new SearchRow(category, S.DOUBLE_TAP_ACTION, null));
            index.add(new SearchRow(setting));
            for (S title : SettingsSearch.related(setting.key)) {
                index.add(new SearchRow(category, title, setting.title));
            }
            if (Prefs.SELF_REPOST.equals(setting.key)) index.add(new SearchRow(category, S.REPOST_PURGE, null));
        }
        for (S title : new S[]{S.STATUS_TITLE, S.VERSION, S.UPDATE_CHECK, S.UPDATE_CHECK_NOW,
                S.BACKUP_EXPORT, S.BACKUP_IMPORT, S.SOURCE_CODE, S.BUG_REPORT, S.RESET_ALL}) {
            index.add(new SearchRow(null, title, null));
        }
        return index;
    }

    /** The results use a separate viewport below the search field. Only visible rows need
     * views, even for a one-letter query. No index or list exists until the first search. */
    private final class SearchResults extends android.widget.BaseAdapter implements Runnable, TextWatcher {
        private final Page page;
        private final EditText field;
        private final LinearLayout groups;
        private final List<Object> rows = new ArrayList<>();
        private List<SearchRow> index;
        private android.widget.ListView list;
        private boolean queued;

        SearchResults(Page page, EditText field, LinearLayout groups) {
            this.page = page;
            this.field = field;
            this.groups = groups;
        }

        @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
        @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }

        @Override public void afterTextChanged(Editable s) {
            syncBackCallback();
            if (s.length() == 0) {
                field.removeCallbacks(this);
                queued = false;
                clearResults();
            } else if (!queued) {
                queued = true;
                field.postOnAnimation(this);
            }
        }

        private void clearResults() {
            if (list != null) {
                list.setVisibility(View.GONE);
                rows.clear();
                notifyDataSetChanged();
            }
            groups.setVisibility(View.VISIBLE);
            page.scroll.scrollTo(0, 0);
        }

        @Override public void run() {
            queued = false;
            if (pages.peek() != page.root || !field.isAttachedToWindow()) return;
            String[] terms = SettingsSearch.terms(field.getText().toString());
            if (terms.length == 0) {
                clearResults();
                return;
            }
            if (index == null) index = searchIndex();
            if (list == null) createList();
            rows.clear();
            S shown = null;
            for (SearchRow result : index) {
                if (!result.match.matches(terms)) continue;
                if (shown != result.section()) {
                    shown = result.section();
                    rows.add(shown);
                }
                rows.add(result);
            }
            if (rows.isEmpty()) rows.add(S.NOTHING_FOUND);
            groups.setVisibility(View.GONE);
            page.scroll.scrollTo(0, 0);
            page.onInsetsChanged.run();
            list.setVisibility(View.VISIBLE);
            notifyDataSetChanged();
            list.setSelection(0);
        }

        private void createList() {
            list = new android.widget.ListView(ModSettingsActivity.this);
            list.setDivider(null);
            list.setSelector(new ColorDrawable(0));
            list.setVerticalScrollBarEnabled(false);
            list.setPadding(dp(8), 0, dp(8), 0);
            list.setAdapter(this);
            list.setOnItemClickListener((parent, view, position, id) -> Safe.run("settings search", () -> {
                if (queued || position >= rows.size() || !isEnabled(position) || pages.peek() != page.root) return;
                SearchRow result = (SearchRow) rows.get(position);
                hideKeyboard(field);
                if (result.title == S.STATUS_TITLE) {
                    push(statusPage(), true);
                } else {
                    View next = result.category == null ? morePage() : categoryPage(result.category);
                    push(next, true);
                    revealSetting(next, result);
                }
            }).run());
            page.listBelow((View) field.getParent(), list, 8);
        }

        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int position) { return rows.get(position) instanceof SearchRow; }

        @Override public int getViewTypeCount() { return 3; }
        @Override public int getItemViewType(int position) {
            return isEnabled(position) ? 0 : rows.get(position) == S.NOTHING_FOUND ? 2 : 1;
        }

        @Override public View getView(int position, View recycled, android.view.ViewGroup parent) {
            TextView label = (TextView) recycled;
            int type = getItemViewType(position);
            if (label == null) {
                label = new TextView(ModSettingsActivity.this);
                label.setTypeface(type == 2 ? Fonts.regular(label.getContext()) : Fonts.semibold(label.getContext()));
                label.setTextSize(type == 0 ? 16 : type == 1 ? 13 : 15);
                label.setTextColor(type == 0 ? palette.textPrimary : type == 1 ? palette.textTertiary : palette.textSecondary);
                label.setGravity(type == 2 ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
                if (type == 0) {
                    label.setMinHeight(dp(53));
                    label.setPaddingRelative(dp(16), dp(12), dp(16), dp(12));
                    label.setCompoundDrawablePadding(dp(12));
                    label.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null,
                            new Glyph(Glyph.Kind.CHEVRON, palette.chevron, dp(18)), null);
                } else {
                    label.setPadding(dp(16), dp(type == 1 ? 16 : 32), dp(16), dp(8));
                    if (type == 1 && Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
                }
            }
            if (type == 0) {
                boolean first = position == 0 || !isEnabled(position - 1);
                boolean last = position == rows.size() - 1 || !isEnabled(position + 1);
                listBackground(label, first, last);
                S key = ((SearchRow) rows.get(position)).title;
                String title = I18n.get(key);
                S required = SettingsSearch.prerequisite(key);
                if (required == null) {
                    label.setText(title);
                } else {
                    // Keep the secondary line in the same recycled, accessible row.
                    android.text.SpannableString text = new android.text.SpannableString(
                            title + "\n" + SettingsSearch.prerequisiteHint(required));
                    int from = title.length() + 1;
                    text.setSpan(new android.text.style.RelativeSizeSpan(0.875f), from, text.length(),
                            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    text.setSpan(new android.text.style.ForegroundColorSpan(palette.textSecondary), from, text.length(),
                            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    label.setText(text);
                }
            } else {
                label.setText(I18n.get((S) rows.get(position)));
            }
            return label;
        }
    }

    private void revealSetting(View page, SearchRow result) {
        S required = SettingsSearch.prerequisite(result.title);
        View row = page.findViewWithTag(required == null ? result.title : required);
        if ((row == null || row.getVisibility() != View.VISIBLE) && result.parent != null) {
            row = page.findViewWithTag(result.parent);
        }
        if ((row == null || row.getVisibility() != View.VISIBLE) && result.category == Category.REGION) {
            row = page.findViewWithTag(S.REGION);
        }
        if (row == null || row.getVisibility() != View.VISIBLE) return;
        View target = row;
        View content = (View) page.getTag(R_ID_CONTENT);
        if (content == null || !(content.getParent() instanceof ScrollView)) return;
        ScrollView scroll = (ScrollView) content.getParent();
        target.post(() -> {
            if (pages.peek() != page || !target.isShown()) return;
            android.graphics.Rect bounds = new android.graphics.Rect();
            target.getDrawingRect(bounds);
            scroll.offsetDescendantRectToMyCoords(target, bounds);
            int room = scroll.getHeight() - scroll.getPaddingTop() - scroll.getPaddingBottom();
            scroll.scrollTo(0, Math.max(0, bounds.top - scroll.getPaddingTop() - Math.max(0, (room - bounds.height()) / 2)));
            if (motion()) {
                target.setPressed(true);
                target.postDelayed(() -> target.setPressed(false), 350);
            }
            target.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_FOCUSED);
        });
    }

    /** Version, backup and the source code: things looked for once in a while, one row on the main page. */
    private View morePage() {
        Page page = new Page(I18n.get(S.MORE));
        LinearLayout about = page.card();
        navigation(about, S.VERSION, BuildConfig.VERSION_NAME, null);
        toggle(about, S.UPDATE_CHECK, S.UPDATE_CHECK_DESC, Prefs.UPDATE_CHECK);
        String cachedUpdate = UpdateCheck.availableVersion();
        TextView[] checkValue = new TextView[1];
        checkValue[0] = navigation(about, S.UPDATE_CHECK_NOW,
                cachedUpdate.isEmpty() ? null : String.format(locale, I18n.get(S.UPDATE_FOUND), cachedUpdate),
                view -> {
                    String ready = UpdateCheck.availableVersion();
                    if (!ready.isEmpty() && checkValue[0].getTag() == Boolean.TRUE) {
                        try {
                            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(UpdateCheck.availableUrl())));
                        } catch (RuntimeException ignored) { }
                        return;
                    }
                    TextView status = checkValue[0];
                    if (status.getTag() == Boolean.FALSE) return;
                    status.setTag(Boolean.FALSE);
                    status.setText(I18n.get(S.UPDATE_CHECKING));
                    status.setTextColor(palette.textSecondary);
                    java.lang.ref.WeakReference<TextView> target = new java.lang.ref.WeakReference<>(status);
                    int accent = palette.accent;
                    UpdateCheck.checkAsync(result -> {
                        TextView label = target.get();
                        if (label == null || !label.isAttachedToWindow()) return;
                        if (result != null && result.newer) {
                            label.setText(String.format(I18n.locale(), I18n.get(S.UPDATE_FOUND), result.versionName));
                            label.setTextColor(accent);
                            label.setTag(Boolean.TRUE);
                        } else {
                            label.setText(I18n.get(result == null ? S.UPDATE_FAILED : S.UPDATE_LATEST));
                            label.setTag(null);
                        }
                    });
                });
        if (!cachedUpdate.isEmpty()) {
            checkValue[0].setTextColor(palette.accent);
            checkValue[0].setTag(Boolean.TRUE);
        }
        navigation(about, S.BACKUP_EXPORT, null, view -> openSheet(exportSheet()));
        navigation(about, S.BACKUP_IMPORT, null, view -> push(importPage(), true));
        TextView undoValue = navigation(about, S.BACKUP_UNDO, null, view -> {
            SettingsBackup last = lastImport;
            if (last != null) reviewChanges(page.root, () -> Prefs.reviewUndo(last), true);
        });
        View undo = (View) undoValue.getParent();
        Runnable syncImport = () -> undo.setVisibility(lastImport == null ? View.GONE : View.VISIBLE);
        syncImport.run();
        page.root.setTag(syncImport);
        navigation(about, S.SOURCE_CODE, null, view -> {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(SOURCE_URL)));
            } catch (RuntimeException ignored) { }
        });
        page.content.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(12)));
        LinearLayout help = page.card();
        LinearLayout report = row(help);
        report.setTag(S.BUG_REPORT);
        texts(report, I18n.get(S.BUG_REPORT), I18n.get(S.BUG_REPORT_DESC));
        report.setOnClickListener(Safe.click("settings", view -> openSheet(reportSheet())));
        navigation(help, S.RESET_ALL, null, view -> openSheet(resetSheet()));
        return page.root;
    }

    /** Counts the reposts first, then asks. Closing the sheet stops the removal. */
    private View purgeSheet() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout info = row(content);
        info.setClickable(false);
        info.setBackground(null);
        TextView status = (TextView) texts(info, I18n.get(S.REPOST_PURGE), I18n.get(S.REPOST_PURGE_COUNTING)).getChildAt(1);
        LinearLayout remove = row(content);
        texts(remove, I18n.get(S.REPOST_PURGE), null);
        remove.setVisibility(View.GONE);
        LinearLayout cancel = row(content);
        texts(cancel, getString(android.R.string.cancel), null);
        cancel.setOnClickListener(Safe.click("settings", view -> closeSheet()));
        android.content.Context app = getApplicationContext();
        java.util.concurrent.ExecutorService worker = java.util.concurrent.Executors.newSingleThreadExecutor(
                task -> new Thread(task, "tpx-reposts"));
        sheetCleanup = worker::shutdownNow;
        java.util.function.Consumer<Runnable> update = task -> runOnUiThread(Safe.run("repost progress", () -> {
            if (!worker.isShutdown() && !isFinishing() && !isDestroyed() && content.isAttachedToWindow()) task.run();
        }));
        worker.execute(Safe.run("repost count", () -> {
            RepostCleaner.Batch batch;
            try {
                batch = RepostCleaner.list(app, () -> !worker.isShutdown(), count -> update.accept(() ->
                        status.setText(String.format(locale, I18n.get(S.REPOST_PURGE_FOUND), count))));
            } catch (InterruptedException stopped) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception error) {
                S message = error instanceof RepostCleaner.AccountChanged
                        ? S.REPOST_ACCOUNT_CHANGED : S.REPOST_PURGE_INCOMPLETE;
                update.accept(() -> status.setText(I18n.get(message)));
                return;
            }
            update.accept(() -> {
                int total = batch.items.size();
                if (total == 0) {
                    status.setText(I18n.get(S.REPOST_PURGE_NONE));
                    return;
                }
                status.setText(String.format(locale, I18n.get(S.REPOST_PURGE_CONFIRM), total));
                remove.setVisibility(View.VISIBLE);
                remove.setOnClickListener(Safe.click("confirm repost removal", view -> {
                    if (worker.isShutdown() || !remove.isShown() || !remove.isEnabled()) return;
                    remove.setEnabled(false);
                    remove.setVisibility(View.GONE);
                    status.setText(String.format(locale, I18n.get(S.REPOST_PURGE_PROGRESS), 0, total));
                    worker.execute(Safe.run("repost removal", () -> {
                        int[] completed = {0};
                        RepostCleaner.Progress progress = new RepostCleaner.Progress() {
                            @Override public boolean wanted() { return !worker.isShutdown(); }

                            @Override public void removed(int done) {
                                completed[0] = done;
                                update.accept(() -> status.setText(String.format(locale,
                                        I18n.get(S.REPOST_PURGE_PROGRESS), done, total)));
                            }
                        };
                        try {
                            int done = RepostCleaner.remove(app, batch, progress);
                            update.accept(() -> status.setText(String.format(locale, I18n.get(done == total
                                    ? S.REPOST_PURGE_PROGRESS : S.REPOST_PURGE_STOPPED), done, total)));
                        } catch (InterruptedException stopped) {
                            Thread.currentThread().interrupt();
                        } catch (RepostCleaner.AccountChanged changed) {
                            update.accept(() -> status.setText(I18n.get(S.REPOST_ACCOUNT_CHANGED)));
                        } catch (Exception error) {
                            update.accept(() -> status.setText(String.format(locale,
                                    I18n.get(S.REPOST_PURGE_STOPPED), completed[0])));
                        }
                    }));
                }));
            });
        }));
        return content;
    }

    /** Asks before putting every setting back to its default (idea by RSR1337, PR #14). */
    private View resetSheet() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout info = row(content);
        info.setClickable(false);
        info.setBackground(null);
        texts(info, I18n.get(S.RESET_CONFIRM), I18n.get(S.RESET_CONFIRM_TEXT));
        LinearLayout reset = row(content);
        texts(reset, I18n.get(S.RESET_ALL), null);
        reset.setOnClickListener(Safe.click("settings", view -> {
            closeSheet();
            lastImport = null;
            Prefs.reset();
            android.widget.Toast.makeText(this, I18n.get(S.RESET_DONE), android.widget.Toast.LENGTH_SHORT).show();
        }));
        LinearLayout cancel = row(content);
        texts(cancel, getString(android.R.string.cancel), null);
        cancel.setOnClickListener(Safe.click("settings", view -> closeSheet()));
        return content;
    }

    /** The bug report: saved as a file (best for issues) or copied. */
    private View reportSheet() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout save = row(content);
        texts(save, I18n.get(S.BACKUP_SAVE_FILE), REPORT_FILE);
        save.setOnClickListener(Safe.click("settings", view -> {
            closeSheet();
            Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("text/plain").putExtra(Intent.EXTRA_TITLE, REPORT_FILE);
            try {
                startActivityForResult(create, SAVE_REPORT);
            } catch (RuntimeException unavailable) {
                copyReport();
            }
        }));
        LinearLayout copy = row(content);
        texts(copy, I18n.get(S.BACKUP_COPY), null);
        copy.setOnClickListener(Safe.click("settings", view -> {
            closeSheet();
            copyReport();
        }));
        return content;
    }

    private static final String REPORT_FILE = "TiktokPatchXposed-report.txt";

    private void copyReport() {
        new Thread(Safe.run("settings", () -> {
            String text = BugReport.build(this);
            runOnUiThread(() -> {
                android.content.ClipboardManager clipboard = getSystemService(android.content.ClipboardManager.class);
                boolean done = false;
                try {
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("TiktokPatchXposed", text));
                        done = true;
                    }
                } catch (RuntimeException tooLarge) {
                    // The clipboard refuses very large texts; saving to a file still works.
                }
                android.widget.Toast.makeText(this, I18n.get(done ? S.REPORT_COPIED : S.COPY_FAILED),
                        android.widget.Toast.LENGTH_SHORT).show();
            });
        }), "tpx-report").start();
    }

    private String statusLineText() {
        if (SafeMode.active()) return I18n.get(S.SAFE_MODE);
        return I18n.get(S.STATUS_ACTIVE) + " · " + statusText() + " · "
                + String.format(locale, I18n.get(S.ENABLED_COUNT), enabledCount(), SETTINGS.length);
    }

    private int enabledCount() {
        int enabled = 0;
        for (Setting setting : SETTINGS) if (Prefs.on(setting.key)) enabled++;
        return enabled;
    }

    /** Feature names as Module installs them, shown with the setting they belong to. */
    private static final String[][] FEATURE_TITLES = {
            {"profile menu", "MOD_SETTINGS"}, {"list order", "LIST_BAR"}, {"watch recap", "RECAP"},
            {"navigation bars", "GROUP_NAVIGATION"},
            {"feed filter", "ADS"}, {"search ads", "PROMO"}, {"rendered ads", "ADS"}, {"startup ads", "ADS"},
            {"LIVE button", "LIVE"}, {"seekbar", "SEEKBAR"}, {"remember clear display", "REMEMBER_CLEAN"},
                {"edge speed", "HOLD_SPEED"},
            {"resume position", "RESUME_POSITION"}, {"playback speed", "REMEMBER_SPEED"}, {"downloads plus", "QUALITY_PICKER"}, {"auto-scroll", "AUTO_SCROLL"}, {"comment media", "COMMENT_MEDIA"},
            {"comment copy", "COPY_COMMENT"}, {"external browser", "EXTERNAL_BROWSER"},
            {"interface", "HIDE_INBOX_STORIES"}, {"overlay", "OVERLAY_OPACITY"}, {"accent color", "ACCENT"},
            {"seen videos", "HIDE_SEEN"}, {"author region", "AUTHOR_REGION"}, {"comment author", "COMMENT_HANDLE"}, {"comment limit", "COMMENT_NO_LIMIT"}, {"offline videos", "OFFLINE_MORE"}, {"exact time", "EXACT_TIME"}, {"exact counts", "EXACT_COUNTS"}, {"keep brightness", "KEEP_BRIGHTNESS"}, {"device checks", "HIDE_ROOT"}, {"playback quality", "PREFER_H264"}, {"photo quality", "PHOTO_BEST"}, {"trackers", "NO_TRACKERS"}, {"analytics", "NO_TIKTOK_ANALYTICS"}, {"comment translation", "AUTO_TRANSLATE"}, {"downloads", "NO_WATERMARK"}, {"clean links", "CLEAN_LINKS"},
            {"invisible mode", "SECTION_GHOST"}, {"region", "REGION"}, {"recommendation", "REGION_LANGUAGE"},
            {"A/B overrides", "AB_LAB_TITLE"}, {"auto streaks", "AUTO_STREAK"}, {"streak sticker", "STREAK_STICKER"},
            {"friend card", "ACQUAINTANCES"}, {"unmute", "UNMUTE"}, {"font", "FONT"}, {"privacy", "SECTION_PRIVACY"},
            {"refresh rate", "REFRESH_RATE"}, {"story download", "STORY_DOWNLOAD"}, {"avatar download", "AVATAR_DOWNLOAD"},
            {"message time", "MESSAGE_TIME"}, {"chat menu", "CHAT_STICKER"}, {"hd upload", "HD_UPLOAD"},
            {"read receipts", "GHOST_READ"}, {"read all", "READ_ALL"},
            {"unsent messages", "KEEP_UNSENT"}, {"double tap like", "DOUBLE_TAP_ACTION"}, {"hold repost", "BLOCK_HOLD_REPOST"}, {"LIVE record", "LIVE_RECORD"}};

    private View statusPage() {
        Page page = new Page(I18n.get(S.STATUS_TITLE));
        LinearLayout card = page.card();
        for (String feature : FeatureStatus.features()) {
            String title = null;
            for (String[] entry : FEATURE_TITLES) {
                if (entry[0].equals(feature)) title = I18n.get(S.valueOf(entry[1]));
            }
            if (title == null) continue;
            String problem = FeatureStatus.problem(feature);
            LinearLayout row = row(card);
            row.setBackground(null);
            View dot = new View(this);
            GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            circle.setColor(problem == null ? 0xFF2BB673 : 0xFFFF9F0A);
            dot.setBackground(circle);
            LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(dp(8), dp(8));
            dotParams.setMarginEnd(dp(14));
            row.addView(dot, dotParams);
            // Keep the diagnostic detail for failures. Healthy rows only need the translated label.
            String detail = problem == null ? I18n.get(S.STATUS_OK) : I18n.get(S.STATUS_PROBLEM);
            if (problem != null) detail += " · " + feature;
            texts(row, title, problem == null ? detail : detail + "\n" + problem);
        }
        page.footer(I18n.get(S.STATUS_FOOTER));
        return page.root;
    }

    private String statusText() {
        if (hostVersion == null) {
            try {
                hostVersion = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            } catch (Exception error) {
                hostVersion = "?";
            }
        }
        int problems = FeatureStatus.problems();
        String features = problems == 0 ? I18n.get(S.STATUS_ALL_OK) : String.format(locale, I18n.get(S.STATUS_SOME), problems);
        return "TikTok " + hostVersion + " · " + features;
    }

    private EditText searchBox(LinearLayout parent) {
        LinearLayout searchBox = new LinearLayout(this);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setPadding(dp(12), 0, dp(12), 0);
        searchBox.setBackground(rounded(palette.field, dp(8)));
        ImageView glass = new ImageView(this);
        glass.setImageDrawable(new Glyph(Glyph.Kind.SEARCH, palette.textSecondary, dp(18)));
        searchBox.addView(glass, new LinearLayout.LayoutParams(dp(18), dp(18)));
        EditText search = new EditText(this);
        search.setBackground(null);
        search.setHint(I18n.get(S.SEARCH_SETTINGS));
        search.setHintTextColor(palette.textSecondary);
        search.setTextColor(palette.textPrimary);
        search.setTextSize(16);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setPaddingRelative(dp(8), 0, 0, 0);
        search.setTypeface(Fonts.regular(this));
        int height = dp(48);
        searchBox.addView(search, new LinearLayout.LayoutParams(0, height, 1));
        ImageView clear = new ImageView(this);
        clear.setContentDescription(I18n.get(S.SEARCH_CLEAR));
        clear.setImageDrawable(new Glyph(Glyph.Kind.CLOSE, palette.textSecondary, dp(20)));
        clear.setScaleType(ImageView.ScaleType.CENTER);
        clear.setVisibility(View.GONE);
        clear.setOnClickListener(v -> {
            search.setText("");
            search.requestFocus();
        });
        searchBox.setPaddingRelative(dp(12), 0, 0, 0);
        searchBox.addView(clear, new LinearLayout.LayoutParams(dp(48), height));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { clear.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE); }
        });
        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(-1, height);
        boxParams.setMargins(dp(8), dp(2), dp(8), dp(12));
        parent.addView(searchBox, boxParams);
        return search;
    }

    private static S doubleTapLabel(String action) {
        if ("comments".equals(action)) return S.DOUBLE_TAP_COMMENTS;
        return "like".equals(action) ? S.DOUBLE_TAP_LIKE : S.DOUBLE_TAP_NONE;
    }

    /** The gesture is a choice, not a boolean. Keep it outside the switch counters. */
    private TextView doubleTapRow(LinearLayout card) {
        TextView value = navigation(card, S.DOUBLE_TAP_ACTION, I18n.get(doubleTapLabel(Prefs.doubleTapAction())),
                view -> {
                    hideKeyboard(view);
                    openSheet(doubleTapSheet((LinearLayout) view));
                });
        value.setTag(Prefs.DOUBLE_TAP_ACTION);
        value.setSingleLine(false);
        value.setMaxLines(2);
        value.setHorizontallyScrolling(false);
        value.setMaxWidth(Math.min(dp(154), getResources().getDisplayMetrics().widthPixels / 3));
        ((View) value.getParent()).setTag(S.DOUBLE_TAP_ACTION);
        return value;
    }

    private View doubleTapSheet(LinearLayout anchor) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        sheetHeader(content, I18n.get(S.DOUBLE_TAP_ACTION), I18n.get(S.DOUBLE_TAP_HINT));
        String current = Prefs.doubleTapAction();
        for (String action : new String[]{"like", "comments", "none"}) {
            boolean selected = action.equals(current);
            String label = I18n.get(doubleTapLabel(action));
            LinearLayout option = row(content);
            texts(option, label, null);
            option.setTag(doubleTapLabel(action));
            option.setSelected(selected);
            option.setContentDescription(label);
            option.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View view, android.view.accessibility.AccessibilityNodeInfo node) {
                    super.onInitializeAccessibilityNodeInfo(view, node);
                    node.setClassName("android.widget.RadioButton");
                    node.setCheckable(true);
                    node.setChecked(selected);
                }
            });
            ImageView mark = new ImageView(this);
            mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            mark.setImageDrawable(radio(selected));
            option.addView(mark, new LinearLayout.LayoutParams(dp(22), dp(22)));
            option.setOnClickListener(Safe.click("double tap choice", view -> {
                if (sheet == null || !anchor.isAttachedToWindow()) return;
                if (!action.equals(Prefs.doubleTapAction())) {
                    Prefs.setDoubleTapAction(action);
                    view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                }
                // A result created by the legacy search is not part of the category's sync list.
                TextView value = anchor.findViewWithTag(Prefs.DOUBLE_TAP_ACTION);
                if (value != null) value.setText(label);
                closeSheet();
            }));
        }
        return capped(content);
    }

    /** Navigation and search must never start a repost scan or a removal. */
    private void accountActions(Page page) {
        page.content.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(12)));
        LinearLayout remove = row(page.options());
        optionIcon(remove, S.REPOST_PURGE, false);
        remove.setTag(S.REPOST_PURGE);
        LinearLayout labels = texts(remove, I18n.get(S.REPOST_PURGE), I18n.get(S.REPOST_PURGE_HINT));
        ((TextView) labels.getChildAt(0)).setTextColor(palette.accent);
        ImageView arrow = new ImageView(this);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        arrow.setImageDrawable(new Glyph(Glyph.Kind.CHEVRON, palette.chevron, dp(18)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(18), dp(18));
        params.setMarginStart(dp(10));
        remove.addView(arrow, params);
        remove.setOnClickListener(Safe.click("count reposts", view -> {
            if (sheet == null && pages.peek() == page.root) openSheet(purgeSheet());
        }));
    }

    private View categoryPage(Category category) {
        Page page = new Page(I18n.get(category.title));
        if (category == Category.REGION) {
            buildRegion(page, page.options());
            return page.root;
        }
        if (category == Category.STREAKS) {
            Runnable sync = streaks(page);
            sync.run();
            page.root.setTag(sync);
            return page.root;
        }
        // Each group gets its own heading and card; extra rows sit right under the switch they belong to.
        List<Runnable> syncs = new ArrayList<>();
        LinearLayout card = null;
        S group = null;
        for (Setting setting : SETTINGS) {
            if (setting.category != category) continue;
            if (card == null || setting.group != group) {
                group = setting.group;
                if (category == Category.FEED && group == S.GROUP_FILTERS) {
                    page.section(I18n.get(S.FOR_YOU));
                } else if (group != null) {
                    page.section(I18n.get(group == S.GROUP_REMOVE ? S.FEED_HIDE : group));
                }
                card = page.options();
            }
            if (Prefs.AUTO_SCROLL.equals(setting.key)) {
                TextView action = doubleTapRow(card);
                syncs.add(() -> action.setText(I18n.get(doubleTapLabel(Prefs.doubleTapAction()))));
            }
            toggle(card, setting.title, setting.description, setting.key);
            extras(card, setting.key, syncs);
        }
        if (category == Category.ACCOUNT) accountActions(page);
        if (category == Category.INTERFACE) opacityRow(page);
        for (Runnable sync : syncs) sync.run();
        if (!syncs.isEmpty()) page.root.setTag((Runnable) () -> { for (Runnable sync : syncs) sync.run(); });
        return page.root;
    }

    /** Rows that refine a switch: shown under it, and only while it is on. */
    private void extras(LinearLayout card, String key, List<Runnable> syncs) {
        if (Prefs.BURN_IN.equals(key)) {
            View dim = toggle(card, S.BURN_IN_DIM, S.BURN_IN_DIM_DESC, Prefs.BURN_IN_DIM);
            subOption(dim);
            syncs.add(() -> dim.setVisibility(Prefs.on(Prefs.BURN_IN) ? View.VISIBLE : View.GONE));
            navigation(card, S.HIDE_PARTS, null, view -> push(hidePage(), true));
            TextView rate = navigation(card, S.REFRESH_RATE, refreshLabel(), view -> openSheet(refreshSheet()));
            syncs.add(() -> rate.setText(refreshLabel()));
        } else if (Prefs.ACCENT.equals(key)) {
            TextView value = navigation(card, S.ACCENT_PICK, null, view -> push(colorPage(), true));
            View row = (View) value.getParent();
            syncs.add(() -> {
                value.setCompoundDrawablesRelative(swatch((int) Prefs.number(Prefs.ACCENT_COLOR), dp(22)), null, null, null);
                row.setVisibility(Prefs.on(Prefs.ACCENT) ? View.VISIBLE : View.GONE);
            });
        } else if (Prefs.HD_UPLOAD.equals(key)) {
            TextView value = navigation(card, S.HD_BITRATE, bitrateLabel(), view -> openSheet(bitrateSheet()));
            View row = (View) value.getParent();
            syncs.add(() -> {
                value.setText(bitrateLabel());
                row.setVisibility(Prefs.on(Prefs.HD_UPLOAD) ? View.VISIBLE : View.GONE);
            });
        } else if (Prefs.QUALITY_PICKER.equals(key)) {
            TextView value = navigation(card, S.DL_PLACE, placeLabel(), view -> push(savePage(), true));
            syncs.add(() -> value.setText(placeLabel()));
        } else if (Prefs.EXACT_TIME.equals(key)) {
            View seconds = toggle(card, S.EXACT_TIME_SECONDS, null, Prefs.EXACT_TIME_SECONDS);
            subOption(seconds);
            syncs.add(() -> seconds.setVisibility(Prefs.on(Prefs.EXACT_TIME) ? View.VISIBLE : View.GONE));
        } else if (Prefs.PREFER_H264.equals(key)) {
            TextView wifi = navigation(card, S.QUALITY_WIFI, qualityLabel(Prefs.QUALITY_WIFI),
                    view -> openSheet(qualitySheet(Prefs.QUALITY_WIFI)));
            TextView mobile = navigation(card, S.QUALITY_MOBILE, qualityLabel(Prefs.QUALITY_MOBILE),
                    view -> openSheet(qualitySheet(Prefs.QUALITY_MOBILE)));
            syncs.add(() -> {
                wifi.setText(qualityLabel(Prefs.QUALITY_WIFI));
                mobile.setText(qualityLabel(Prefs.QUALITY_MOBILE));
            });
        } else if (Prefs.RECAP.equals(key)) {
            navigation(card, S.RECAP_OPEN, null, view -> openRecap());
        } else if (Prefs.LIST_BAR.equals(key)) {
            for (ListOrder.Kind kind : ListOrder.Kind.values()) {
                TextView value = navigation(card, kind.title, orderLabel(kind), view -> openSheet(orderSheet(kind)));
                syncs.add(() -> value.setText(orderLabel(kind)));
            }
        } else if (Prefs.AMOLED.equals(key)) {
            TextView value = navigation(card, S.FONT, fontLabel(), view -> openSheet(fontSheet()));
            syncs.add(() -> value.setText(fontLabel()));
        } else if (Prefs.REMEMBER_SPEED.equals(key)) {
            TextView value = navigation(card, S.SPEEDS, null, view -> {
                hideKeyboard(view);
                openSheet(new SpeedSheet(this, palette, locale, this::closeSheet));
            });
            String[] last = {null};
            syncs.add(() -> {
                String raw = Prefs.text(Prefs.SPEEDS);
                if (raw.equals(last[0])) return;
                last[0] = raw;
                value.setText(speedsLabel(raw));
            });
        } else if (Prefs.EXTRA_GESTURES.equals(key)) {
            TextView speed = navigation(card, S.HOLD_SPEED, null, view -> {
                if (pages.peek() == null || !Prefs.on(Prefs.EXTRA_GESTURES)) return;
                LinearLayout content = new LinearLayout(this);
                content.setOrientation(LinearLayout.VERTICAL);
                sheetHeader(content, I18n.get(S.HOLD_SPEED), null);
                content.addView(capped(choiceSheet(Prefs.HOLD_SPEED, HoldSpeed.CHOICES, this::holdSpeedLabel,
                        S.HOLD_SPEED_DESC, this::closeSheet)));
                openSheet(content);
            });
            View row = (View) speed.getParent();
            syncs.add(() -> {
                boolean show = Prefs.on(Prefs.EXTRA_GESTURES);
                row.setVisibility(show ? View.VISIBLE : View.GONE);
                if (show) speed.setText(holdSpeedLabel((int) Prefs.number(Prefs.HOLD_SPEED)));
            });
        } else if (Prefs.FILTER_LANGUAGE.equals(key)) {
            TextView value = navigation(card, S.FEED_LANGUAGES, null, view -> {
                if (Prefs.on(Prefs.FILTER_LANGUAGE)) push(feedLanguagesPage(), true);
            });
            View row = (View) value.getParent();
            String[] last = {null};
            syncs.add(() -> {
                boolean enabled = Prefs.on(Prefs.FILTER_LANGUAGE);
                row.setVisibility(enabled ? View.VISIBLE : View.GONE);
                if (!enabled) return;
                String raw = Prefs.text(Prefs.FEED_LANGUAGES);
                if (raw.equals(last[0])) return;
                last[0] = raw;
                value.setText(feedLanguageSummary(raw));
            });
        } else if (Prefs.AUTO_TRANSLATE.equals(key)) {
            TextView value = navigation(card, S.TRANSLATE_EXCLUDE, null,
                    view -> push(languagesPage(), true));
            View row = (View) value.getParent();
            String[] last = {null};
            syncs.add(() -> {
                boolean enabled = Prefs.on(Prefs.AUTO_TRANSLATE);
                row.setVisibility(enabled ? View.VISIBLE : View.GONE);
                if (!enabled) return;
                String raw = Prefs.text(Prefs.TRANSLATE_EXCLUDE);
                if (raw.equals(last[0])) return;
                last[0] = raw;
                String names = CommentTranslatePolicy.languageNames(raw, I18n.labelLocale());
                value.setText(names.isEmpty() ? raw : names);
            });
        } else if (Prefs.CUSTOM_FILTER.equals(key)) {
            View setup = (View) navigation(card, S.FILTER_SETUP, null, view -> push(filterPage(), true)).getParent();
            syncs.add(() -> setup.setVisibility(Prefs.on(Prefs.CUSTOM_FILTER) ? View.VISIBLE : View.GONE));
        } else if (Prefs.OLD_VIDEOS.equals(key)) {
            TextView value = navigation(card, S.OLD_AGE, null,
                    view -> push(agePage(), true));
            View row = (View) value.getParent();
            syncs.add(() -> {
                boolean enabled = Prefs.on(Prefs.OLD_VIDEOS);
                if (enabled) value.setText(ageLabel());
                row.setVisibility(enabled ? View.VISIBLE : View.GONE);
            });
        } else if (Prefs.AB_LAB.equals(key)) {
            TextView value = navigation(card, S.AB_LAB_OPEN, abLabBadge(),
                    view -> push(abLabPage(), true));
            View row = (View) value.getParent();
            syncs.add(() -> {
                value.setText(abLabBadge());
                row.setVisibility(Prefs.on(Prefs.AB_LAB) ? View.VISIBLE : View.GONE);
            });
        }
    }

    private String abLabBadge() {
        int custom = AbLab.overrideCount();
        return custom > 0 ? String.valueOf(custom) : "";
    }

    /** A slider for the opacity of buttons and captions over videos. */
    private void opacityRow(Page page) {
        page.section(I18n.get(S.OVERLAY_OPACITY));
        LinearLayout card = page.card();
        LinearLayout row = row(card);
        row.setTag(S.OVERLAY_OPACITY);
        row.setBackground(null);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.START);
        TextView value = new TextView(this);
        value.setTextColor(palette.textPrimary);
        value.setTextSize(17);
        value.setTypeface(Fonts.semibold(this));
        row.addView(value);
        android.widget.SeekBar slider = new android.widget.SeekBar(this);
        slider.setMax(90);
        long current = Prefs.number(Prefs.OVERLAY_OPACITY);
        int percent = current <= 0 ? 100 : (int) Math.max(10, Math.min(100, current));
        slider.setProgress(percent - 10);
        slider.setProgressTintList(ColorStateList.valueOf(palette.trackOn));
        slider.setThumbTintList(ColorStateList.valueOf(palette.trackOn));
        java.text.NumberFormat percentFormat = java.text.NumberFormat.getPercentInstance(locale);
        value.setText(percentFormat.format(percent / 100d));
        slider.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(android.widget.SeekBar bar, int progress, boolean user) {
                value.setText(percentFormat.format((progress + 10) / 100d));
            }
            @Override public void onStartTrackingTouch(android.widget.SeekBar bar) { }
            @Override public void onStopTrackingTouch(android.widget.SeekBar bar) {
                Prefs.setNumber(Prefs.OVERLAY_OPACITY, bar.getProgress() + 10);
            }
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(8);
        row.addView(slider, params);
        page.footer(I18n.get(S.OVERLAY_OPACITY_DESC));
    }

    private GradientDrawable swatch(int rgb, int size) {
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setColor(0xFF000000 | rgb);
        circle.setStroke(dp(1), palette.dark ? 0x33FFFFFF : 0x22000000);
        circle.setSize(size, size);
        circle.setBounds(0, 0, size, size);
        return circle;
    }

    /** A saturation/brightness square, a hue strip and a hex field; every change is saved at once. */
    private View colorPage() {
        Page page = new Page(I18n.get(S.ACCENT_PICK));
        int current = (int) Prefs.number(Prefs.ACCENT_COLOR) & 0xFFFFFF;

        LinearLayout sampleCard = page.card();
        LinearLayout sampleRow = row(sampleCard);
        sampleRow.setBackground(null);
        texts(sampleRow, I18n.get(S.ACCENT_SAMPLE), null);
        // Show the actual accent on highlighted text. Switches always stay TikTok teal.
        TextView sample = new TextView(this);
        sample.setTypeface(Fonts.semibold(this));
        sample.setTextSize(17);
        sample.setText(I18n.get(S.ACCENT_SHORT));
        sample.setTextColor(0xFF000000 | current);
        sampleRow.addView(sample, new LinearLayout.LayoutParams(-2, -2));

        page.content.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(12)));
        LinearLayout panelCard = page.card();
        ColorPanel panel = new ColorPanel(this);
        panel.setColor(current);
        LinearLayout.LayoutParams panelParams = new LinearLayout.LayoutParams(-1, -2);
        panelParams.setMargins(dp(8), dp(10), dp(8), dp(4));
        panelCard.addView(panel, panelParams);

        page.section(I18n.get(S.ACCENT_HEX));
        LinearLayout hexCard = page.card();
        LinearLayout row = row(hexCard);
        row.setBackground(null);
        ImageView preview = new ImageView(this);
        GradientDrawable chip = swatch(current, dp(26));
        preview.setImageDrawable(chip);
        LinearLayout.LayoutParams previewParams = new LinearLayout.LayoutParams(dp(26), dp(26));
        previewParams.setMarginEnd(dp(12));
        row.addView(preview, previewParams);
        EditText hex = new EditText(this);
        hex.setBackground(null);
        hex.setPadding(0, 0, 0, 0);
        hex.setText(String.format(Locale.ROOT, "#%06X", current));
        hex.setHint(I18n.get(S.ACCENT_HEX));
        hex.setTextColor(palette.textPrimary);
        hex.setTextSize(17);
        hex.setTypeface(Fonts.semibold(this));
        hex.setSingleLine(true);
        hex.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hex.setFilters(new InputFilter[]{new InputFilter.LengthFilter(7)});
        hex.setImeOptions(EditorInfo.IME_ACTION_DONE);
        row.addView(hex, new LinearLayout.LayoutParams(0, -2, 1));
        boolean[] typing = {false};
        java.util.function.IntConsumer show = rgb -> {
            chip.setColor(0xFF000000 | rgb);
            sample.setTextColor(0xFF000000 | rgb);
        };
        panel.setListener((rgb, done) -> {
            show.accept(rgb);
            typing[0] = true;
            hex.setText(String.format(Locale.ROOT, "#%06X", rgb));
            typing[0] = false;
            if (done) {
                Prefs.setNumber(Prefs.ACCENT_COLOR, rgb);
                panel.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            }
        });
        hex.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                if (typing[0]) return;
                Integer rgb = parseHex(s.toString());
                if (rgb == null) return;
                show.accept(rgb);
                panel.setColor(rgb);
            }
        });
        hex.setOnEditorActionListener((view, action, event) -> {
            Integer rgb = parseHex(hex.getText().toString());
            if (rgb != null) {
                Prefs.setNumber(Prefs.ACCENT_COLOR, rgb);
                hideKeyboard(view);
                pop();
            }
            return true;
        });
        page.footer(I18n.get(S.ACCENT_FOOTER));
        return page.root;
    }

    // ---- font ------------------------------------------------------------------------------

    private String fontLabel() {
        if (!Prefs.on(Prefs.FONT)) return I18n.get(S.FONT_TIKTOK);
        if (!FontSwap.SOURCE_FILE.equals(Prefs.text(Prefs.FONT_SOURCE))) return I18n.get(S.FONT_SYSTEM);
        String name = Prefs.text(Prefs.FONT_FILE);
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** The face a choice will look like: TikTok's (this screen's own font), the system's, or the imported file. */
    private Typeface fontPreview(int choice) {
        if (choice == 1) return Typeface.create("sans-serif", Typeface.NORMAL);
        if (choice == 2) {
            java.io.File file = FontSwap.file(this);
            if (file.isFile()) {
                try {
                    return Typeface.createFromFile(file);
                } catch (RuntimeException broken) {
                    return Fonts.regular(this);
                }
            }
        }
        return Fonts.regular(this);
    }

    /** 0 TikTok, 1 system, 2 file. */
    private static int fontChoice() {
        if (!Prefs.on(Prefs.FONT)) return 0;
        return FontSwap.SOURCE_FILE.equals(Prefs.text(Prefs.FONT_SOURCE)) ? 2 : 1;
    }

    /** A sample line in the chosen font, then the three sources as a single-choice list. */
    private View fontSheet() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        TextView sample = new TextView(this);
        sample.setText(I18n.get(S.FONT_SAMPLE));
        sample.setTextColor(palette.textPrimary);
        sample.setTextSize(22);
        sample.setPadding(dp(18), dp(6), dp(18), dp(14));
        content.addView(sample);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        content.addView(list);
        boolean hasFile = FontSwap.file(this).isFile() && !Prefs.text(Prefs.FONT_FILE).isEmpty();
        S[] titles = {S.FONT_TIKTOK, S.FONT_SYSTEM, S.FONT_FROM_FILE};
        List<ImageView> marks = new ArrayList<>();
        Runnable[] render = new Runnable[1];
        render[0] = () -> {
            int chosen = fontChoice();
            sample.setTypeface(fontPreview(chosen));
            for (int index = 0; index < marks.size(); index++) {
                marks.get(index).setImageDrawable(radio(index == chosen));
            }
        };
        for (int index = 0; index < titles.length; index++) {
            int choice = index;
            LinearLayout row = row(list);
            String detail = null;
            if (choice == 2) {
                detail = hasFile ? Prefs.text(Prefs.FONT_FILE) + " · " + I18n.get(S.FONT_CHANGE) : I18n.get(S.FONT_PICK);
            }
            LinearLayout texts = texts(row, I18n.get(titles[index]), detail);
            ImageView mark = new ImageView(this);
            row.addView(mark, new LinearLayout.LayoutParams(dp(22), dp(22)));
            marks.add(mark);
            if (choice == 2) {
                // The note under "From a file" picks a new file; the row itself selects the saved one.
                View note = texts.getChildCount() > 1 ? texts.getChildAt(texts.getChildCount() - 1) : null;
                if (note != null) note.setOnClickListener(Safe.click("settings", view -> pickFont()));
            }
            row.setOnClickListener(Safe.click("settings", view -> {
                row.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                if (choice == 2 && !(FontSwap.file(this).isFile() && !Prefs.text(Prefs.FONT_FILE).isEmpty())) {
                    pickFont();
                    return;
                }
                Prefs.set(Prefs.FONT, choice != 0);
                if (choice != 0) Prefs.setText(Prefs.FONT_SOURCE, choice == 2 ? FontSwap.SOURCE_FILE : FontSwap.SOURCE_SYSTEM);
                render[0].run();
            }));
        }
        render[0].run();
        fontChanged = () -> {
            if (sheet == null) return;
            openSheet(fontSheet());
        };
        return content;
    }

    private String refreshLabel() {
        long rate = Prefs.number(Prefs.REFRESH_RATE);
        return rate <= 0 ? I18n.get(S.FONT_TIKTOK) : String.format(locale, I18n.get(S.REFRESH_HZ), rate);
    }

    /** TikTok's own choice and every rate the screen offers, as a single-choice list. */
    private View refreshSheet() {
        List<Integer> choices = new ArrayList<>();
        choices.add(0);
        choices.addAll(RefreshRate.rates(this));
        return choiceSheet(Prefs.REFRESH_RATE, choices,
                hz -> hz == 0 ? I18n.get(S.FONT_TIKTOK) : String.format(locale, I18n.get(S.REFRESH_HZ), hz), S.REFRESH_FOOTER,
                // This screen is a TikTok window too, so the new rate shows here at once.
                () -> getWindow().setAttributes(getWindow().getAttributes()));
    }

    private static final S[] QUALITY_NAMES = {S.QUALITY_AUTO, S.QUALITY_BEST, S.QUALITY_SAVER};

    private String qualityLabel(String key) {
        long mode = Prefs.number(key);
        return I18n.get(QUALITY_NAMES[mode >= 0 && mode < QUALITY_NAMES.length ? (int) mode : 0]);
    }

    /** TikTok's own pick, the best rendition, or the smallest, for one kind of network. */
    private View qualitySheet(String key) {
        List<Integer> choices = java.util.Arrays.asList(PlaybackQuality.AUTO, PlaybackQuality.BEST, PlaybackQuality.SAVER);
        return choiceSheet(key, choices, mode -> I18n.get(QUALITY_NAMES[mode]), S.QUALITY_FOOTER, null);
    }

    private static String orderLabel(ListOrder.Kind kind) { return I18n.get(ListOrder.ORDERS[kind.order()]); }

    /** The order of the user's own liked, saved or reposted videos. */
    private View orderSheet(ListOrder.Kind kind) {
        List<Integer> orders = java.util.Arrays.asList(OrderedList.NEWEST, OrderedList.OLDEST, OrderedList.SHUFFLE);
        return choiceSheet(kind.key, orders, order -> I18n.get(ListOrder.ORDERS[order]), S.ORDER_FOOTER, () -> ListOrder.changed(kind));
    }

    private String holdSpeedLabel(int value) {
        return value == 0 ? SpeedInput.label(2f, locale) + " · TikTok" : SpeedInput.label(value / 100f, locale);
    }

    private String bitrateLabel() {
        long mbps = Prefs.number(Prefs.HD_BITRATE);
        return mbps <= 0 ? I18n.get(S.FONT_TIKTOK) : String.format(locale, I18n.get(S.HD_MBPS), mbps);
    }

    private View bitrateSheet() {
        List<Integer> choices = new ArrayList<>();
        for (int mbps : HdUpload.CHOICES) choices.add(mbps);
        return choiceSheet(Prefs.HD_BITRATE, choices,
                mbps -> mbps == 0 ? I18n.get(S.FONT_TIKTOK) : String.format(locale, I18n.get(S.HD_MBPS), mbps), S.HD_BITRATE_DESC, null);
    }

    /** A single-choice list of numbers stored under {@code key}, with a note under it. */
    private View choiceSheet(String key, List<Integer> choices, java.util.function.IntFunction<String> label, S note,
            Runnable picked) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        List<ImageView> marks = new ArrayList<>();
        Runnable render = () -> {
            long chosen = Prefs.number(key);
            for (int index = 0; index < marks.size(); index++) marks.get(index).setImageDrawable(radio(choices.get(index) == chosen));
        };
        for (int value : choices) {
            LinearLayout row = row(content);
            String caption = label.apply(value);
            LinearLayout labels = texts(row, caption, null);
            labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            row.setContentDescription(caption);
            row.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(v, info);
                    info.setClassName("android.widget.RadioButton");
                    info.setCheckable(true);
                    info.setChecked(Prefs.number(key) == value);
                }
            });
            ImageView mark = new ImageView(this);
            mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(mark, new LinearLayout.LayoutParams(dp(22), dp(22)));
            marks.add(mark);
            row.setOnClickListener(Safe.click("settings", view -> {
                row.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                Prefs.setNumber(key, value);
                if (picked != null) picked.run();
                render.run();
            }));
        }
        TextView footer = new TextView(this);
        footer.setText(I18n.get(note));
        footer.setTextColor(palette.textTertiary);
        footer.setTextSize(13);
        footer.setTypeface(Fonts.regular(this));
        footer.setPadding(dp(18), dp(8), dp(18), dp(6));
        content.addView(footer);
        render.run();
        return content;
    }

    private GradientDrawable radio(boolean on) {
        GradientDrawable circle = new GradientDrawable();
        circle.setShape(GradientDrawable.OVAL);
        circle.setSize(dp(22), dp(22));
        if (on) {
            circle.setColor(palette.background);
            circle.setStroke(dp(6.5f), palette.trackOn);
        } else {
            circle.setColor(0);
            circle.setStroke(dp(2), palette.textTertiary);
        }
        return circle;
    }

    private void pickFont() {
        Intent pick = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        pick.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"font/ttf", "font/otf", "font/sfnt", "font/collection",
                "application/x-font-ttf", "application/x-font-otf", "application/font-sfnt", "application/octet-stream"});
        try {
            startActivityForResult(pick, PICK_FONT);
        } catch (RuntimeException unavailable) {
            android.widget.Toast.makeText(this, I18n.get(S.FONT_FAILED), android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == OPEN_BACKUP && (result != RESULT_OK || data == null || data.getData() == null)) fileImportPage = null;
        if (result != RESULT_OK || data == null || data.getData() == null) return;
        if (request == SAVE_BACKUP || request == OPEN_BACKUP) {
            backupFile(request, data.getData());
            return;
        }
        if (request == SAVE_REPORT) {
            Uri target = data.getData();
            new Thread(Safe.run("settings", () -> {
                boolean done = writeText(target, BugReport.build(this));
                runOnUiThread(() -> android.widget.Toast.makeText(this, I18n.get(done ? S.REPORT_SAVED : S.FILE_SAVE_FAILED),
                        android.widget.Toast.LENGTH_SHORT).show());
            }), "tpx-report").start();
            return;
        }
        if (request == SAVE_FLAGS) {
            Uri target = data.getData();
            new Thread(Safe.run("settings", () -> {
                boolean done = writeText(target, AbLab.exportAllJson());
                runOnUiThread(() -> android.widget.Toast.makeText(this, I18n.get(done ? S.AB_LAB_EXPORTED : S.FILE_SAVE_FAILED),
                        android.widget.Toast.LENGTH_SHORT).show());
            }), "tpx-flags-export").start();
            return;
        }
        if (request != PICK_FONT) return;
        Uri uri = data.getData();
        String name = displayName(uri);
        new Thread(Safe.run("settings", () -> {
            String error = FontSwap.importFont(this, uri);
            runOnUiThread(() -> {
                if (error != null) {
                    android.widget.Toast.makeText(this, I18n.get(S.FONT_FAILED), android.widget.Toast.LENGTH_SHORT).show();
                    return;
                }
                Prefs.setText(Prefs.FONT_FILE, name);
                Prefs.setText(Prefs.FONT_SOURCE, FontSwap.SOURCE_FILE);
                Prefs.set(Prefs.FONT, true);
                if (fontChanged != null) fontChanged.run();
            });
        }), "tpx-font-import").start();
    }

    private String displayName(Uri uri) {
        try (android.database.Cursor cursor = getContentResolver().query(uri,
                new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) return cursor.getString(0);
        } catch (RuntimeException ignored) { }
        String last = uri.getLastPathSegment();
        return last == null ? "font" : last.substring(last.lastIndexOf('/') + 1);
    }

    // ---- bottom sheet ----------------------------------------------------------------------

    /** A panel that slides up over a dim layer; tapping the dim or Back closes it. */
    private void openSheet(View content) {
        boolean replacing = sheet != null;
        if (replacing) {
            stopSheetWork();
            root.removeView(sheet);
            sheet = null;
        }
        FrameLayout layer = new FrameLayout(this);
        View dim = new View(this);
        dim.setBackgroundColor(0x99000000);
        layer.addView(dim, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(palette.card);
        float radius = dp(24);
        shape.setCornerRadii(new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
        panel.setBackground(shape);
        panel.setClickable(true);
        panel.setPadding(0, dp(10), 0, dp(12) + bottomInset);
        View grab = new View(this);
        grab.setBackground(rounded(palette.textTertiary, dp(2)));
        grab.setAlpha(0.6f);
        LinearLayout.LayoutParams grabParams = new LinearLayout.LayoutParams(dp(36), dp(4));
        grabParams.gravity = Gravity.CENTER_HORIZONTAL;
        grabParams.bottomMargin = dp(10);
        panel.addView(grab, grabParams);
        panel.addView(content);
        layer.addView(panel, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        dim.setOnClickListener(Safe.click("settings", view -> closeSheet()));
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        sheet = layer;
        if (!replacing && motion()) {
            dim.setAlpha(0f);
            dim.animate().alpha(1f).setDuration(220).setInterpolator(EASE).start();
            panel.setVisibility(View.INVISIBLE);
            panel.post(() -> {
                panel.setTranslationY(panel.getHeight());
                panel.setVisibility(View.VISIBLE);
                panel.animate().translationY(0).setDuration(280).setInterpolator(OPEN).start();
            });
        }
        if (Build.VERSION.SDK_INT >= 33 && sheetBack == null) {
            android.window.OnBackInvokedCallback callback = this::closeSheet;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_OVERLAY, callback);
            sheetBack = callback;
        }
    }

    private void closeSheet() {
        stopSheetWork();
        FrameLayout layer = sheet;
        if (layer == null) return;
        if (layer.findFocus() instanceof EditText) hideKeyboard(layer);
        sheet = null;
        fontChanged = null;
        if (Build.VERSION.SDK_INT >= 33 && sheetBack != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((android.window.OnBackInvokedCallback) sheetBack);
            sheetBack = null;
        }
        View dim = layer.getChildAt(0);
        View panel = layer.getChildAt(1);
        if (!motion()) {
            root.removeView(layer);
            return;
        }
        dim.animate().alpha(0f).setDuration(180).setInterpolator(EASE).start();
        panel.animate().translationY(panel.getHeight()).setDuration(200).setInterpolator(EASE)
                .withEndAction(() -> root.removeView(layer)).start();
    }

    private static Integer parseHex(String value) {
        String hex = value.trim().replace("#", "");
        if (!hex.matches("[0-9a-fA-F]{6}")) return null;
        return Integer.parseInt(hex, 16);
    }

    /** Save to a .json file or copy as text. */
    private View exportSheet() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout save = row(content);
        texts(save, I18n.get(S.BACKUP_SAVE_FILE), "TiktokPatchXposed-settings.json");
        save.setOnClickListener(Safe.click("settings", view -> {
            closeSheet();
            Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("application/json").putExtra(Intent.EXTRA_TITLE, "TiktokPatchXposed-settings.json");
            try {
                startActivityForResult(create, SAVE_BACKUP);
            } catch (RuntimeException unavailable) {
                copySettings();
            }
        }));
        LinearLayout copy = row(content);
        texts(copy, I18n.get(S.BACKUP_COPY), null);
        copy.setOnClickListener(Safe.click("settings", view -> {
            closeSheet();
            copySettings();
        }));
        return content;
    }

    private void copySettings() {
        String json = Prefs.export();
        android.content.ClipboardManager clipboard = getSystemService(android.content.ClipboardManager.class);
        boolean copied = false;
        try {
            if (clipboard != null) {
                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("TiktokPatchXposed", json));
                copied = true;
            }
        } catch (RuntimeException unavailable) { /* Offer the file alternative below. */ }
        android.widget.Toast.makeText(this, I18n.get(copied ? S.BACKUP_COPIED : S.COPY_FAILED),
                android.widget.Toast.LENGTH_SHORT).show();
    }

    private boolean importing;
    private SettingsBackup lastImport;
    private View fileImportPage;

    private void openBackup() {
        if (importing) return;
        Intent open = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        open.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "text/plain", "application/octet-stream"});
        try {
            fileImportPage = pages.peek();
            startActivityForResult(open, OPEN_BACKUP);
        } catch (RuntimeException unavailable) {
            fileImportPage = null;
            toast(S.FILE_OPEN_FAILED);
        }
    }

    private void toast(S message) {
        android.widget.Toast.makeText(this, I18n.get(message), android.widget.Toast.LENGTH_SHORT).show();
    }

    private void backupFile(int request, Uri uri) {
        if (request == OPEN_BACKUP) {
            View origin = fileImportPage;
            fileImportPage = null;
            if (origin != null && origin == pages.peek()) reviewBackup(origin, () -> readText(uri));
            return;
        }
        new Thread(Safe.run("save settings", () -> {
            boolean done = writeText(uri, Prefs.export());
            runOnUiThread(() -> {
                if (!isDestroyed() && !isFinishing()) toast(done ? S.BACKUP_SAVED : S.FILE_SAVE_FAILED);
            });
        }), "tpx-backup").start();
    }

    private void reviewBackup(View origin, java.util.function.Supplier<String> read) {
        reviewChanges(origin, () -> Prefs.reviewBackup(read.get()), false);
    }

    private void reviewChanges(View origin, java.util.function.Supplier<SettingsBackup> review, boolean undo) {
        if (importing || origin != pages.peek()) return;
        hideKeyboard(origin);
        importing = true;
        new Thread(Safe.run("review settings", () -> {
            SettingsBackup checked = null;
            try {
                checked = review.get();
            } finally {
                SettingsBackup result = checked;
                runOnUiThread(Safe.run("show settings changes", () -> {
                    importing = false;
                    if (isDestroyed() || isFinishing() || origin != pages.peek() || sheet != null) return;
                    if (result == null) toast(S.BACKUP_INVALID);
                    else if (result.changes.isEmpty()) {
                        if (undo) {
                            lastImport = null;
                            onPrefsChanged();
                        }
                        toast(undo ? S.BACKUP_NOTHING_TO_UNDO : S.BACKUP_SAME);
                    } else openSheet(backupChanges(origin, result, undo));
                }));
            }
        }), "tpx-review").start();
    }

    private void applyBackup(View origin, SettingsBackup backup, boolean undo) {
        if (importing || origin != pages.peek() || sheet == null) return;
        importing = true;
        closeSheet();
        new Thread(Safe.run("import settings", () -> {
            boolean saved = false;
            try {
                saved = Prefs.applyBackup(backup);
            } finally {
                boolean done = saved;
                runOnUiThread(Safe.run("settings imported", () -> {
                    importing = false;
                    if (isDestroyed() || isFinishing()) return;
                    if (!done) {
                        toast(S.BACKUP_FAILED);
                        return;
                    }
                    lastImport = undo ? null : backup;
                    onPrefsChanged();
                    toast(undo ? S.BACKUP_UNDONE : S.BACKUP_DONE);
                    if (!undo && origin == pages.peek()) pop();
                }));
            }
        }), "tpx-import").start();
    }

    /** Present names, never a backup's raw content, sticker URLs or chat identifiers. */
    private View backupChanges(View origin, SettingsBackup backup, boolean undo) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout changes = new LinearLayout(this);
        changes.setOrientation(LinearLayout.VERTICAL);
        if (undo) sheetHeader(changes, I18n.get(S.BACKUP_UNDO), I18n.get(S.BACKUP_UNDO_HINT));
        java.util.Set<String> enabled = new java.util.LinkedHashSet<>();
        java.util.Set<String> disabled = new java.util.LinkedHashSet<>();
        java.util.Set<String> other = new java.util.LinkedHashSet<>();
        for (Map.Entry<String, Object> change : backup.changes.entrySet()) {
            String title = I18n.get(backupTitle(change.getKey()));
            Object value = change.getValue();
            if (Boolean.TRUE.equals(value)) enabled.add(title);
            else if (Boolean.FALSE.equals(value)) disabled.add(title);
            else if (SettingsBackup.OVERRIDES.equals(change.getKey()) && value instanceof org.json.JSONObject
                    && ((org.json.JSONObject) value).length() == 0) {
                other.add(I18n.get(S.AB_LAB_TITLE) + " · " + I18n.get(S.AB_LAB_RESET_ALL));
            } else if (Prefs.DOUBLE_TAP_ACTION.equals(change.getKey())) {
                other.add(title + " · " + I18n.get(doubleTapLabel((String) value)));
            } else other.add(title);
        }
        if (!enabled.isEmpty()) sheetHeader(changes, I18n.get(S.BACKUP_ENABLE), TextUtils.join("\n", enabled));
        if (Boolean.TRUE.equals(backup.changes.get(Prefs.AUTO_STREAK))) {
            sheetHeader(changes, I18n.get(S.AUTO_STREAK), I18n.get(S.AUTO_STREAK_DESC));
        }
        if (!disabled.isEmpty()) sheetHeader(changes, I18n.get(S.BACKUP_DISABLE), TextUtils.join("\n", disabled));
        if (!other.isEmpty()) sheetHeader(changes, I18n.get(S.BACKUP_OTHER), TextUtils.join("\n", other));
        content.addView(capped(changes));
        LinearLayout apply = row(content);
        texts(apply, I18n.get(S.BACKUP_APPLY), null);
        apply.setOnClickListener(Safe.click("import settings", view -> applyBackup(origin, backup, undo)));
        LinearLayout cancel = row(content);
        texts(cancel, getString(android.R.string.cancel), null);
        cancel.setOnClickListener(Safe.click("cancel import", view -> closeSheet()));
        return content;
    }

    private static S backupTitle(String key) {
        for (Setting setting : SETTINGS) if (key.equals(setting.key)) return setting.title;
        switch (key) {
            case Prefs.DOUBLE_TAP_ACTION: return S.DOUBLE_TAP_ACTION;
            case Prefs.AUTO_SCROLL_PROFILES: return S.AUTO_SCROLL_MENU;
            case Prefs.SETTINGS_SIMPLE: return S.TAB_MAIN;
            case Prefs.EXACT_TIME_SECONDS: return S.EXACT_TIME_SECONDS;
            case Prefs.HIDE_BUTTONS: return S.HIDE_BUTTONS;
            case Prefs.HIDE_CAPTION: return S.HIDE_CAPTION;
            case Prefs.HIDE_MUSIC: return S.HIDE_MUSIC;
            case Prefs.HIDE_TAKO: return S.HIDE_TAKO;
            case Prefs.BURN_IN_DIM: return S.BURN_IN_DIM;
            case Prefs.FONT: return S.FONT;
            case Prefs.STREAK_ONLY_SELECTED: return S.STREAK_MODE_SELECTED;
            case Prefs.UPDATE_CHECK: return S.UPDATE_CHECK;
            case Prefs.REGION: return S.REGION;
            case Prefs.FEED_REGION: return S.FEED_REGION;
            case Prefs.FILTER_WORDS: return S.FILTER_WORDS;
            case Prefs.FILTER_AUTHORS: return S.FILTER_AUTHORS;
            case Prefs.FILTER_COUNTRIES: return S.FILTER_COUNTRIES;
            case Prefs.FEED_LANGUAGES: return S.FEED_LANGUAGES;
            case Prefs.SPEEDS: return S.SPEEDS;
            case Prefs.HOLD_SPEED: return S.HOLD_SPEED;
            case Prefs.TRANSLATE_EXCLUDE: return S.TRANSLATE_EXCLUDE;
            case Prefs.STREAK_STICKER: case Prefs.STREAK_STICKER_TITLE: case Prefs.STREAK_STICKER_URL:
                return S.STREAK_STICKER;
            case Prefs.STREAK_EXCLUDED: return S.STREAK_RECIPIENTS;
            case Prefs.DOWNLOAD_NAME: return S.DL_NAME;
            case Prefs.DOWNLOAD_FOLDER: return S.DL_FOLDER;
            case Prefs.FILTER_MIN_LIKES: return S.FILTER_MIN_LIKES;
            case Prefs.FILTER_MIN_VIEWS: return S.FILTER_MIN_VIEWS;
            case Prefs.ACCENT_COLOR: return S.ACCENT_PICK;
            case Prefs.OVERLAY_OPACITY: return S.OVERLAY_OPACITY;
            case Prefs.REFRESH_RATE: return S.REFRESH_RATE;
            case Prefs.HD_BITRATE: return S.HD_BITRATE;
            case Prefs.STREAK_TIME: return S.STREAK_TIME;
            case Prefs.QUALITY_WIFI: return S.QUALITY_WIFI;
            case Prefs.QUALITY_MOBILE: return S.QUALITY_MOBILE;
            case Prefs.DOWNLOAD_PLACE: return S.DL_PLACE;
            case Prefs.OLD_VIDEO_HOURS: case Prefs.OLD_VIDEO_DAYS: return S.OLD_AGE;
            case Prefs.AB_PINS: return S.AB_PINNED;
            case SettingsBackup.OVERRIDES: return S.AB_LAB_TITLE;
            default: return S.MORE;
        }
    }

    private boolean writeText(Uri uri, String text) {
        try (java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) return false;
            out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return true;
        } catch (java.io.IOException | RuntimeException error) {
            return false;
        }
    }

    /** At most 1 MB: a backup is a few kilobytes, anything bigger is not one. */
    private String readText(Uri uri) {
        try (java.io.InputStream in = getContentResolver().openInputStream(uri)) {
            if (in == null) return null;
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int read; (read = in.read(buffer)) > 0; ) {
                bytes.write(buffer, 0, read);
                if (bytes.size() > SettingsBackup.LIMIT) return null;
            }
            return bytes.toString("UTF-8");
        } catch (java.io.IOException | RuntimeException error) {
            return null;
        }
    }

    /** Clipboard access only follows an explicit tap. A file and pasted text share the same review. */
    private View importPage() {
        Page page = new Page(I18n.get(S.BACKUP_IMPORT));
        LinearLayout actions = page.card();
        navigation(actions, S.BACKUP_OPEN_FILE, null, view -> openBackup());
        navigation(actions, S.BACKUP_PASTE, null, view -> {
            CharSequence pasted = null;
            try {
                android.content.ClipboardManager clipboard = getSystemService(android.content.ClipboardManager.class);
                android.content.ClipData clip = clipboard == null ? null : clipboard.getPrimaryClip();
                if (clip != null && clip.getItemCount() > 0) pasted = clip.getItemAt(0).getText();
            } catch (RuntimeException unavailable) { /* Manual paste and file import remain available. */ }
            if (pasted == null || pasted.length() > SettingsBackup.LIMIT) {
                toast(S.BACKUP_INVALID);
                return;
            }
            String text = pasted.toString();
            reviewBackup(page.root, () -> text);
        });
        page.content.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(12)));
        LinearLayout card = page.card();
        EditText field = new EditText(this);
        field.setBackground(null);
        field.setHint(I18n.get(S.BACKUP_HINT));
        field.setHintTextColor(palette.textSecondary);
        field.setTextColor(palette.textPrimary);
        field.setTextSize(14);
        field.setGravity(Gravity.TOP | Gravity.START);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setMinLines(3);
        field.setMaxLines(6);
        field.setPadding(dp(16), dp(12), dp(16), dp(12));
        card.addView(field, new LinearLayout.LayoutParams(-1, -2));
        navigation(card, S.BACKUP_REVIEW, null, view -> {
            if (field.length() > SettingsBackup.LIMIT) {
                toast(S.BACKUP_INVALID);
                return;
            }
            String text = field.getText().toString();
            reviewBackup(page.root, () -> text);
        });
        return page.root;
    }

    private String speedsLabel(String stored) {
        if (stored.trim().isEmpty()) return I18n.get(S.SPEEDS_TIKTOK);
        return String.format(locale, I18n.get(S.SPEED_SELECTED), PlaybackSpeed.parseSpeeds(stored).size());
    }

    /** Parts of the layer over videos to hide. */
    private View hidePage() {
        Page page = new Page(I18n.get(S.HIDE_PARTS));
        LinearLayout card = page.card();
        String[] keys = {Prefs.HIDE_BUTTONS, Prefs.HIDE_MUSIC, Prefs.HIDE_CAPTION, Prefs.HIDE_TAKO};
        S[] titles = {S.HIDE_BUTTONS, S.HIDE_MUSIC, S.HIDE_CAPTION, S.HIDE_TAKO};
        S[] descriptions = {S.HIDE_BUTTONS_DESC, null, null, S.HIDE_TAKO_DESC};
        for (int index = 0; index < keys.length; index++) toggle(card, titles[index], descriptions[index], keys[index]);
        page.footer(I18n.get(S.HIDE_PARTS_FOOTER));
        return page.root;
    }

    // ---- A/B flag lab ----------------------------------------------------------------------

    private static final String FLAGS_FILE = "TiktokPatchXposed-flags.json";

    /**
     * Developer settings (A/B): searches TikTok's ConfigItem catalogue plus live read server
     * values, with type filters, 3-way boolean sheet, interactive JSON form editor and 3-crash
     * holdback recovery.
     */
    private View abLabPage() {
        return new AbBrowser().page.root;
    }

    /** Keep the filter ids in sync with AbFlagSearch. Common choices come first on a narrow phone. */
    private static final S[] AB_FILTERS = { S.AB_LAB_FILTER_FEATURED, S.AB_LAB_FILTER_ALL, S.AB_LAB_FILTER_CUSTOM,
            S.AB_LAB_FILTER_MOD, S.AB_LAB_FILTER_READ, S.AB_LAB_FILTER_BOOL, S.AB_LAB_FILTER_NUM,
            S.AB_LAB_FILTER_STR, S.AB_LAB_FILTER_JSON };
    private static final int[] AB_ORDER = {0, 2, 1, 3, 4, 5, 6, 7, 8};

    /** The search bar and tabs stay put. ListView recycles only the rows visible under them. */
    private final class AbBrowser {
        final Page page = new Page(I18n.get(S.AB_LAB_TITLE));
        final android.widget.ListView list = new android.widget.ListView(ModSettingsActivity.this);
        final AbCatalogUi rows = new AbCatalogUi(ModSettingsActivity.this, palette, this::edit,
                ModSettingsActivity.this::copyAbKey, this::quick);
        final LinearLayout notice = new LinearLayout(ModSettingsActivity.this);
        final TextView summary = abText(I18n.get(S.AB_LAB_LOADING), 13, false);
        final TextView empty = abText("", 15, false);
        final TextView limited = abText("", 13, false);
        final android.widget.CheckedTextView values = new android.widget.CheckedTextView(ModSettingsActivity.this, null, 0);
        final TextView[] tabs = new TextView[AB_FILTERS.length];
        final EditText search;
        final Map<String, String> module = AbOverrides.forced();
        final java.util.concurrent.ExecutorService worker = java.util.concurrent.Executors.newSingleThreadExecutor(
                task -> new Thread(task, "tpx-ab-search"));
        final Runnable lookup = this::lookup;
        java.util.concurrent.Future<?> pending;
        int filter, generation, limit = AbFlagSearch.CAP;
        boolean ready, toTop = true;
        String overviewText = "";

        AbBrowser() {
            LinearLayout header = new LinearLayout(ModSettingsActivity.this);
            header.setOrientation(LinearLayout.VERTICAL);
            page.content.addView(header, new LinearLayout.LayoutParams(-1, -2));
            LinearLayout line = new LinearLayout(ModSettingsActivity.this);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPaddingRelative(dp(12), 0, dp(4), 0);
            header.addView(line, new LinearLayout.LayoutParams(-1, -2));
            search = searchBox(line);
            ((View) search.getParent()).setLayoutParams(new LinearLayout.LayoutParams(0, dp(48), 1));
            search.setHint(I18n.get(S.AB_LAB_SEARCH));
            search.setContentDescription(I18n.get(S.AB_LAB_SEARCH));
            search.setOnEditorActionListener((v, action, event) -> {
                if (action != EditorInfo.IME_ACTION_SEARCH) return false;
                hideKeyboard(v);
                request(false, true);
                return true;
            });
            line.addView(abIcon(Glyph.Kind.TUNE, S.AB_LAB_FILTERS, this::filters),
                    new LinearLayout.LayoutParams(dp(48), dp(48)));
            addActionsButton();
            addTabs(header);

            list.setDivider(null);
            list.setSelector(new ColorDrawable(0));
            list.setItemsCanFocus(true);
            list.setVerticalScrollBarEnabled(false);
            list.setPadding(dp(8), dp(8), dp(8), 0);
            page.listBelow(header, list, 0);
            LinearLayout intro = new LinearLayout(ModSettingsActivity.this);
            intro.setOrientation(LinearLayout.VERTICAL);
            notice.setOrientation(LinearLayout.VERTICAL);
            intro.addView(notice, new LinearLayout.LayoutParams(-1, -2));
            if (AbLab.heldBack()) showHoldback();
            LinearLayout info = new LinearLayout(ModSettingsActivity.this);
            info.setGravity(Gravity.CENTER_VERTICAL);
            info.setPaddingRelative(dp(12), 0, dp(4), 0);
            summary.setPadding(0, dp(9), 0, dp(9));
            info.addView(summary, new LinearLayout.LayoutParams(0, -2, 1));
            values.setText(I18n.get(S.AB_LAB_SEARCH_VALUES));
            values.setTextSize(13);
            values.setGravity(Gravity.CENTER);
            values.setTypeface(Fonts.semibold(ModSettingsActivity.this));
            values.setMinHeight(dp(48));
            values.setPaddingRelative(dp(8), dp(6), dp(8), dp(6));
            values.setCompoundDrawablePadding(dp(6));
            values.setVisibility(View.GONE);
            values.setOnClickListener(Safe.click("ab values", v -> {
                values.toggle();
                paintValues();
                request(false, true);
            }));
            paintValues();
            info.addView(values, new LinearLayout.LayoutParams(-2, -2));
            intro.addView(info, new LinearLayout.LayoutParams(-1, -2));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(20), dp(44), dp(20), dp(24));
            empty.setVisibility(View.GONE);
            intro.addView(empty, new LinearLayout.LayoutParams(-1, -2));
            list.addHeaderView(intro, null, false);
            limited.setPadding(dp(16), dp(10), dp(16), dp(12));
            limited.setMinHeight(dp(52));
            limited.setGravity(Gravity.CENTER);
            limited.setTypeface(Fonts.semibold(ModSettingsActivity.this));
            limited.setTextColor(palette.textPrimary);
            limited.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), null, null));
            limited.setOnClickListener(Safe.click("ab more", v -> {
                if (!ready || sheet != null || pages.peek() != page.root) return;
                limit += AbFlagSearch.CAP;
                request(false, false);
            }));
            limited.setVisibility(View.GONE);
            list.addFooterView(limited, null, true);
            list.setAdapter(rows);

            search.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
                @Override public void afterTextChanged(Editable s) {
                    values.setVisibility(s.toString().trim().isEmpty() ? View.GONE : View.VISIBLE);
                    paintTabs();
                    request(true, true);
                }
            });
            page.root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View view) { request(false, true); }
                @Override public void onViewDetachedFromWindow(View view) {
                    generation++;
                    search.removeCallbacks(lookup);
                    worker.shutdownNow();
                }
            });
        }

        private void addActionsButton() {
            LinearLayout more = new LinearLayout(ModSettingsActivity.this);
            more.setContentDescription(I18n.get(S.MORE));
            more.setGravity(Gravity.CENTER);
            more.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), null, null));
            for (int i = 0; i < 3; i++) {
                View dot = new View(ModSettingsActivity.this);
                dot.setBackground(rounded(palette.textPrimary, dp(2)));
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(4), dp(4));
                if (i > 0) params.setMarginStart(dp(4));
                more.addView(dot, params);
            }
            more.setOnClickListener(Safe.click("ab actions", v -> {
                hideKeyboard(search);
                LinearLayout actions = abSheet(I18n.get(S.MORE));
                if (!overviewText.isEmpty()) {
                    TextView stats = abText(overviewText, 14, false);
                    stats.setPaddingRelative(dp(18), 0, dp(18), dp(12));
                    actions.addView(stats);
                }
                navigation(actions, I18n.get(S.AB_LAB_EXPORT), null, button -> {
                    closeSheet();
                    exportAbFlags();
                });
                int count = AbLab.overrideCount();
                if (count > 0) {
                    navigation(actions, I18n.get(S.AB_LAB_RESET_ALL), String.valueOf(count),
                            button -> openSheet(abResetSheet(this::refresh)));
                }
                openSheet(abScroll(actions));
            }));
            FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(dp(48), dp(48),
                    Gravity.END | Gravity.CENTER_VERTICAL);
            params.setMarginEnd(dp(4));
            page.toolbar.addView(more, params);
        }

        private void addTabs(LinearLayout header) {
            LinearLayout bar = new LinearLayout(ModSettingsActivity.this);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPaddingRelative(dp(8), 0, dp(8), 0);
            header.addView(bar, new LinearLayout.LayoutParams(-1, -2));
            boolean narrow = getResources().getConfiguration().screenWidthDp < 350;
            for (int id : new int[]{0, 2, 1}) {
                TextView tab = abText(I18n.get(AB_FILTERS[id]), narrow ? 13 : 14, true);
                tab.setMinHeight(dp(48));
                tab.setGravity(Gravity.CENTER);
                tab.setPaddingRelative(dp(2), dp(6), dp(2), dp(6));
                tab.setOnClickListener(Safe.click("ab tab", v -> select(id)));
                tabs[id] = tab;
                bar.addView(tab, new LinearLayout.LayoutParams(0, -2, id == 2 ? 1.28f : id == 0 ? 1.05f : .76f));
            }
            // Advanced scopes are explicitly removable. All main tabs stay in the same position.
            for (int id = 3; id < AB_FILTERS.length; id++) {
                TextView active = abText(I18n.get(AB_FILTERS[id]), 14, true);
                active.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                active.setMinHeight(dp(48));
                active.setPaddingRelative(dp(18), 0, dp(18), 0);
                active.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null,
                        new Glyph(Glyph.Kind.CLOSE, palette.textSecondary, dp(18)), null);
                active.setContentDescription(String.format(locale, I18n.get(S.AB_RESET_LABEL), active.getText()));
                active.setOnClickListener(Safe.click("ab clear filter", v -> select(1)));
                tabs[id] = active;
                header.addView(active, new LinearLayout.LayoutParams(-1, -2));
            }
            paintTabs();
        }

        // A search started in Featured spans the entire catalogue.
        private int scope() {
            return filter == 0 && !search.getText().toString().trim().isEmpty() ? 1 : filter;
        }

        private void paintTabs() {
            int active = scope();
            for (int i = 0; i < tabs.length; i++) {
                TextView tab = tabs[i];
                boolean selected = i == active || i == 1 && active > 2;
                if (i > 2) {
                    tab.setVisibility(selected ? View.VISIBLE : View.GONE);
                    tab.setSelected(selected);
                    continue;
                }
                if (tab.isSelected() == selected && tab.getBackground() != null) continue;
                tab.setSelected(selected);
                tab.setTextColor(selected ? palette.textPrimary : palette.textSecondary);
                android.graphics.drawable.LayerDrawable line = new android.graphics.drawable.LayerDrawable(
                        new android.graphics.drawable.Drawable[]{rounded(selected ? palette.textPrimary : 0, dp(2))});
                line.setLayerHeight(0, dp(2));
                line.setLayerWidth(0, dp(36));
                line.setLayerGravity(0, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
                tab.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), line,
                        new ColorDrawable(0xFFFFFFFF)));
            }
        }

        private void paintValues() {
            boolean on = values.isChecked();
            values.setTextColor(on ? palette.textPrimary : palette.textSecondary);
            GradientDrawable box = rounded(on ? palette.textPrimary : 0, dp(4));
            box.setSize(dp(17), dp(17));
            if (!on) box.setStroke(Math.max(1, dp(1.5f)), palette.textSecondary);
            android.graphics.drawable.Drawable marker = box;
            if (on) marker = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{
                    box, new Glyph(Glyph.Kind.CHECK, palette.background, dp(17))});
            values.setCompoundDrawablesRelativeWithIntrinsicBounds(marker, null, null, null);
        }

        private void select(int id) {
            filter = id;
            if (id == 0 && search.length() != 0) search.setText("");
            paintTabs();
            request(false, true);
        }

        private void filters() {
            hideKeyboard(search);
            LinearLayout choices = abSheet(I18n.get(S.AB_LAB_FILTERS));
            for (int id : AB_ORDER) {
                abChoice(choices, I18n.get(AB_FILTERS[id]), id == scope(), () -> select(id));
            }
            openSheet(abScroll(choices));
        }

        private void showHoldback() {
            LinearLayout warning = card(notice);
            TextView detail = abText(I18n.get(S.AB_LAB_HELD), 14, false);
            detail.setPadding(dp(16), dp(12), dp(16), 0);
            warning.addView(detail);
            navigation(warning, I18n.get(S.AB_LAB_APPLY_AGAIN), null, v -> {
                AbLab.applyAgain();
                refresh();
            });
        }

        private void refresh() {
            if (!AbLab.heldBack()) notice.removeAllViews();
            request(false, false);
        }

        private void request(boolean delayed, boolean resetPosition) {
            if (worker.isShutdown()) return;
            ready = false;
            toTop |= resetPosition;
            if (resetPosition) limit = AbFlagSearch.CAP;
            generation++;
            search.removeCallbacks(lookup);
            if (pending != null) pending.cancel(true);
            if (delayed) search.postDelayed(lookup, 140);
            else lookup();
        }

        private void lookup() {
            if (worker.isShutdown()) return;
            int ticket = generation;
            String query = search.getText().toString().trim();
            boolean includeValues = values.isChecked();
            int selected = scope(), pageLimit = limit;
            Locale language = locale;
            pending = worker.submit(Safe.run("ab lab search", () -> {
                Map<String, String> catalogue = AbLab.catalogue();
                if (Thread.currentThread().isInterrupted()) return;
                java.util.Set<String> pins = Prefs.abPins();
                AbFlagSearch result = new AbFlagSearch(catalogue, AbLab.seen(), module,
                        AbLab.overrides(), language, selected, query, includeValues, pins, pageLimit);
                if (Thread.currentThread().isInterrupted()) return;
                runOnUiThread(Safe.run("ab lab results", () -> {
                    if (ticket != generation || worker.isShutdown() || !pages.contains(page.root)) return;
                    overviewText = String.format(language, I18n.get(S.AB_LAB_SUMMARY),
                            result.total, result.seen, result.changed);
                    String capped = String.format(language, I18n.get(S.AB_LAB_CAPPED), pageLimit);
                    summary.setText(result.capped ? capped
                            : String.format(language, I18n.get(S.AB_LAB_FOUND), result.hits.size()));
                    summary.setVisibility(query.isEmpty() ? View.GONE : View.VISIBLE);
                    empty.setText(I18n.get(selected == 2 && result.changed == 0 && query.isEmpty()
                            ? S.AB_LAB_NO_CHANGES : S.NOTHING_FOUND));
                    empty.setVisibility(result.hits.isEmpty() ? View.VISIBLE : View.GONE);
                    limited.setText(I18n.get(S.AB_SHOW_MORE));
                    limited.setVisibility(result.capped ? View.VISIBLE : View.GONE);
                    rows.submit(result.hits, selected, pins);
                    if (toTop) list.setSelection(0);
                    toTop = false;
                    ready = true;
                }));
            }));
        }

        private boolean current(AbFlagSearch.Hit hit) {
            if (!ready || sheet != null || pages.peek() != page.root || !rows.owns(hit)) return false;
            if (java.util.Objects.equals(AbLab.overrideOf(hit.key), hit.custom)) return true;
            refresh();
            return false;
        }

        private boolean quick(AbFlagSearch.Hit hit) {
            if (!current(hit)) return false;
            if (scope() == 2) {
                if (hit.custom == null) return false;
                AbLab.clear(hit.key);
            } else if (!AbCatalogUi.toggle(hit)) return false;
            refresh();
            return true;
        }

        private void edit(AbFlagSearch.Hit hit) {
            if (!current(hit)) return;
            hideKeyboard(search);
            if (hit.kind == 'Z') {
                openSheet(abBoolSheet(hit.key, hit.description, hit.original, hit.read, hit.module, hit.custom, this::refresh));
            } else if (AbVariants.choices(hit).length != 0) {
                openSheet(abVariantSheet(hit, this::refresh));
            } else {
                openSheet(abManualSheet(hit, this::refresh));
            }
        }
    }

    private void copyAbKey(String key) {
        android.content.ClipboardManager board = getSystemService(android.content.ClipboardManager.class);
        if (board == null) return;
        board.setPrimaryClip(android.content.ClipData.newPlainText("flag", key));
        android.widget.Toast.makeText(this, String.format(locale, I18n.get(S.AB_LAB_COPIED), key),
                android.widget.Toast.LENGTH_SHORT).show();
    }

    private void exportAbFlags() {
        Intent create = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json").putExtra(Intent.EXTRA_TITLE, FLAGS_FILE);
        try {
            startActivityForResult(create, SAVE_FLAGS);
        } catch (RuntimeException unavailable) {
            new Thread(Safe.run("ab lab export", () -> {
                String json = AbLab.exportAllJson();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    android.content.ClipboardManager board = getSystemService(android.content.ClipboardManager.class);
                    if (board == null) return;
                    board.setPrimaryClip(android.content.ClipData.newPlainText("flags", json));
                    android.widget.Toast.makeText(this, I18n.get(S.AB_LAB_EXPORTED), android.widget.Toast.LENGTH_SHORT).show();
                });
            }), "tpx-ab-copy").start();
        }
    }

    private TextView abText(String value, float size, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTypeface(bold ? Fonts.semibold(this) : Fonts.regular(this));
        text.setTextColor(bold ? palette.textPrimary : palette.textSecondary);
        text.setTextSize(size);
        return text;
    }

    private ImageView abIcon(Glyph.Kind icon, S label, Runnable tap) {
        ImageView button = new ImageView(this);
        button.setScaleType(ImageView.ScaleType.CENTER);
        button.setImageDrawable(new Glyph(icon, palette.textPrimary, dp(24)));
        button.setContentDescription(I18n.get(label));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), null, null));
        button.setOnClickListener(Safe.click("ab menu", v -> tap.run()));
        return button;
    }

    private LinearLayout abSheet(String title) {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPaddingRelative(dp(18), 0, dp(6), 0);
        TextView label = abText(title, 17, true);
        label.setTypeface(Fonts.bold(this));
        label.setPadding(0, dp(8), 0, dp(8));
        if (Build.VERSION.SDK_INT >= 28) label.setAccessibilityHeading(true);
        top.addView(label, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(abIcon(Glyph.Kind.CLOSE, S.CLOSE_PANEL, this::closeSheet),
                new LinearLayout.LayoutParams(dp(48), dp(48)));
        content.addView(top, new LinearLayout.LayoutParams(-1, -2));
        return content;
    }

    private View abScroll(LinearLayout body) {
        // Use the available space above the keyboard. Long keys and large text remain scrollable.
        ScrollView scroll = new ScrollView(this) {
            @Override protected void onMeasure(int width, int height) {
                if (MeasureSpec.getMode(height) != MeasureSpec.EXACTLY) {
                    int cap = getResources().getDisplayMetrics().heightPixels * 3 / 4;
                    if (MeasureSpec.getMode(height) == MeasureSpec.AT_MOST) cap = Math.min(cap, MeasureSpec.getSize(height));
                    height = MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST);
                }
                super.onMeasure(width, height);
            }
        };
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        return scroll;
    }

    /** Page choices pop the page. A flag choice must close only its own sheet. */
    private void abChoice(LinearLayout content, String label, boolean selected, Runnable change) {
        abChoice(content, label, null, selected, change);
    }

    private void abChoice(LinearLayout content, String label, String hint, boolean selected, Runnable change) {
        LinearLayout option = row(content);
        texts(option, label, hint);
        ImageView mark = new ImageView(this);
        mark.setImageDrawable(new Glyph(Glyph.Kind.CHECK, palette.accent, dp(22)));
        mark.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        option.addView(mark, new LinearLayout.LayoutParams(dp(22), dp(22)));
        option.setSelected(selected);
        option.setOnClickListener(Safe.click("ab choice", v -> {
            closeSheet();
            if (!selected) change.run();
        }));
    }

    private LinearLayout abEditor(String key, String desc, char kind, String host, String module, Runnable refresh) {
        String title = AbCatalogUi.listTitle(key, desc);
        LinearLayout content = abSheet(title);
        if (SettingsBackup.validPin(key)) {
            LinearLayout top = (LinearLayout) content.getChildAt(0);
            ImageView pin = abIcon(Glyph.Kind.BOOKMARK, S.AB_PIN, () -> {});
            paintBookmark(pin, Prefs.abPins().contains(key));
            pin.setOnClickListener(Safe.click("ab bookmark", v -> {
                Prefs.pinAb(key, !Prefs.abPins().contains(key));
                paintBookmark(pin, Prefs.abPins().contains(key));
                refresh.run();
            }));
            top.addView(pin, 1, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setVisibility(View.GONE);
        TextView reveal = abText(I18n.get(S.AB_LAB_DETAILS), 14, false);
        reveal.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        reveal.setMinHeight(dp(48));
        reveal.setPaddingRelative(dp(18), 0, dp(18), 0);
        reveal.setCompoundDrawablePadding(dp(6));
        Glyph expand = new Glyph(Glyph.Kind.EXPAND, palette.textSecondary, dp(18));
        Glyph collapse = new Glyph(Glyph.Kind.COLLAPSE, palette.textSecondary, dp(18));
        reveal.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, expand, null);
        TextView source = abText("", 13.5f, false);
        reveal.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), null, null));
        reveal.setOnClickListener(v -> {
            boolean open = details.getVisibility() != View.VISIBLE;
            details.setVisibility(open ? View.VISIBLE : View.GONE);
            reveal.setSelected(open);
            reveal.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, open ? collapse : expand, null);
            reveal.setText(I18n.get(open ? S.AB_LAB_HIDE_DETAILS : S.AB_LAB_DETAILS));
            if (open && source.length() == 0) {
                // Large JSON defaults are only laid out if the user asks for them.
                String info = abKindShort(kind);
                if (host != null) info += "  ·  TikTok  " + abSourceValue(AbLab.valueOf(host));
                if (module != null) info += "\n" + I18n.get(S.AB_LAB_MOD_BADGE) + "  " + abSourceValue(module);
                source.setText(info);
            }
        });
        content.addView(reveal, new LinearLayout.LayoutParams(-1, -2));
        content.addView(details, new LinearLayout.LayoutParams(-1, -2));
        if (!TextUtils.isEmpty(desc) && !title.equals(desc)) {
            TextView meaning = abText(desc, 14, false);
            meaning.setPaddingRelative(dp(18), 0, dp(18), dp(6));
            details.addView(meaning, new LinearLayout.LayoutParams(-1, -2));
        }
        TextView detail = abText(key, 13, false);
        detail.setTypeface(Typeface.MONOSPACE);
        detail.setTextDirection(View.TEXT_DIRECTION_LTR);
        detail.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        detail.setTextIsSelectable(true);
        detail.setPaddingRelative(dp(18), 0, dp(18), dp(6));
        details.addView(detail, new LinearLayout.LayoutParams(-1, -2));
        source.setTextIsSelectable(true);
        source.setTextDirection(View.TEXT_DIRECTION_LTR);
        source.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        source.setPaddingRelative(dp(18), dp(2), dp(18), dp(12));
        source.setLineSpacing(0, 1.12f);
        details.addView(source, new LinearLayout.LayoutParams(-1, -2));
        TextView copy = abText(I18n.get(S.AB_COPY_KEY), 14, true);
        copy.setPaddingRelative(dp(18), 0, dp(18), 0);
        copy.setGravity(Gravity.CENTER_VERTICAL);
        copy.setMinHeight(dp(48));
        copy.setOnClickListener(Safe.click("ab copy", v -> copyAbKey(key)));
        details.addView(copy, new LinearLayout.LayoutParams(-1, -2));
        View rule = new View(this);
        rule.setBackgroundColor(palette.hairline);
        content.addView(rule, new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.5f))));
        return content;
    }

    private void paintBookmark(ImageView pin, boolean pinned) {
        pin.setSelected(pinned);
        pin.setContentDescription(I18n.get(pinned ? S.AB_UNPIN : S.AB_PIN));
        pin.setTooltipText(pin.getContentDescription());
        pin.setImageDrawable(new Glyph(pinned ? Glyph.Kind.BOOKMARK_FILLED : Glyph.Kind.BOOKMARK,
                palette.textPrimary, dp(22)));
    }

    private static String abSourceValue(String value) {
        return value.isEmpty() ? "\"\"" : value;
    }

    private static String abKindShort(char kind) {
        switch (kind) {
            case 'Z': return "BOOL";
            case 'I': return "INT";
            case 'J': return "LONG";
            case 'F': return "FLOAT";
            case 'D': return "DOUBLE";
            case 'O': return "JSON";
            default: return "STR";
        }
    }

    private View abManualSheet(AbFlagSearch.Hit hit, Runnable onChanged) {
        return abValueSheet(hit.key, hit.description, hit.kind, hit.original, hit.read, hit.module, hit.custom, onChanged);
    }

    private void automaticChoice(LinearLayout choices, String key, boolean automatic,
                                 String module, String current, Runnable onChanged) {
        String origin = module == null ? "TikTok" : I18n.get(S.AB_LAB_MOD_BADGE);
        String hint = current == null ? origin : origin + " · " + current;
        abChoice(choices, I18n.get(S.AB_AUTO), hint, automatic, () -> {
            AbLab.clear(key);
            onChanged.run();
        });
    }

    private View abVariantSheet(AbFlagSearch.Hit hit, Runnable onChanged) {
        String host = hit.read == null ? hit.original : hit.read;
        String module = AbCatalogUi.moduleValue(hit.kind, hit.module);
        String fallback = module == null ? AbLab.valueOf(host) : module;
        S inherited = AbVariants.label(hit, fallback);
        LinearLayout content = abEditor(hit.key, hit.description, hit.kind, host, module, onChanged);
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.VERTICAL);
        content.addView(choices, 1, new LinearLayout.LayoutParams(-1, -2));
        automaticChoice(choices, hit.key, hit.custom == null, module,
                inherited == null ? null : I18n.get(inherited), onChanged);
        String current = AbLab.valueOf(hit.custom);
        for (AbVariants.Choice choice : AbVariants.choices(hit)) {
            abChoice(choices, I18n.get(choice.label), choice.value.equals(current), () -> {
                AbLab.set(hit.key, hit.kind, choice.value);
                onChanged.run();
            });
        }
        navigation(choices, I18n.get(S.AB_MANUAL), hit.custom != null && AbVariants.label(hit, current) == null
                ? AbCatalogUi.compact(current, 12) : null, v -> openSheet(abManualSheet(hit, onChanged)));
        return abScroll(content);
    }

    private View abBoolSheet(String key, String desc, String defTyped, String seenTyped, String modTyped,
                             String customTyped, Runnable onChanged) {
        String current = AbCatalogUi.moduleValue('Z', customTyped);
        String module = AbCatalogUi.moduleValue('Z', modTyped);
        LinearLayout content = abEditor(key, desc, 'Z', seenTyped == null ? defTyped : seenTyped, module, onChanged);
        LinearLayout choices = new LinearLayout(this);
        choices.setOrientation(LinearLayout.VERTICAL);
        content.addView(choices, 1, new LinearLayout.LayoutParams(-1, -2));
        String fallback = module == null ? AbCatalogUi.moduleValue('Z', seenTyped == null ? defTyped : seenTyped) : module;
        automaticChoice(choices, key, current == null, module, fallback == null ? null
                : I18n.get("true".equals(fallback) ? S.AB_STATE_ON : S.AB_STATE_OFF), onChanged);
        abChoice(choices, I18n.get(S.AB_LAB_ON), "true".equals(current), () -> {
            AbLab.set(key, 'Z', "true");
            onChanged.run();
        });
        abChoice(choices, I18n.get(S.AB_LAB_OFF), "false".equals(current), () -> {
            AbLab.set(key, 'Z', "false");
            onChanged.run();
        });
        return abScroll(content);
    }

    private View abValueSheet(String key, String desc, char kind, String defTyped, String seenTyped, String modTyped,
                              String customTyped, Runnable onChanged) {
        String host = seenTyped != null ? seenTyped : defTyped;
        String module = AbCatalogUi.moduleValue(kind, modTyped);
        String initial = customTyped != null ? AbLab.valueOf(customTyped) : module != null ? module : AbLab.valueOf(host);
        LinearLayout content = abEditor(key, desc, kind, host, module, onChanged);
        LinearLayout editor = new LinearLayout(this);
        editor.setOrientation(LinearLayout.VERTICAL);
        editor.setPadding(dp(18), dp(14), dp(18), dp(8));
        content.addView(editor, new LinearLayout.LayoutParams(-1, -2));

        EditText raw = new EditText(this);
        raw.setTextColor(palette.textPrimary);
        raw.setTextSize(kind == 'O' ? 13 : 16);
        if (kind == 'I' || kind == 'J' || kind == 'F' || kind == 'D') {
            // Request a numeric keyboard without a DigitsKeyListener rewriting values like 1.0E-6.
            raw.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED
                    | (kind == 'F' || kind == 'D' ? InputType.TYPE_NUMBER_FLAG_DECIMAL : 0));
            raw.setSelectAllOnFocus(true);
        } else {
            raw.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            raw.setMinLines(kind == 'O' ? 3 : 1);
            raw.setMaxLines(kind == 'O' ? 10 : 5);
        }
        raw.setTextDirection(View.TEXT_DIRECTION_LTR);
        raw.setTypeface(kind == 'O' ? Typeface.MONOSPACE : Fonts.regular(this));
        raw.setContentDescription(key);
        raw.setBackground(rounded(palette.field == palette.card ? palette.background : palette.field, dp(8)));
        raw.setPadding(dp(12), dp(12), dp(12), dp(12));
        raw.setMinHeight(dp(48));
        raw.setText(initial);

        TextView invalid = abText("", 14, false);
        invalid.setPadding(dp(18), dp(6), dp(18), dp(6));
        invalid.setTextColor(palette.dark ? 0xFFFF889B : 0xFFBB1638);
        invalid.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        invalid.setVisibility(View.GONE);
        java.util.function.Consumer<String> error = problem -> {
            invalid.setText(String.format(locale, I18n.get(S.AB_LAB_INVALID), AbCatalogUi.compact(problem, 60)));
            invalid.setVisibility(View.VISIBLE);
        };

        // A single scrolling surface avoids trapping the last fields behind the keyboard.
        AbLabForm[] form = {kind == 'O' ? AbLabForm.of(this, palette, initial) : null};
        boolean[] formMode = {form[0] != null};
        FrameLayout fields = new FrameLayout(this);
        if (formMode[0]) {
            fields.addView(form[0].view);
            View modes = segmented(new String[]{I18n.get(S.AB_LAB_FORM), I18n.get(S.AB_LAB_RAW_JSON)},
                    () -> formMode[0] ? 0 : 1, picked -> {
                        if (picked == 0) {
                            AbLabForm rebuilt = AbLabForm.of(this, palette, raw.getText().toString());
                            if (rebuilt == null) {
                                error.accept("JSON");
                                return;
                            }
                            form[0] = rebuilt;
                            fields.removeAllViews();
                            fields.addView(rebuilt.view);
                        } else {
                            StringBuilder failed = new StringBuilder();
                            String json = form[0].toJson(failed);
                            if (json == null) {
                                error.accept(failed.toString());
                                return;
                            }
                            raw.setText(json);
                        }
                        invalid.setVisibility(View.GONE);
                        formMode[0] = picked == 0;
                        fields.setVisibility(formMode[0] ? View.VISIBLE : View.GONE);
                        raw.setVisibility(formMode[0] ? View.GONE : View.VISIBLE);
                    });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.bottomMargin = dp(8);
            editor.addView(modes, p);
            editor.addView(fields, new LinearLayout.LayoutParams(-1, -2));
            raw.setVisibility(View.GONE);
        }
        editor.addView(raw, new LinearLayout.LayoutParams(-1, -2));
        if (customTyped != null) {
            String fallback = module == null
                    ? "TikTok · " + AbCatalogUi.compact(host == null ? null : AbLab.valueOf(host), 32)
                    : I18n.get(S.AB_LAB_MOD_BADGE) + " · " + AbCatalogUi.compact(module, 32);
            navigation(content, I18n.get(S.AB_LAB_RESET_ONE), fallback, v -> {
                AbLab.clear(key);
                closeSheet();
                onChanged.run();
            });
        }

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.addView(abScroll(content), new LinearLayout.LayoutParams(-1, -2, 1));
        panel.addView(invalid, new LinearLayout.LayoutParams(-1, -2));
        abActions(panel, I18n.get(S.AB_LAB_SAVE), () -> {
            String value;
            if (formMode[0]) {
                StringBuilder failed = new StringBuilder();
                value = form[0].toJson(failed);
                if (value == null) {
                    error.accept(failed.toString());
                    return;
                }
            } else {
                value = raw.getText().toString();
                if (kind != 'S') value = value.trim();
                String problem = AbLab.validateValue(kind, value);
                if (problem != null) {
                    error.accept(kind == 'O' ? "JSON" : abKindShort(kind));
                    return;
                }
            }
            AbLab.set(key, kind, value);
            closeSheet();
            onChanged.run();
        });
        return panel;
    }

    private void abActions(LinearLayout panel, String action, Runnable confirm) {
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(dp(12), dp(6), dp(12), dp(6));
        TextView cancel = abText(getString(android.R.string.cancel), 15, true);
        TextView apply = abText(action, 15, true);
        for (TextView button : new TextView[]{cancel, apply}) {
            button.setMinHeight(dp(48));
            button.setGravity(Gravity.CENTER);
            button.setPadding(dp(8), dp(8), dp(8), dp(8));
            actions.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        }
        cancel.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), null,
                rounded(0xFFFFFFFF, dp(8))));
        cancel.setOnClickListener(Safe.click("ab cancel", v -> closeSheet()));
        apply.setTextColor(palette.background);
        apply.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.dark ? 0x22000000 : 0x33FFFFFF),
                rounded(palette.textPrimary, dp(8)), null));
        apply.setOnClickListener(Safe.click("ab save", v -> confirm.run()));
        panel.addView(actions, new LinearLayout.LayoutParams(-1, -2));
    }

    private View abResetSheet(Runnable onChanged) {
        LinearLayout content = abSheet(I18n.get(S.AB_LAB_RESET_ALL));
        TextView message = abText(I18n.get(S.AB_LAB_RESET_ASK), 15, false);
        message.setPadding(dp(18), dp(4), dp(18), dp(14));
        content.addView(message);
        abActions(content, I18n.get(S.AB_LAB_RESET_ONE), () -> {
            AbLab.clearAll();
            closeSheet();
            onChanged.run();
        });
        return abScroll(content);
    }

    /** TikTok's own flame picture, the default of auto streaks. */
    private static final String FIRE_URL = "https://p16-tiktokcdn-com.akamaized.net/obj/im-resource-tiktok/fire.webp";

    /**
     * The streaks page: the switch, a preview of the chat as the friend will see it, then when,
     * what and to whom. Everything under the switch dims while it is off. Returns its sync.
     */
    private Runnable streaks(Page page) {
        toggle(page.card(), S.AUTO_STREAK, S.AUTO_STREAK_DESC, Prefs.AUTO_STREAK);

        LinearLayout preview = page.card();
        ((LinearLayout.LayoutParams) preview.getLayoutParams()).topMargin = dp(12);
        preview.setShowDividers(LinearLayout.SHOW_DIVIDER_NONE);
        LinearLayout head = new LinearLayout(this);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPaddingRelative(dp(14), dp(12), dp(14), dp(12));
        ImageView back = new ImageView(this);
        back.setImageDrawable(new Glyph(Glyph.Kind.BACK, palette.textSecondary, dp(20)));
        head.addView(back, new LinearLayout.LayoutParams(dp(20), dp(20)));
        View avatar = new View(this);
        GradientDrawable face = new GradientDrawable();
        face.setShape(GradientDrawable.OVAL);
        face.setColor(palette.trackOff);
        avatar.setBackground(face);
        LinearLayout.LayoutParams avatarParams = new LinearLayout.LayoutParams(dp(30), dp(30));
        avatarParams.setMarginStart(dp(10));
        head.addView(avatar, avatarParams);
        TextView name = new TextView(this);
        name.setText(I18n.get(S.STREAK_PREVIEW_NAME));
        name.setTextColor(palette.textPrimary);
        name.setTextSize(15);
        name.setTypeface(Fonts.semibold(this));
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(-2, -2);
        nameParams.setMarginStart(dp(10));
        head.addView(name, nameParams);
        TextView days = new TextView(this);
        days.setText(java.text.NumberFormat.getIntegerInstance(locale).format(125));
        days.setTextColor(palette.textSecondary);
        days.setTextSize(13);
        days.setTypeface(Fonts.semibold(this));
        days.setCompoundDrawablePadding(dp(3));
        Glyph flame = new Glyph(Glyph.Kind.FLAME, palette.textSecondary, dp(14));
        flame.setBounds(0, 0, dp(14), dp(14));
        days.setCompoundDrawablesRelative(flame, null, null, null);
        LinearLayout.LayoutParams daysParams = new LinearLayout.LayoutParams(-2, -2);
        daysParams.setMarginStart(dp(8));
        head.addView(days, daysParams);
        preview.addView(head);
        View rule = new View(this);
        rule.setBackgroundColor(palette.dark ? 0x14FFFFFF : 0x14000000);
        preview.addView(rule, new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.5f))));
        TextView stamp = new TextView(this);
        stamp.setTextColor(palette.textTertiary);
        stamp.setTextSize(12);
        stamp.setTypeface(Fonts.regular(this));
        stamp.setGravity(Gravity.CENTER);
        stamp.setPadding(dp(16), dp(12), dp(16), dp(8));
        preview.addView(stamp, new LinearLayout.LayoutParams(-1, -2));
        ImageView sticker = new ImageView(this);
        sticker.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams stickerParams = new LinearLayout.LayoutParams(dp(92), dp(92));
        stickerParams.gravity = Gravity.END;
        stickerParams.setMarginEnd(dp(16));
        stickerParams.bottomMargin = dp(16);
        preview.addView(sticker, stickerParams);

        page.section(I18n.get(S.STREAK_SETTINGS));
        LinearLayout settings = page.card();
        LinearLayout timeRow = row(settings);
        timeRow.setTag(S.STREAK_TIME);
        texts(timeRow, I18n.get(S.STREAK_TIME), null);
        TextView chip = new TextView(this);
        chip.setTextColor(palette.textPrimary);
        chip.setTextSize(15);
        chip.setTypeface(Fonts.semibold(this));
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(10), dp(4), dp(10), dp(4));
        chip.setBackground(rounded(palette.pressed, dp(8)));
        timeRow.addView(chip, new LinearLayout.LayoutParams(-2, -2));

        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(4), dp(16), dp(14));
        panel.setVisibility(View.GONE);
        settings.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout wheels = new LinearLayout(this);
        int stored = StreakTiming.minuteOfDay(Prefs.number(Prefs.STREAK_TIME));
        int initial = stored < 0 ? 21 * 60 : stored;
        android.widget.NumberPicker hours = wheel(23, initial / 60);
        android.widget.NumberPicker minutes = wheel(59, initial % 60);
        android.widget.NumberPicker.OnValueChangeListener changed = (picker, old, value) -> {
            picker.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            Prefs.setNumber(Prefs.STREAK_TIME, 1 + hours.getValue() * 60L + minutes.getValue());
        };
        hours.setOnValueChangedListener(changed);
        minutes.setOnValueChangedListener(changed);
        wheels.addView(hours, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams minuteParams = new LinearLayout.LayoutParams(0, -2, 1);
        minuteParams.setMarginStart(dp(12));
        wheels.addView(minutes, minuteParams);
        View modes = segmented(new String[]{I18n.get(S.STREAK_WHEN_FADING), I18n.get(S.STREAK_WHEN_TIME)},
                () -> Prefs.number(Prefs.STREAK_TIME) > 0 ? 1 : 0, index -> Prefs.setNumber(Prefs.STREAK_TIME,
                        index == 0 ? 0 : 1 + hours.getValue() * 60L + minutes.getValue()));
        panel.addView(modes, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout.LayoutParams wheelsParams = new LinearLayout.LayoutParams(-1, -2);
        wheelsParams.topMargin = dp(10);
        panel.addView(wheels, wheelsParams);
        timeRow.setOnClickListener(Safe.click("settings", view -> {
            if (motion()) android.transition.TransitionManager.beginDelayedTransition(page.content);
            panel.setVisibility(panel.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
        }));

        TextView what = navigation(settings, S.STREAK_SEND, stickerLabel(), view -> openSheet(stickerSheet()));
        TextView whom = navigation(settings, S.STREAK_RECIPIENTS, recipientsLabel(), view -> openSheet(recipientsSheet()));
        page.footer(I18n.get(S.STREAK_TIME_NOTE));

        // "Selected: N" needs the streak chats; read them once, quietly, while the page opens.
        new Thread(Safe.run("settings", () -> {
            List<AutoStreakManager.Partner> partners = AutoStreakManager.partners();
            if (partners != null) runOnUiThread(() -> {
                lastPartners = partners;
                whom.setText(recipientsLabel());
            });
        }), "tpx-streak-count").start();
        String[] shownSticker = {null};
        return () -> {
            int minute = StreakTiming.minuteOfDay(Prefs.number(Prefs.STREAK_TIME));
            String time = minute < 0 ? null : String.format(locale, "%02d:%02d", minute / 60, minute % 60);
            chip.setText(time == null ? I18n.get(S.STREAK_AUTO) : time);
            stamp.setText(time == null ? I18n.get(S.STREAK_PREVIEW_FADING) : String.format(locale, I18n.get(S.STREAK_TODAY), time));
            wheels.setVisibility(minute < 0 ? View.GONE : View.VISIBLE);
            if (modes.getTag() instanceof Runnable) ((Runnable) modes.getTag()).run();
            what.setText(stickerLabel());
            whom.setText(recipientsLabel());
            String id = StreakSticker.chosen();
            String key = id == null ? "fire" : id;
            if (!key.equals(shownSticker[0])) {
                shownSticker[0] = key;
                sticker.setImageDrawable(null);
                String url = Prefs.text(Prefs.STREAK_STICKER_URL);
                loadPicture(sticker, key, id == null || url.isEmpty() ? java.util.Collections.singletonList(FIRE_URL)
                        : java.util.Collections.singletonList(url));
            }
            boolean on = Prefs.on(Prefs.AUTO_STREAK);
            for (View part : new View[]{preview, settings}) {
                float alpha = on ? 1f : 0.35f;
                if (motion()) part.animate().alpha(alpha).setDuration(180).start();
                else part.setAlpha(alpha);
                enable(part, on);
            }
        };
    }

    private void enable(View view, boolean on) {
        view.setEnabled(on);
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) enable(group.getChildAt(index), on);
        }
    }

    /** A wheel of 0..max shown as two digits, in the page's colors. */
    private android.widget.NumberPicker wheel(int max, int value) {
        android.widget.NumberPicker picker = new android.widget.NumberPicker(this);
        picker.setMinValue(0);
        picker.setMaxValue(max);
        picker.setValue(value);
        java.text.NumberFormat twoDigits = java.text.NumberFormat.getIntegerInstance(locale);
        twoDigits.setMinimumIntegerDigits(2);
        twoDigits.setGroupingUsed(false);
        picker.setFormatter(number -> twoDigits.format(number));
        picker.setDescendantFocusability(android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        picker.setBackground(rounded(palette.pressed, dp(12)));
        if (Build.VERSION.SDK_INT >= 29) {
            picker.setTextColor(palette.textPrimary);
            picker.setSelectionDividerHeight(0);
        }
        return picker;
    }

    /**
     * Two or more options in one pill; the chosen one sits on a lighter pill. The view's tag is a
     * Runnable that redraws it from {@code current}.
     */
    private View segmented(String[] labels, java.util.function.IntSupplier current, java.util.function.IntConsumer pick) {
        LinearLayout bar = new LinearLayout(this);
        bar.setPadding(dp(3), dp(3), dp(3), dp(3));
        bar.setBackground(rounded(palette.pressed, dp(10)));
        List<TextView> items = new ArrayList<>();
        Runnable render = () -> {
            int chosen = current.getAsInt();
            for (int index = 0; index < items.size(); index++) {
                TextView item = items.get(index);
                boolean on = index == chosen;
                item.setBackground(on ? rounded(palette.trackOff, dp(8)) : null);
                item.setTextColor(on ? palette.textPrimary : palette.textSecondary);
                item.setTypeface(on ? Fonts.semibold(this) : Fonts.regular(this));
                item.setSelected(on);
            }
        };
        for (int index = 0; index < labels.length; index++) {
            TextView item = new TextView(this);
            item.setText(labels[index]);
            item.setTextSize(14);
            item.setGravity(Gravity.CENTER);
            item.setSingleLine(true);
            item.setEllipsize(TextUtils.TruncateAt.END);
            item.setPadding(dp(8), dp(8), dp(8), dp(8));
            int chosen = index;
            item.setOnClickListener(Safe.click("settings", view -> {
                if (!view.isEnabled() || current.getAsInt() == chosen) return;
                view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
                pick.accept(chosen);
                render.run();
            }));
            bar.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
            items.add(item);
        }
        render.run();
        bar.setTag(render);
        return bar;
    }

    private String stickerLabel() {
        if (StreakSticker.chosen() == null) return I18n.get(S.STREAK_FLAME);
        String title = Prefs.text(Prefs.STREAK_STICKER_TITLE);
        return title == null || title.isEmpty() ? I18n.get(S.STREAK_STICKER) : title;
    }

    /** Title and a quiet line under it, at the top of a bottom sheet. */
    private void sheetHeader(LinearLayout content, String title, String description) {
        TextView heading = new TextView(this);
        heading.setText(title);
        heading.setTextColor(palette.textPrimary);
        heading.setTextSize(18);
        heading.setTypeface(Fonts.bold(this));
        heading.setPadding(dp(18), 0, dp(18), description == null ? dp(8) : 0);
        if (description == null) heading.setGravity(Gravity.CENTER_HORIZONTAL);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        content.addView(heading);
        if (description == null) return;
        TextView line = new TextView(this);
        line.setText(description);
        line.setTextColor(palette.textSecondary);
        line.setTextSize(13.5f);
        line.setTypeface(Fonts.regular(this));
        line.setPadding(dp(18), dp(4), dp(18), dp(12));
        content.addView(line);
    }

    /** Puts {@code body} in a scroll view no taller than about half the screen. */
    private View capped(View body) {
        ScrollView scroll = new ScrollView(this) {
            @Override protected void onMeasure(int width, int height) {
                int cap = getResources().getDisplayMetrics().heightPixels / 2;
                if (MeasureSpec.getMode(height) != MeasureSpec.UNSPECIFIED) cap = Math.min(cap, MeasureSpec.getSize(height));
                super.onMeasure(width, MeasureSpec.makeMeasureSpec(cap, MeasureSpec.AT_MOST));
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
        return scroll;
    }

    private String recipientsLabel() {
        if (!Prefs.on(Prefs.STREAK_ONLY_SELECTED)) return I18n.get(S.STREAK_EVERYONE);
        List<AutoStreakManager.Partner> known = lastPartners;
        if (known == null) return I18n.get(S.STREAK_MODE_SELECTED);
        java.util.Set<String> excluded = AutoStreakManager.excluded();
        int count = 0;
        for (AutoStreakManager.Partner partner : known) if (!excluded.contains(partner.conversation)) count++;
        return String.format(locale, I18n.get(S.STREAK_SELECTED), count);
    }

    /** Streak chats as last read for the recipients sheet; the row's "Selected: N" counts them. */
    private volatile List<AutoStreakManager.Partner> lastPartners;

    /** Everyone, or only the checked chats; changes are kept on "Save". */
    private View recipientsSheet() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        sheetHeader(content, I18n.get(S.STREAK_RECIPIENTS_TITLE), I18n.get(S.STREAK_RECIPIENTS_DESC));
        boolean[] some = {Prefs.on(Prefs.STREAK_ONLY_SELECTED)};
        java.util.Set<String> excluded = new java.util.HashSet<>();
        for (String id : Prefs.text(Prefs.STREAK_EXCLUDED).split(",")) if (!id.trim().isEmpty()) excluded.add(id.trim());
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        Runnable dim = () -> {
            list.setAlpha(some[0] ? 1f : 0.45f);
            enable(list, some[0]);
        };
        View modes = segmented(new String[]{I18n.get(S.STREAK_MODE_ALL), I18n.get(S.STREAK_MODE_SELECTED)},
                () -> some[0] ? 1 : 0, index -> {
                    some[0] = index == 1;
                    dim.run();
                });
        LinearLayout.LayoutParams modeParams = new LinearLayout.LayoutParams(-1, -2);
        modeParams.setMargins(dp(16), 0, dp(16), dp(8));
        content.addView(modes, modeParams);
        content.addView(capped(list));
        TextView status = new TextView(this);
        status.setText(I18n.get(S.STREAK_RECIPIENTS_LOADING));
        status.setTextColor(palette.textSecondary);
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(24), dp(16), dp(24), dp(16));
        list.addView(status);
        dim.run();
        new Thread(Safe.run("settings", () -> {
            List<AutoStreakManager.Partner> partners = AutoStreakManager.partners();
            java.util.Map<String, StreakPeople.Person> people = partners == null ? null : StreakPeople.lookup(partners);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (partners == null || partners.isEmpty()) {
                    status.setText(I18n.get(S.STREAK_RECIPIENTS_EMPTY));
                    return;
                }
                lastPartners = partners;
                list.removeAllViews();
                for (AutoStreakManager.Partner partner : partners) {
                    StreakPeople.Person person = people == null ? null : people.get(partner.peer);
                    recipientRow(list, partner, person, excluded);
                }
                dim.run();
            });
        }), "tpx-streak-partners").start();
        TextView save = new TextView(this);
        save.setText(I18n.get(S.STREAK_SAVE));
        save.setTextColor(palette.background);
        save.setTextSize(16);
        save.setTypeface(Fonts.semibold(this));
        save.setGravity(Gravity.CENTER);
        save.setPadding(0, dp(13), 0, dp(13));
        save.setBackground(rounded(palette.textPrimary, dp(14)));
        save.setOnClickListener(Safe.click("settings", view -> {
            Prefs.setText(Prefs.STREAK_EXCLUDED, String.join(",", excluded));
            Prefs.set(Prefs.STREAK_ONLY_SELECTED, some[0]);
            closeSheet();
        }));
        LinearLayout.LayoutParams saveParams = new LinearLayout.LayoutParams(-1, -2);
        saveParams.setMargins(dp(16), dp(12), dp(16), 0);
        content.addView(save, saveParams);
        return content;
    }

    /** Avatar, name and streak length, with a check box; unchecking leaves the chat out. */
    private void recipientRow(LinearLayout list, AutoStreakManager.Partner partner, StreakPeople.Person person,
            java.util.Set<String> excluded) {
        LinearLayout row = row(list);
        row.setBackground(null);
        ImageView avatar = new ImageView(this);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable face = new GradientDrawable();
        face.setShape(GradientDrawable.OVAL);
        face.setColor(palette.trackOff);
        avatar.setBackground(face);
        avatar.setClipToOutline(true);
        LinearLayout.LayoutParams avatarParams = new LinearLayout.LayoutParams(dp(38), dp(38));
        avatarParams.setMarginEnd(dp(12));
        row.addView(avatar, avatarParams);
        if (person != null && person.avatar != null) {
            loadPicture(avatar, "avatar_" + partner.peer, java.util.Collections.singletonList(person.avatar));
        }
        String name = person != null && person.name != null && !person.name.isEmpty() ? person.name
                : person != null && person.handle != null ? "@" + person.handle : "id " + partner.peer;
        LinearLayout texts = texts(row, name, String.valueOf(partner.days));
        TextView days = (TextView) texts.getChildAt(texts.getChildCount() - 1);
        Glyph flame = new Glyph(Glyph.Kind.FLAME, palette.textSecondary, dp(13));
        flame.setBounds(0, 0, dp(13), dp(13));
        days.setCompoundDrawablesRelative(flame, null, null, null);
        days.setCompoundDrawablePadding(dp(3));
        ImageView box = new ImageView(this);
        Runnable draw = () -> box.setImageDrawable(checkBox(!excluded.contains(partner.conversation)));
        draw.run();
        row.addView(box, new LinearLayout.LayoutParams(dp(22), dp(22)));
        row.setOnClickListener(Safe.click("settings", view -> {
            if (!view.isEnabled()) return;
            view.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
            if (!excluded.remove(partner.conversation)) excluded.add(partner.conversation);
            draw.run();
        }));
    }

    private android.graphics.drawable.Drawable checkBox(boolean on) {
        GradientDrawable square = new GradientDrawable();
        square.setCornerRadius(dp(6));
        square.setSize(dp(22), dp(22));
        if (!on) {
            square.setStroke(dp(2), palette.textTertiary);
            return square;
        }
        square.setColor(palette.accent);
        Glyph check = new Glyph(Glyph.Kind.CHECK, palette.background, dp(16));
        android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{square, check});
        layers.setLayerInset(1, dp(3), dp(3), dp(3), dp(3));
        return layers;
    }

    /** What auto streaks send: TikTok's flame first, then the user's favourite stickers. */
    private View stickerSheet() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        sheetHeader(content, I18n.get(S.STREAK_SEND), I18n.get(S.STREAK_STICKER_DESC));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        content.addView(capped(body));
        List<StreakSticker.Choice> shown = new ArrayList<>();
        shown.add(new StreakSticker.Choice("", I18n.get(S.STREAK_FLAME), java.util.Collections.singletonList(FIRE_URL)));
        stickerGrid(body, shown);
        TextView status = new TextView(this);
        status.setText(I18n.get(S.STREAK_LOADING));
        status.setTextColor(palette.textSecondary);
        status.setTextSize(14);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(16), dp(12), dp(16), dp(12));
        body.addView(status);
        new Thread(Safe.run("settings", () -> {
            List<StreakSticker.Choice> stickers = StreakSticker.favourites();
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (stickers == null || stickers.isEmpty()) {
                    status.setText(I18n.get(stickers == null ? S.STREAK_OUTSIDE : S.STREAK_NONE));
                    return;
                }
                body.removeAllViews();
                shown.addAll(stickers);
                stickerGrid(body, shown);
            });
        }), "tpx-favourite-stickers").start();
        return content;
    }

    /** Four stickers a row; the chosen one is framed and marked, a tap picks and closes. */
    private void stickerGrid(LinearLayout card, List<StreakSticker.Choice> stickers) {
        String chosen = StreakSticker.chosen() == null ? "" : StreakSticker.chosen();
        LinearLayout grid = new LinearLayout(this);
        grid.setOrientation(LinearLayout.VERTICAL);
        grid.setPadding(dp(12), 0, dp(12), dp(4));
        card.addView(grid, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout line = null;
        for (int index = 0; index < stickers.size(); index++) {
            if (index % 4 == 0) {
                line = new LinearLayout(this);
                grid.addView(line, new LinearLayout.LayoutParams(-1, dp(84)));
            }
            StreakSticker.Choice sticker = stickers.get(index);
            boolean selected = sticker.id.equals(chosen);
            FrameLayout cell = new FrameLayout(this);
            GradientDrawable frame = new GradientDrawable();
            frame.setCornerRadius(dp(14));
            frame.setColor(palette.pressed);
            if (selected) frame.setStroke(dp(2), palette.accent);
            cell.setBackground(frame);
            ImageView image = new ImageView(this);
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            cell.addView(image, new FrameLayout.LayoutParams(dp(60), dp(60), Gravity.CENTER));
            loadPicture(image, sticker.id.isEmpty() ? "fire" : sticker.id, sticker.previews);
            if (selected) {
                ImageView mark = new ImageView(this);
                mark.setImageDrawable(new Glyph(Glyph.Kind.CHECK, palette.background, dp(12)));
                mark.setScaleType(ImageView.ScaleType.CENTER);
                GradientDrawable dot = new GradientDrawable();
                dot.setShape(GradientDrawable.OVAL);
                dot.setColor(palette.accent);
                mark.setBackground(dot);
                FrameLayout.LayoutParams markParams = new FrameLayout.LayoutParams(dp(18), dp(18), Gravity.TOP | Gravity.END);
                markParams.setMargins(0, dp(5), dp(5), 0);
                cell.addView(mark, markParams);
            }
            cell.setContentDescription(sticker.title);
            Runnable choose = () -> {
                Prefs.setText(Prefs.STREAK_STICKER, sticker.id);
                Prefs.setText(Prefs.STREAK_STICKER_TITLE, sticker.id.isEmpty() ? "" : sticker.title);
                Prefs.setText(Prefs.STREAK_STICKER_URL, sticker.id.isEmpty() || sticker.previews.isEmpty() ? "" : sticker.previews.get(0));
                closeSheet();
            };
            cell.setOnClickListener(Safe.click("settings", view -> {
                if (motion()) view.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).withEndAction(choose).start();
                else choose.run();
            }));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(76), 1);
            params.setMargins(dp(4), dp(4), dp(4), dp(4));
            line.addView(cell, params);
        }
        while (line != null && line.getChildCount() < 4) line.addView(new View(this), new LinearLayout.LayoutParams(0, dp(76), 1));
    }

    // Construct these only if an image-bearing page is opened. Do not retain activity views
    // or a full image cache for the lifetime of TikTok's main process.
    private java.util.concurrent.ExecutorService pictures;
    private android.util.LruCache<String, byte[]> pictureCache;

    @Override protected void onDestroy() {
        lastImport = null;
        stopSheetWork();
        if (pictures != null) pictures.shutdownNow();
        if (pictureCache != null) pictureCache.evictAll();
        super.onDestroy();
    }

    private void loadPicture(ImageView view, String id, java.util.List<String> urls) {
        if (isFinishing() || isDestroyed()) return;
        if (pictures == null) {
            pictures = java.util.concurrent.Executors.newFixedThreadPool(lowRam ? 1 : 3);
            pictureCache = new android.util.LruCache<String, byte[]>(lowRam ? 1 << 20 : 6 << 20) {
                @Override protected int sizeOf(String key, byte[] value) { return value.length; }
            };
        }
        int limit = Math.min(dp(72), lowRam ? 160 : 384);
        int byteLimit = lowRam ? 2 << 20 : 6 << 20;
        boolean animate = Build.VERSION.SDK_INT >= 28 && motion();
        Object request = new Object();
        view.setTag(request);
        java.lang.ref.WeakReference<ImageView> target = new java.lang.ref.WeakReference<>(view);
        pictures.execute(Safe.run("settings", () -> {
            if (isFinishing() || isDestroyed() || target.get() == null) return;
            java.io.File file = new java.io.File(new java.io.File(getCacheDir(), "tpx_stickers"),
                    id.replaceAll("[^0-9A-Za-z_-]", "_"));
            byte[] bytes = pictureCache.get(id);
            if (bytes == null && file.isFile()) {
                try (java.io.InputStream input = new java.io.FileInputStream(file)) {
                    bytes = PreviewImage.read(input, file.length(), byteLimit);
                } catch (java.io.IOException ignored) {
                    bytes = null;
                }
            }
            if (bytes == null) {
                bytes = fetch(urls, byteLimit);
                if (bytes == null || Thread.currentThread().isInterrupted()) return;
                try {
                    java.io.File folder = file.getParentFile();
                    if (folder != null && (folder.isDirectory() || folder.mkdirs())) java.nio.file.Files.write(file.toPath(), bytes);
                } catch (java.io.IOException ignored) {
                    // Shown anyway; fetched again next time.
                }
            }
            if (isDestroyed() || target.get() == null || Thread.currentThread().isInterrupted()) return;
            if (bytes.length <= pictureCache.maxSize()) pictureCache.put(id, bytes);
            try {
                android.graphics.drawable.Drawable picture = Build.VERSION.SDK_INT >= 28 && animate
                        ? decoded(bytes, limit) : still(bytes, limit);
                runOnUiThread(() -> {
                    ImageView dest = target.get();
                    if (isFinishing() || isDestroyed() || dest == null || !dest.isAttachedToWindow()
                            || dest.getTag() != request) return;
                    dest.setImageDrawable(picture);
                    if (Build.VERSION.SDK_INT >= 28 && motion()
                            && picture instanceof android.graphics.drawable.AnimatedImageDrawable) {
                        ((android.graphics.drawable.AnimatedImageDrawable) picture).start();
                    }
                });
            } catch (Exception broken) {
                pictureCache.remove(id);
                file.delete();
            }
        }));
    }

    @android.annotation.TargetApi(28)
    private static android.graphics.drawable.Drawable decoded(byte[] bytes, int limit) throws java.io.IOException {
        return android.graphics.ImageDecoder.decodeDrawable(
                android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(bytes)),
                (decoder, info, source) -> {
                    int width = info.getSize().getWidth();
                    int height = info.getSize().getHeight();
                    float scale = Math.min(1f, (float) limit / Math.max(width, height));
                    decoder.setTargetSize(Math.max(1, Math.round(width * scale)), Math.max(1, Math.round(height * scale)));
                });
    }

    /** Android 8.1 and reduced motion use a sampled first frame, never a full-size avatar. */
    private android.graphics.drawable.Drawable still(byte[] bytes, int limit) throws java.io.IOException {
        android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        options.inSampleSize = PreviewImage.sample(options.outWidth, options.outHeight, limit);
        options.inJustDecodeBounds = false;
        android.graphics.Bitmap bitmap = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        if (bitmap == null) throw new java.io.IOException("not a picture");
        return new android.graphics.drawable.BitmapDrawable(getResources(), bitmap);
    }

    private byte[] fetch(java.util.List<String> urls, int maxBytes) {
        for (String url : urls) {
            if (isFinishing() || isDestroyed() || Thread.currentThread().isInterrupted()) return null;
            java.net.HttpURLConnection connection = null;
            try {
                connection = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                connection.setConnectTimeout(8_000);
                connection.setReadTimeout(12_000);
                if (connection.getResponseCode() != 200) continue;
                long length = connection.getContentLengthLong();
                if (length > maxBytes) continue;
                try (java.io.InputStream input = connection.getInputStream()) {
                    byte[] data = PreviewImage.read(input, length, maxBytes);
                    if (data != null) return data;
                }
            } catch (Exception ignored) {
                // Next mirror.
            } finally {
                if (connection != null) connection.disconnect();
            }
        }
        return null;
    }

    private static final S[] PLACE_NAMES = {S.DL_PLACE_BY_TYPE, S.DL_PLACE_DOWNLOAD, S.DL_PLACE_DCIM};

    private String placeLabel() {
        long place = Prefs.number(Prefs.DOWNLOAD_PLACE);
        String base = place == MediaDownload.PLACE_DOWNLOAD ? android.os.Environment.DIRECTORY_DOWNLOADS
                : place == MediaDownload.PLACE_DCIM ? android.os.Environment.DIRECTORY_DCIM
                : android.os.Environment.DIRECTORY_MOVIES;
        String folder = Prefs.text(Prefs.DOWNLOAD_FOLDER).trim();
        return base + "/" + (folder.isEmpty() ? DownloadName.DEFAULT_FOLDER : folder);
    }

    private View savePage() {
        Page page = new Page(I18n.get(S.DL_PLACE));
        TextView example = new TextView(this);
        Runnable preview = Safe.run("settings", () -> {
            long now = System.currentTimeMillis();
            DownloadName.Info sample = new DownloadName.Info("tiktok", "TikTok", "7412345678901234567", now);
            String name = DownloadName.file(Prefs.text(Prefs.DOWNLOAD_NAME), sample, DownloadFormat.Kind.VIDEO, "1080p",
                    1, 1, now + "_1a2b3c4d", "mp4", now, java.util.TimeZone.getDefault());
            String path = MediaDownload.target(DownloadFormat.Kind.VIDEO, sample, now).path;
            example.setText(String.format(locale, I18n.get(S.DL_EXAMPLE), path + "/" + name));
        });
        page.section(I18n.get(S.DL_PLACE_WHERE));
        List<Integer> places = java.util.Arrays.asList(MediaDownload.PLACE_BY_TYPE, MediaDownload.PLACE_DOWNLOAD,
                MediaDownload.PLACE_DCIM);
        page.card().addView(choiceSheet(Prefs.DOWNLOAD_PLACE, places, place -> I18n.get(PLACE_NAMES[place]),
                S.DL_PLACE_FOOTER, preview));
        page.section(I18n.get(S.DL_FOLDER));
        EditText folder = textField(page.card(), Prefs.DOWNLOAD_FOLDER, DownloadName.DEFAULT_FOLDER, preview);
        page.footer(I18n.get(S.DL_FOLDER_FOOTER));
        page.section(I18n.get(S.DL_NAME));
        EditText name = textField(page.card(), Prefs.DOWNLOAD_NAME, "TikTok_{id}_…", preview);
        page.footer(I18n.get(S.DL_NAME_FOOTER));
        example.setTextColor(palette.textSecondary);
        example.setTextSize(13);
        example.setTypeface(Fonts.regular(this));
        example.setTextIsSelectable(true);
        example.setPadding(dp(24), dp(14), dp(24), 0);
        page.content.addView(example);
        for (EditText field : new EditText[]{folder, name}) {
            field.setSingleLine(true);
            field.setMinLines(1);
        }
        preview.run();
        return page.root;
    }

    private View excludePage() {
        Page page = new Page(I18n.get(S.TRANSLATE_CODES));
        EditText field = textField(page.card(), Prefs.TRANSLATE_EXCLUDE, I18n.get(S.TRANSLATE_EXCLUDE_HINT));
        TextView summary = new TextView(this);
        summary.setTypeface(Fonts.regular(this));
        summary.setTextSize(14);
        summary.setTextColor(palette.textSecondary);
        summary.setPaddingRelative(dp(24), dp(10), dp(24), 0);
        summary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        page.content.addView(summary);
        Runnable explain = () -> {
            String input = field.getText().toString();
            String unknown = CommentTranslatePolicy.invalidCodes(input);
            String labels = CommentTranslatePolicy.languageNames(input, I18n.labelLocale());
            String warning = unknown.isEmpty() ? "" : String.format(locale, I18n.get(S.TRANSLATE_INVALID_CODES), unknown);
            summary.setText(labels.isEmpty() ? warning : warning.isEmpty() ? labels : labels + "\n" + warning);
            summary.setVisibility(summary.length() == 0 ? View.GONE : View.VISIBLE);
        };
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                field.removeCallbacks(explain);
                field.postDelayed(explain, 240);
            }
        });
        explain.run();
        page.footer(I18n.get(S.TRANSLATE_EXCLUDE_INFO));
        return page.root;
    }

    /** The user's own filter: words and hashtags, authors, minimum likes and views. */
    private View filterPage() {
        Page page = new Page(I18n.get(S.CUSTOM_FILTER));
        page.section(I18n.get(S.FILTER_WORDS));
        textField(page.card(), Prefs.FILTER_WORDS, I18n.get(S.FILTER_WORDS_HINT));
        page.section(I18n.get(S.FILTER_AUTHORS));
        textField(page.card(), Prefs.FILTER_AUTHORS, I18n.get(S.FILTER_AUTHORS_HINT));
        page.section(I18n.get(S.FILTER_COUNTRIES_SECTION));
        TextView count = navigation(page.card(), I18n.get(S.FILTER_COUNTRIES), null, view -> push(countriesPage(), true));
        LinearLayout flags = new LinearLayout(this);
        flags.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout countryRow = (LinearLayout) count.getParent();
        countryRow.addView(flags, countryRow.indexOfChild(count), new LinearLayout.LayoutParams(-2, -2));
        Runnable sync = () -> showHiddenCountries(flags, count);
        sync.run();
        page.root.setTag(sync);
        page.footer(I18n.get(S.FILTER_COUNTRIES_FOOTER));
        page.section(I18n.get(S.FILTER_MIN));
        LinearLayout minimum = page.card();
        numberRow(minimum, I18n.get(S.FILTER_MIN_LIKES), Prefs.FILTER_MIN_LIKES);
        numberRow(minimum, I18n.get(S.FILTER_MIN_VIEWS), Prefs.FILTER_MIN_VIEWS);
        page.footer(I18n.get(S.FILTER_FOOTER));
        return page.root;
    }

    private EditText textField(LinearLayout card, String key, String hint) {
        return textField(card, key, hint, null);
    }

    private EditText textField(LinearLayout card, String key, String hint, Runnable afterSave) {
        EditText field = new EditText(this);
        field.setBackground(null);
        field.setText(Prefs.text(key));
        field.setHint(hint);
        field.setHintTextColor(palette.textSecondary);
        field.setTextColor(palette.textPrimary);
        field.setTextSize(16);
        field.setTypeface(Fonts.regular(this));
        field.setGravity(Gravity.TOP | Gravity.START);
        field.setMinLines(2);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setPadding(dp(16), dp(12), dp(16), dp(12));
        saveAfterTyping(field, () -> {
            Prefs.setText(key, field.getText().toString());
            if (afterSave != null) afterSave.run();
        });
        card.addView(field, new LinearLayout.LayoutParams(-1, -2));
        return field;
    }

    private void saveAfterTyping(EditText field, Runnable save) {
        Runnable writer = Safe.run("save settings field", save);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) { edits.changed(writer); }
        });
        field.setOnFocusChangeListener((view, focused) -> { if (!focused) edits.flush(); });
    }

    private void numberRow(LinearLayout card, String title, String key) {
        LinearLayout row = row(card);
        row.setBackground(null);
        texts(row, title, null);
        EditText field = new EditText(this);
        field.setBackground(rounded(palette.field, dp(10)));
        long value = Prefs.number(key);
        if (value > 0) field.setText(String.valueOf(value));
        field.setHint("0");
        field.setHintTextColor(palette.textSecondary);
        field.setTextColor(palette.textPrimary);
        field.setTextSize(16);
        field.setGravity(Gravity.CENTER);
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(10)});
        field.setPadding(dp(10), dp(6), dp(10), dp(6));
        field.setMinWidth(dp(96));
        saveAfterTyping(field, () -> {
            long parsed;
            try {
                parsed = field.length() == 0 ? 0 : Long.parseLong(field.getText().toString());
            } catch (NumberFormatException error) {
                parsed = 0;
            }
            Prefs.setNumber(key, parsed);
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMarginStart(dp(12));
        row.addView(field, params);
        row.setOnClickListener(Safe.click("settings", view -> field.requestFocus()));
    }

    private void buildRegion(Page page, LinearLayout card) {
        TextView regionValue = navigation(card, S.REGION, null,
                view -> push(regionPage(), true));
        View languageRow = toggle(card, S.REGION_LANGUAGE, S.REGION_LANGUAGE_DESC, Prefs.REGION_LANGUAGE);
        View ownRow = toggle(card, S.FEED_REGION_OWN, S.FEED_REGION_OWN_DESC, Prefs.FEED_REGION_OWN);
        TextView feedValue = navigation(card, S.FEED_REGION, null,
                view -> push(regionPage(S.FEED_REGION, Prefs.text(Prefs.FEED_REGION), false,
                        iso -> Prefs.setText(Prefs.FEED_REGION, iso)), true));
        View feedRow = (View) feedValue.getParent();
        page.footer(I18n.get(S.REGION_DESC));
        Runnable sync = () -> {
            updateCountry(regionValue, Prefs.region(), S.OFF);
            boolean spoofing = !Prefs.region().isEmpty();
            languageRow.setVisibility(spoofing ? View.VISIBLE : View.GONE);
            ownRow.setVisibility(spoofing ? View.VISIBLE : View.GONE);
            feedRow.setVisibility(spoofing && Prefs.on(Prefs.FEED_REGION_OWN) ? View.VISIBLE : View.GONE);
            updateCountry(feedValue, Prefs.feedRegion(), S.FEED_REGION_PICK);
            page.showInfo(spoofing);
        };
        sync.run();
        page.root.setTag(sync);
    }

    /** A quiet heading over the next card. */
    private void header(LinearLayout parent, String title) {
        TextView header = new TextView(this);
        header.setText(title);
        header.setTextColor(palette.textSecondary);
        header.setTextSize(13);
        header.setTypeface(Fonts.semibold(this));
        header.setPadding(dp(24), dp(16), dp(24), dp(8));
        if (Build.VERSION.SDK_INT >= 28) header.setAccessibilityHeading(true);
        parent.addView(header);
    }

    private LinearLayout card(LinearLayout parent) {
        return placeCard(parent, new LinearLayout(this));
    }

    private LinearLayout optionsCard(LinearLayout parent, Page page) {
        return placeCard(parent, new OptionsCard(page));
    }

    /** One drawing pass per group. No spacer views, including when a dependent option disappears. */
    @android.annotation.SuppressLint("ViewConstructor")
    private final class OptionsCard extends LinearLayout {
        final Page page;
        final android.graphics.Paint rule = new android.graphics.Paint();
        final int start = dp(44), end = dp(16);

        OptionsCard(Page owner) {
            super(ModSettingsActivity.this);
            page = owner;
            rule.setColor(palette.hairline);
            rule.setStrokeWidth(Math.max(1f, getResources().getDisplayMetrics().density * .65f));
            setWillNotDraw(false);
        }

        @Override protected void onDraw(android.graphics.Canvas canvas) {
            super.onDraw(canvas);
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            boolean first = true;
            for (int i = 0; i < getChildCount(); i++) {
                View row = getChildAt(i);
                if (row.getVisibility() != VISIBLE) continue;
                float y = row.getTop() + rule.getStrokeWidth() / 2f;
                if (!first) canvas.drawLine(rtl ? end : start, y, getWidth() - (rtl ? start : end), y, rule);
                first = false;
            }
        }
    }

    private LinearLayout placeCard(LinearLayout parent, LinearLayout card) {
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(rounded(palette.card, dp(9)));
        card.setClipToOutline(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        int sides = dp(8);
        params.setMargins(sides, 0, sides, 0);
        parent.addView(card, params);
        return card;
    }

    private View regionPage() {
        return regionPage(S.REGION, Prefs.region(), true, Prefs::setRegion);
    }

    /** The search box on top of a country or language list. */
    private EditText searchField(Page page) {
        LinearLayout searchBox = new LinearLayout(this);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setPadding(dp(12), 0, dp(12), 0);
        searchBox.setBackground(rounded(palette.field, dp(8)));
        ImageView glass = new ImageView(this);
        glass.setImageDrawable(new Glyph(Glyph.Kind.SEARCH, palette.textSecondary, dp(18)));
        searchBox.addView(glass, new LinearLayout.LayoutParams(dp(18), dp(18)));
        EditText search = new EditText(this);
        search.setBackground(null);
        search.setHint(I18n.get(S.SEARCH));
        search.setHintTextColor(palette.textSecondary);
        search.setTextColor(palette.textPrimary);
        search.setTextSize(16);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setPaddingRelative(dp(8), 0, 0, 0);
        searchBox.addView(search, new LinearLayout.LayoutParams(0, dp(40), 1));
        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(-1, dp(40));
        boxParams.setMargins(dp(16), dp(8), dp(16), dp(12));
        page.content.addView(searchBox, boxParams);
        return search;
    }

    /** The countries the own filter hides, as saved. */
    private static java.util.Set<String> hiddenCountries() {
        return new java.util.LinkedHashSet<>(FilterRules.countryCodes(Prefs.text(Prefs.FILTER_COUNTRIES)));
    }

    /** Cached for this settings activity only. No indexing at TikTok startup. */
    private java.util.concurrent.CompletableFuture<List<LocalizedChoice>> countryIndex, languageIndex;

    private View languagesPage() {
        edits.flush();
        return choicePicker(S.TRANSLATE_EXCLUDE, false, new java.util.LinkedHashSet<>(
                CommentTranslatePolicy.exclusions(Prefs.text(Prefs.TRANSLATE_EXCLUDE))), null);
    }

    private String feedLanguageSummary(String raw) {
        FeedLanguages selection = FeedLanguages.forSelection(raw, I18n.locale().getLanguage());
        if (selection.codes.isEmpty()) return I18n.get(S.FEED_LANGUAGE_AUTO);
        String first = selection.codes.iterator().next();
        String name = new Locale(first).getDisplayLanguage(I18n.labelLocale());
        if (name.isEmpty()) name = first;
        name = name.substring(0, 1).toUpperCase(I18n.labelLocale()) + name.substring(1);
        return selection.codes.size() == 1 ? name : String.format(locale, I18n.get(S.SPEED_SELECTED), selection.codes.size());
    }

    private View feedLanguagesPage() {
        return choicePicker(S.FEED_LANGUAGES, false, new java.util.LinkedHashSet<>(
                CommentTranslatePolicy.exclusions(Prefs.text(Prefs.FEED_LANGUAGES))), null);
    }

    private View countriesPage() {
        return choicePicker(S.FILTER_COUNTRIES, false, hiddenCountries(), null);
    }

    /** The first flags and the number of hidden countries, or "Off". */
    private void showHiddenCountries(LinearLayout flags, TextView count) {
        java.util.Set<String> chosen = hiddenCountries();
        count.setText(chosen.isEmpty() ? I18n.get(S.OFF) : String.valueOf(chosen.size()));
        flags.removeAllViews();
        int shown = 0;
        for (String iso : chosen) {
            String flag = RegionFlag.of(iso);
            if (flag == null) continue;
            ImageView view = new ImageView(this);
            view.setImageDrawable(new FlagDot(flag, dp(18)));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(dp(18), dp(18));
            if (shown > 0) params.setMarginStart(-dp(5));
            flags.addView(view, params);
            if (++shown == 3) break;
        }
    }

    private View regionPage(S title, String selected, boolean withOff, java.util.function.Consumer<String> select) {
        return choicePicker(title, withOff, java.util.Collections.singleton(selected), select);
    }

    /** Single select closes the page. The filter keeps its selection while searching and scrolling. */
    private View choicePicker(S title, boolean withOff, java.util.Set<String> chosen,
            java.util.function.Consumer<String> select) {
        boolean feed = title == S.FEED_LANGUAGES;
        boolean languages = feed || title == S.TRANSLATE_EXCLUDE;
        Page page = new Page(I18n.get(title));
        EditText search = searchField(page);
        android.widget.ListView list = new android.widget.ListView(this);
        list.setSelector(new ColorDrawable(0));
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        int edge = dp(8);
        list.setPadding(edge, 0, edge, 0);
        page.listBelow((View) search.getParent(), list, 12);
        ChoiceRows adapter = new ChoiceRows(chosen, withOff, languages, feed);
        list.setAdapter(adapter);
        if (languages && !feed) {
            // On return from manual editing, refresh check marks without replacing the search field.
            page.root.setTag((Runnable) () -> {
                if (pages.peek() != page.root) return;
                String raw = Prefs.text(Prefs.TRANSLATE_EXCLUDE);
                if (raw.equals(adapter.saved)) return;
                adapter.saved = raw;
                chosen.clear();
                chosen.addAll(CommentTranslatePolicy.exclusions(raw));
                if (adapter.all != null) {
                    adapter.all = LocalizedChoice.selectedFirst(adapter.source, chosen);
                    adapter.filter(search.getText().toString());
                }
            });
        }
        list.setOnItemClickListener((parent, view, position, id) -> Safe.run("settings picker", () -> {
            if (page.root != pages.peek() || !adapter.isEnabled(position)) return;
            if (feed && position < adapter.offset) {
                chosen.clear();
                Prefs.setText(Prefs.FEED_LANGUAGES, "");
                adapter.notifyDataSetChanged();
                return;
            }
            if (languages && position < adapter.offset) {
                hideKeyboard(search);
                push(excludePage(), true);
                return;
            }
            String iso = adapter.iso(position);
            if (select != null) {
                select.accept(iso);
                pop();
            } else {
                if (!chosen.remove(iso)) chosen.add(iso);
                if (feed) {
                    Prefs.setText(Prefs.FEED_LANGUAGES, TextUtils.join(",", chosen));
                } else if (languages) {
                    adapter.saved = CommentTranslatePolicy.withSelection(Prefs.text(Prefs.TRANSLATE_EXCLUDE),
                            iso, chosen.contains(iso));
                    Prefs.setText(Prefs.TRANSLATE_EXCLUDE, adapter.saved);
                } else {
                    Prefs.setText(Prefs.FILTER_COUNTRIES, TextUtils.join(",", chosen));
                }
                adapter.notifyDataSetChanged();
            }
        }).run());
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                adapter.filter(s.toString());
                list.setSelection(0);
            }
        });
        Locale language = I18n.labelLocale();
        if (languages && languageIndex == null) {
            languageIndex = java.util.concurrent.CompletableFuture.supplyAsync(() -> LocalizedChoice.languages(language));
        } else if (!languages && countryIndex == null) {
            countryIndex = java.util.concurrent.CompletableFuture.supplyAsync(() -> Regions.countries(language));
        }
        java.util.concurrent.CompletableFuture<List<LocalizedChoice>> index = languages ? languageIndex : countryIndex;
        index.whenComplete((items, error) -> root.post(Safe.run("picker names", () -> {
            if (error != null || lowRam) {
                if (languages && index == languageIndex) languageIndex = null;
                if (!languages && index == countryIndex) countryIndex = null;
            }
            if (isDestroyed() || isFinishing() || !pages.contains(page.root)) return;
            if (error != null) {
                RuntimeLog.log("picker names unavailable: " + error.getClass().getSimpleName());
                adapter.failed = true;
                adapter.source = java.util.Collections.emptyList();
            } else {
                adapter.source = items;
            }
            // Partition on entry only. Tapping a check must not move the row under the finger.
            adapter.all = LocalizedChoice.selectedFirst(adapter.source, chosen);
            adapter.filter(search.getText().toString());
        })));
        return page.root;
    }

    /** Android recycles the visible rows. Filtering never creates a view for every entry. */
    private final class ChoiceRows extends android.widget.BaseAdapter {
        private final java.util.Set<String> chosen;
        private final boolean withOff, languages, feed;
        private final String appLanguageLabel;
        private final List<LocalizedChoice> visible = new ArrayList<>();
        private List<LocalizedChoice> source, all;
        private String saved;
        private boolean failed;
        private int offset;

        ChoiceRows(java.util.Set<String> chosen, boolean withOff, boolean languages, boolean feed) {
            this.chosen = chosen;
            this.withOff = withOff;
            this.languages = languages;
            this.feed = feed;
            appLanguageLabel = feed ? I18n.get(S.FEED_LANGUAGE_AUTO) + " · " + feedLanguageSummary("") : null;
            if (languages) {
                if (!feed) saved = Prefs.text(Prefs.TRANSLATE_EXCLUDE);
                offset = 1;
            }
        }

        void filter(String query) {
            offset = (languages || !failed && withOff) && query.trim().isEmpty() ? 1 : 0;
            if (all != null) LocalizedChoice.filter(all, query, languages, visible);
            notifyDataSetChanged();
        }

        @Override public int getCount() {
            if (all == null) return offset;
            return failed ? offset + 1 : Math.max(1, offset + visible.size());
        }
        @Override public LocalizedChoice getItem(int position) {
            return position < offset || !isEnabled(position) ? null : visible.get(position - offset);
        }
        @Override public long getItemId(int position) { return position; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int position) { return position >= 0 && position < offset + visible.size(); }
        String iso(int position) { return position < offset ? "" : getItem(position).iso; }

        @Override public View getView(int position, View recycled, android.view.ViewGroup parent) {
            ChoiceLabel row = recycled == null ? new ChoiceLabel(languages) : (ChoiceLabel) recycled;
            boolean enabled = isEnabled(position);
            boolean manual = languages && !feed && position < offset;
            boolean automatic = feed && position < offset;
            LocalizedChoice item = getItem(position);
            S empty = !failed ? S.NOTHING_FOUND : languages ? S.LANGUAGES_FAILED : S.COUNTRIES_FAILED;
            row.setText(!enabled ? I18n.get(empty) : item != null ? item.label
                    : automatic ? appLanguageLabel : I18n.get(manual ? S.TRANSLATE_CODES : S.REGION_OFF));
            row.setTextColor(enabled ? palette.textPrimary : palette.textSecondary);
            row.setEnabled(enabled);
            row.setChecked(enabled && !manual && (automatic ? chosen.isEmpty() : chosen.contains(iso(position))));
            if (!languages && item != null) row.flag.setEmoji(RegionFlag.of(item.iso));
            row.setCompoundDrawablesRelativeWithIntrinsicBounds(!enabled || languages ? null
                    : item == null ? row.globe : row.flag, null, manual ? row.next : row.isChecked() ? row.check : null, null);
            listBackground(row, position == 0, position + 1 == getCount());
            return row;
        }
    }

    private final class ChoiceLabel extends android.widget.CheckedTextView {
        final FlagDot flag;
        final Glyph globe, next;
        final Glyph check = new Glyph(Glyph.Kind.CHECK, palette.accent, dp(22));

        ChoiceLabel(boolean languages) {
            super(ModSettingsActivity.this, null, 0);
            flag = languages ? null : new FlagDot("", dp(18));
            globe = languages ? null : new Glyph(Glyph.Kind.GLOBE, palette.textSecondary, dp(18));
            next = languages ? new Glyph(Glyph.Kind.CHEVRON, palette.chevron, dp(18)) : null;
            setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            setTextSize(16);
            setTypeface(Fonts.semibold(getContext()));
            setMinHeight(dp(52));
            setPaddingRelative(dp(16), dp(12), dp(16), dp(12));
            setCompoundDrawablePadding(dp(10));
        }
    }

    private void listBackground(TextView label, boolean first, boolean last) {
        int shape = (first ? 1 : 0) | (last ? 2 : 0);
        if (Integer.valueOf(shape).equals(label.getTag())) return;
        int corner = dp(8);
        float top = first ? corner : 0, bottom = last ? corner : 0;
        GradientDrawable fill = rounded(palette.card, 0);
        fill.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
        label.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), fill, null));
        label.setTag(shape);
    }

    /** Preset periods plus a custom number of days or hours. */
    private View agePage() {
        Page page = new Page(I18n.get(S.OLD_AGE));
        LinearLayout presets = page.card();
        int days = Prefs.oldVideoDays();
        int hours = Prefs.oldVideoHours();
        boolean custom = true;
        for (int preset : AGE_HOUR_PRESETS) {
            if (preset == hours) custom = false;
            choice(presets, ageUnit(preset, true), preset == hours,
                    () -> Prefs.setOldVideoHours(preset));
        }
        for (int index = 0; index < AGE_DAYS.length; index++) {
            int preset = AGE_DAYS[index];
            boolean chosen = hours == 0 && preset == days;
            if (chosen) custom = false;
            choice(presets, I18n.get(AGE_NAMES[index]), chosen, () -> Prefs.setOldVideoDays(preset));
        }

        page.section(I18n.get(S.AGE_CUSTOM));
        LinearLayout card = page.card();
        ageField(card, S.AGE_DAYS_HINT, custom && hours == 0 ? days : 0, Prefs::setOldVideoDays);
        ageField(card, S.AGE_HOURS_HINT, custom && hours > 0 ? hours : 0, Prefs::setOldVideoHours);
        return page.root;
    }

    private void ageField(LinearLayout card, S hint, int value, java.util.function.IntConsumer save) {
        LinearLayout row = row(card);
        row.setBackground(null);
        EditText field = new EditText(this);
        field.setBackground(null);
        field.setPadding(0, 0, 0, 0);
        field.setHint(I18n.get(hint));
        field.setHintTextColor(palette.textSecondary);
        field.setTextColor(palette.textPrimary);
        field.setTextSize(17);
        field.setTypeface(Fonts.semibold(this));
        field.setSingleLine(true);
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        field.setImeOptions(EditorInfo.IME_ACTION_DONE);
        if (value > 0) field.setText(String.valueOf(value));
        row.addView(field, new LinearLayout.LayoutParams(0, -2, 1));
        ImageView check = new ImageView(this);
        check.setImageDrawable(new Glyph(Glyph.Kind.CHECK, palette.accent, dp(22)));
        check.setVisibility(value > 0 ? View.VISIBLE : View.INVISIBLE);
        row.addView(check, new LinearLayout.LayoutParams(dp(22), dp(22)));
        row.setOnClickListener(Safe.click("settings", view -> field.requestFocus()));
        field.setOnEditorActionListener((view, action, event) -> {
            int number;
            try {
                number = Integer.parseInt(field.getText().toString().trim());
            } catch (NumberFormatException error) {
                number = 0;
            }
            if (number > 0) {
                save.accept(number);
                pop();
            }
            return true;
        });
    }

    // ---- watch recap -----------------------------------------------------------------------

    /** Today, the last seven days and everything since the first day, with the creators watched the most. */
    private View recapPage(WatchLog log) {
        Page page = new Page(I18n.get(S.RECAP));
        if (log.isEmpty()) {
            page.footer(I18n.get(S.RECAP_EMPTY));
            return page.root;
        }
        int today = WatchRecap.today();
        page.section(I18n.get(S.RECAP_TODAY));
        figures(page.card(), log.day(today));

        page.section(I18n.get(S.RECAP_WEEK));
        LinearLayout week = page.card();
        WatchLog.Sum days = log.sum(today - 6, today);
        figures(week, days);
        if (days.ms > 0) weekChart(week, log, today);

        List<WatchLog.Creator> top = log.top(5);
        if (!top.isEmpty()) {
            page.section(I18n.get(S.RECAP_CREATORS));
            LinearLayout creators = page.card();
            creators.setPadding(0, dp(6), 0, dp(10));
            for (WatchLog.Creator creator : top) creatorRow(creators, creator, top.get(0).ms);
        }

        page.section(String.format(locale, I18n.get(S.RECAP_SINCE), java.time.LocalDate.ofEpochDay(log.since()).format(
                java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM).withLocale(locale))));
        LinearLayout all = page.card();
        figures(all, log.total());
        LinearLayout clear = row(all);
        texts(clear, I18n.get(S.RECAP_CLEAR), null);
        clear.setOnClickListener(Safe.click("settings", view -> openSheet(clearRecapSheet())));
        return page.root;
    }

    private void openRecap() {
        View top = pages.peek();
        WatchRecap.read(log -> {
            if (!isFinishing() && pages.peek() == top) push(recapPage(log), true);
        });
    }

    private View clearRecapSheet() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        LinearLayout info = row(content);
        info.setClickable(false);
        info.setBackground(null);
        texts(info, I18n.get(S.RECAP), I18n.get(S.RECAP_CLEAR_TEXT));
        LinearLayout clear = row(content);
        texts(clear, I18n.get(S.RECAP_CLEAR), null);
        clear.setOnClickListener(Safe.click("settings", view -> {
            WatchRecap.clear();
            closeSheet();
            pop();
        }));
        LinearLayout cancel = row(content);
        texts(cancel, getString(android.R.string.cancel), null);
        cancel.setOnClickListener(Safe.click("settings", view -> closeSheet()));
        return content;
    }

    /** Time, videos and the way scrolled, side by side. */
    private void figures(LinearLayout card, WatchLog.Sum sum) {
        LinearLayout row = new LinearLayout(this);
        row.setPaddingRelative(dp(16), dp(14), dp(8), dp(14));
        figure(row, S.RECAP_TIME, WatchRecap.time(sum.ms));
        figure(row, S.RECAP_VIDEOS, String.format(locale, "%,d", sum.videos));
        figure(row, S.RECAP_SCROLLED, WatchRecap.distance(getResources().getDisplayMetrics(), sum.videos));
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private void figure(LinearLayout row, S name, String value) {
        LinearLayout figure = new LinearLayout(this);
        figure.setOrientation(LinearLayout.VERTICAL);
        TextView number = recapText(figure, value, 20, true);
        number.setMaxLines(1);
        // "12 Std. 34 Min." gets smaller rather than cut off.
        number.setAutoSizeTextTypeUniformWithConfiguration(11, 20, 1, TypedValue.COMPLEX_UNIT_SP);
        number.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(28)));
        recapText(figure, I18n.get(name), 13, false);
        figure.setContentDescription(I18n.get(name) + ": " + value);
        figure.setFocusable(true);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        params.setMarginEnd(dp(8));
        row.addView(figure, params);
    }

    private TextView recapText(LinearLayout parent, String value, float size, boolean strong) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTypeface(strong ? Fonts.semibold(this) : Fonts.regular(this));
        text.setTextColor(strong ? palette.textPrimary : palette.textSecondary);
        parent.addView(text, new LinearLayout.LayoutParams(-2, -2));
        return text;
    }

    /** The time watched on each of seven days. One bar is told in words, the longest at first; a tap picks another. */
    private void weekChart(LinearLayout card, WatchLog log, int today) {
        LinearLayout chart = new LinearLayout(this);
        chart.setOrientation(LinearLayout.VERTICAL);
        chart.setPadding(dp(16), dp(2), dp(16), dp(12));
        TextView words = recapText(chart, "", 14, false);
        LinearLayout bars = new LinearLayout(this);
        int longest = today;
        for (int day = today - 6; day <= today; day++) if (log.day(day).ms > log.day(longest).ms) longest = day;
        long most = log.day(longest).ms;
        java.time.format.DateTimeFormatter date = java.time.format.DateTimeFormatter.ofPattern(
                android.text.format.DateFormat.getBestDateTimePattern(locale, "EEEdMMM"), locale);
        List<Runnable> paint = new ArrayList<>();
        int[] chosen = {longest};
        for (int day = today - 6; day <= today; day++) {
            int own = day;
            long ms = log.day(day).ms;
            java.time.LocalDate when = java.time.LocalDate.ofEpochDay(day);
            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            View bar = new View(this);
            GradientDrawable fill = new GradientDrawable();
            float round = dp(4);
            fill.setCornerRadii(new float[]{round, round, round, round, 0, 0, 0, 0});
            bar.setBackground(fill);
            column.addView(bar, new LinearLayout.LayoutParams(dp(22), ms == 0 ? 0 : Math.max(dp(3), (int) (dp(84) * ms / most))));
            View base = new View(this);
            base.setBackgroundColor(palette.pressed);
            column.addView(base, new LinearLayout.LayoutParams(-1, Math.max(1, dp(0.75f))));
            TextView weekday = recapText(column, when.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, locale), 12, false);
            weekday.setPadding(0, dp(4), 0, 0);
            String told = when.format(date) + " · " + WatchRecap.time(ms);
            column.setContentDescription(told);
            paint.add(() -> {
                boolean on = chosen[0] == own;
                fill.setColor(on ? palette.accent : palette.textTertiary);
                weekday.setTextColor(on ? palette.textPrimary : palette.textSecondary);
                column.setSelected(on);
                if (on) words.setText(told);
            });
            column.setOnClickListener(Safe.click("settings", view -> {
                chosen[0] = own;
                for (Runnable each : paint) each.run();
            }));
            bars.addView(column, new LinearLayout.LayoutParams(0, dp(116), 1));
        }
        for (Runnable each : paint) each.run();
        chart.addView(bars, new LinearLayout.LayoutParams(-1, -2));
        card.addView(chart, new LinearLayout.LayoutParams(-1, -2));
    }

    /** A creator with the time spent on them, as a bar against the one watched the most. */
    private void creatorRow(LinearLayout card, WatchLog.Creator creator, long most) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(16), dp(8), dp(16), dp(6));
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = recapText(line, creator.name, 15, true);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
        String time = WatchRecap.time(creator.ms);
        ((LinearLayout.LayoutParams) recapText(line, time, 14, false).getLayoutParams()).setMarginStart(dp(12));
        row.addView(line, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout track = new LinearLayout(this);
        View bar = new View(this);
        bar.setBackground(rounded(palette.accent, dp(2)));
        float share = Math.max(0.01f, creator.ms / (float) most);
        track.addView(bar, new LinearLayout.LayoutParams(0, dp(4), share));
        track.addView(new View(this), new LinearLayout.LayoutParams(0, dp(4), 1 - share));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(6);
        row.addView(track, params);
        row.setContentDescription(creator.name + ": " + time);
        row.setFocusable(true);
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private android.icu.text.MeasureFormat ageFormat;

    /** ICU supplies the correct singular, dual and plural forms, including custom values. */
    private String ageUnit(int value, boolean hours) {
        if (ageFormat == null) {
            ageFormat = android.icu.text.MeasureFormat.getInstance(
                    I18n.labelLocale(), android.icu.text.MeasureFormat.FormatWidth.WIDE);
        }
        return ageFormat.formatMeasures(new android.icu.util.Measure(value,
                hours ? android.icu.util.MeasureUnit.HOUR : android.icu.util.MeasureUnit.DAY));
    }

    private String ageLabel() {
        int hours = Prefs.oldVideoHours();
        if (hours > 0) return ageUnit(hours, true);
        int days = Prefs.oldVideoDays();
        for (int index = 0; index < AGE_DAYS.length; index++) {
            if (AGE_DAYS[index] == days) return I18n.get(AGE_NAMES[index]);
        }
        return ageUnit(days, false);
    }

    /** Keep flags out of the label itself. TalkBack reads a country name, and a long name wraps. */
    private void updateCountry(TextView value, String iso, S empty) {
        if (value == null || iso.equals(value.getTag())) return;
        Regions.Region region = Regions.find(iso);
        value.setTag(iso);
        value.setCompoundDrawablePadding(dp(6));
        value.setMaxLines(3);
        value.setText(region == null ? I18n.get(empty) : region.name(I18n.labelLocale()));
        value.setCompoundDrawablesRelative(region == null ? null : new FlagDot(RegionFlag.of(iso), dp(18)),
                null, null, null);
    }

    // ---- rows ------------------------------------------------------------------------------

    private View toggle(LinearLayout card, S title, S description, String key) {
        LinearLayout row = row(card);
        row.setTag(title);
        Page page = card instanceof OptionsCard ? ((OptionsCard) card).page : null;
        S name = page == null ? title : SettingStyle.title(title);
        S hint = page == null ? description : SettingStyle.hint(title, description);
        String full = description == null ? null : I18n.get(description);
        if (page != null) optionIcon(row, title, hint != null);
        LinearLayout labels = texts(row, I18n.get(name), full);
        if (java.util.Arrays.asList(BETA_KEYS).contains(key)) chip(labels, I18n.get(S.BETA_LABEL), false);
        if (page != null && full != null) {
            TextView subtitle = (TextView) labels.getChildAt(1);
            String compact = hint == null ? null : I18n.get(hint);
            if (!TextUtils.equals(compact, full)) {
                page.detail(show -> {
                    subtitle.setText(show ? full : compact);
                    subtitle.setVisibility(show || compact != null ? View.VISIBLE : View.GONE);
                    if (compact == null) {
                        LinearLayout.LayoutParams icon = (LinearLayout.LayoutParams) row.getChildAt(0).getLayoutParams();
                        icon.gravity = show ? Gravity.TOP : Gravity.CENTER_VERTICAL;
                        icon.topMargin = show ? dp(1) : 0;
                    }
                });
            }
        }
        Toggle toggle = new Toggle(this, palette);
        toggle.setChecked(Prefs.on(key), false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMarginStart(dp(10));
        row.addView(toggle, params);
        String spoken = I18n.get(title);
        if (full != null) spoken = spokenSentence(spoken, full);
        if (java.util.Arrays.asList(Prefs.RESTART_KEYS).contains(key)) {
            spoken = spokenSentence(spoken, I18n.get(S.RESTART_HINT));
        }
        row.setContentDescription(spoken);
        labels.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        toggle.bind(row);
        row.setOnClickListener(Safe.click("settings", view -> {
            boolean value = !toggle.checked();
            toggle.setChecked(value, true);
            Prefs.set(key, value);
        }));
        return row;
    }

    static String spokenSentence(String first, String next) {
        if (first.isEmpty()) return next;
        if (next.isEmpty()) return first;
        char last = first.charAt(first.length() - 1);
        return first + (".!?…。！？؟".indexOf(last) >= 0 ? " " : ". ") + next;
    }

    private TextView navigation(LinearLayout card, S title, String value, View.OnClickListener click) {
        LinearLayout row = row(card);
        row.setTag(title);
        boolean styled = card instanceof OptionsCard;
        if (styled) {
            if (title == S.FEED_LANGUAGES) row.setPaddingRelative(dp(44), row.getPaddingTop(), row.getPaddingEnd(), row.getPaddingBottom());
            else optionIcon(row, title, false);
        }
        texts(row, I18n.get(styled ? SettingStyle.title(title) : title), null);
        return navigationEnd(row, value, click);
    }

    private TextView navigation(LinearLayout card, String title, String value, View.OnClickListener click) {
        LinearLayout row = row(card);
        texts(row, title, null);
        return navigationEnd(row, value, click);
    }

    private TextView navigationEnd(LinearLayout row, String value, View.OnClickListener click) {
        TextView end = new TextView(this);
        end.setTextColor(palette.textSecondary);
        end.setTextSize(15);
        end.setTypeface(Fonts.regular(this));
        end.setMaxLines(2);
        end.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        end.setEllipsize(TextUtils.TruncateAt.END);
        end.setMaxWidth(Math.min(dp(154), getResources().getDisplayMetrics().widthPixels / 3));
        if (value != null) end.setText(value);
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(-2, -2);
        valueParams.setMarginStart(dp(8));
        row.addView(end, valueParams);
        if (click != null) {
            ImageView chevron = new ImageView(this);
            int side = dp(18);
            chevron.setImageDrawable(new Glyph(Glyph.Kind.CHEVRON, palette.chevron, side));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(side, side);
            params.setMarginStart(dp(4));
            row.addView(chevron, params);
            row.setOnClickListener(Safe.click("settings", click));
        } else {
            row.setClickable(false);
            row.setBackground(null);
        }
        return end;
    }

    private void optionIcon(LinearLayout row, S title, boolean alignTitle) {
        int side = dp(20);
        String name = SettingStyle.icon(title);
        ImageView icon = name == null ? null : HostIcons.create(this, name, side, palette.icon);
        if (icon == null) {
            icon = new ImageView(this);
            icon.setImageDrawable(Glyph.category(SettingStyle.fallback(title), palette.icon, side));
            icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(side, side);
        params.setMarginEnd(dp(8));
        if (alignTitle) {
            params.gravity = Gravity.TOP;
            params.topMargin = dp(1);
        }
        row.addView(icon, 0, params);
    }

    private View choice(LinearLayout card, String title, boolean selected, Runnable select) {
        LinearLayout row = row(card);
        row.setMinimumHeight(dp(52));
        texts(row, title, null);
        ImageView check = new ImageView(this);
        check.setImageDrawable(new Glyph(Glyph.Kind.CHECK, palette.accent, dp(22)));
        check.setVisibility(selected ? View.VISIBLE : View.INVISIBLE);
        row.addView(check, new LinearLayout.LayoutParams(dp(22), dp(22)));
        row.setSelected(selected);
        row.setOnClickListener(Safe.click("settings", view -> {
            select.run();
            hideKeyboard(view);
            pop();
        }));
        return row;
    }

    private LinearLayout row(LinearLayout card) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(card instanceof OptionsCard ? 56 : 53));
        row.setPaddingRelative(dp(16), dp(12), dp(16), dp(12));
        row.setClipToPadding(false);
        // The card clips the press wash to its rounded corners.
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), null,
                new ColorDrawable(0xFFFFFFFF)));
        row.setClickable(true);
        row.setFocusable(true);
        card.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    /** An option of the row above it: indented under its parent's title, nothing more. */
    private void subOption(View row) {
        row.setPaddingRelative(dp(34), row.getPaddingTop(), row.getPaddingEnd(), row.getPaddingBottom());
    }

    /** Settings still being tested on real accounts; they carry a "Beta" mark. */
    private static final String[] BETA_KEYS = {Prefs.NO_LOGIN_WALL, Prefs.BLOCK_LOCATION, Prefs.HIDE_VPN, Prefs.SPOOF_ANDROID_ID,
            Prefs.UNMUTE, Prefs.SELF_REPOST, Prefs.HD_UPLOAD, Prefs.GHOST_ONLINE, Prefs.GHOST_READ,
            Prefs.COMMENT_PHOTOS, Prefs.NO_HASHTAG_LIMIT, Prefs.CAMERA_EXTRAS, Prefs.HIDE_ROOT, Prefs.PIP_FEED,
            Prefs.PREFER_H264, Prefs.PHOTO_BEST, Prefs.NO_MOTION_SENSORS, Prefs.NO_TIKTOK_ANALYTICS, Prefs.UPLOAD_ORIGINAL,
            Prefs.FEED_REGION_OWN, Prefs.KEEP_UNSENT, Prefs.ACCOUNT_DATE, Prefs.LIVE_RECORD, Prefs.COMMENT_NO_LIMIT, Prefs.CLASSIC_EMOJI, Prefs.OFFLINE_MORE};

    /**
     * A small mark after a row's title: an outlined "Beta" for settings under test, a plain
     * restart glyph for those that apply after TikTok restarts. Both stay in the text colors.
     */
    private void chip(LinearLayout texts, String label, boolean warm) {
        View first = texts.getChildAt(0);
        LinearLayout line;
        if (first instanceof LinearLayout) {
            line = (LinearLayout) first;
        } else {
            texts.removeView(first);
            line = new LinearLayout(this);
            line.setGravity(Gravity.CENTER_VERTICAL);
            // Wrap-content line with a weighted title: the chip sits right after a short title,
            // and a long title gives up width (and wraps) instead of pushing the chip out.
            line.addView(first, new LinearLayout.LayoutParams(-2, -2, 1));
            texts.addView(line, 0, new LinearLayout.LayoutParams(-2, -2));
        }
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTextSize(warm ? 13 : 10.5f);
        chip.setTypeface(Fonts.regular(this));
        chip.setTextColor(warm ? palette.textTertiary : palette.textSecondary);
        if (!warm) {
            GradientDrawable outline = rounded(0, dp(9));
            outline.setStroke(Math.max(1, dp(0.75f)), palette.textTertiary);
            chip.setBackground(outline);
            chip.setPadding(dp(6), 0, dp(6), dp(1));
        }
        chip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.setMarginStart(dp(8));
        line.addView(chip, params);
    }

    private LinearLayout texts(LinearLayout row, String title, String description) {
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextColor(palette.textPrimary);
        titleView.setTextSize(16);
        titleView.setTypeface(Fonts.semibold(this));
        texts.addView(titleView);
        if (description != null) {
            TextView descriptionView = new TextView(this);
            descriptionView.setText(description);
            descriptionView.setTextColor(palette.textSecondary);
            descriptionView.setTextSize(13.5f);
            descriptionView.setLineSpacing(0, 1.02f);
            descriptionView.setTypeface(Fonts.regular(this));
            descriptionView.setPadding(0, dp(2), 0, 0);
            texts.addView(descriptionView);
        }
        texts.setContentDescription(description == null ? title : title + ". " + description);
        row.addView(texts, new LinearLayout.LayoutParams(0, -2, 1));
        return texts;
    }

    // ---- restart ---------------------------------------------------------------------------

    private View restartBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout inner = new LinearLayout(this);
        inner.setGravity(Gravity.CENTER_VERTICAL);
        inner.setPadding(dp(16), dp(8), dp(8), dp(8));
        // Inverted: the one solid shape on a page of plain text, so it is seen without a color.
        inner.setBackground(rounded(palette.textPrimary, dp(12)));
        TextView hint = new TextView(this);
        hint.setText(I18n.get(S.RESTART_HINT));
        hint.setTextColor(blend(palette.background, palette.textPrimary, 0.35f));
        hint.setTextSize(13.5f);
        hint.setTypeface(Fonts.regular(this));
        inner.addView(hint, new LinearLayout.LayoutParams(0, -2, 1));
        TextView button = new TextView(this);
        button.setText(I18n.get(S.RESTART));
        button.setTextColor(palette.background);
        button.setTextSize(15);
        button.setTypeface(Fonts.semibold(this));
        button.setGravity(Gravity.CENTER);
        button.setPadding(dp(14), 0, dp(14), 0);
        button.setMinHeight(dp(40));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.dark ? 0x22000000 : 0x33FFFFFF), null,
                rounded(0xFFFFFFFF, dp(10))));
        button.setOnClickListener(Safe.click("settings", view -> AppRestart.restart(this)));
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(-2, dp(40));
        buttonParams.setMarginStart(dp(12));
        inner.addView(button, buttonParams);
        bar.addView(inner, new LinearLayout.LayoutParams(-1, -2));
        bar.setVisibility(View.GONE);
        return bar;
    }

    private void onPrefsChanged() {
        runOnUiThread(() -> {
            updateRestartBar(true);
            for (View page : pages) {
                if (page.getTag() instanceof Runnable) ((Runnable) page.getTag()).run();
            }
        });
    }

    private void updateRestartBar(boolean animate) {
        boolean show = Prefs.restartPending();
        // The current alpha can still be zero one frame after a request to show.
        if (show == reserveRestartSpace) return;
        reserveRestartSpace = show;
        restartBar.animate().cancel();
        for (View page : pages) applyInsets(page);
        if (!show) {
            // Leaves the way it came, faster than it arrived.
            if (animate && motion()) {
                restartBar.animate().alpha(0f).translationY(dp(12)).setDuration(150).setInterpolator(PRESS)
                        .withEndAction(() -> {
                            if (!reserveRestartSpace) restartBar.setVisibility(View.GONE);
                        }).start();
            } else {
                restartBar.setVisibility(View.GONE);
            }
            return;
        }
        restartBar.setVisibility(View.VISIBLE);
        restartBar.setAlpha(1f);
        restartBar.setTranslationY(0);
        if (animate && motion()) {
            restartBar.setAlpha(0f);
            restartBar.setTranslationY(dp(12));
            restartBar.animate().alpha(1f).translationY(0).setDuration(220).setInterpolator(EASE).start();
        }
    }

    // ---- helpers ---------------------------------------------------------------------------

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        return drawable;
    }

    private void hideKeyboard(View view) {
        android.view.inputmethod.InputMethodManager manager = getSystemService(android.view.inputmethod.InputMethodManager.class);
        if (manager != null) manager.hideSoftInputFromWindow(view.getWindowToken(), 0);
    }

    int dp(float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }

    /** A scrolling page with TikTok's collapsing large title and a toolbar. */
    private final class Page {
        final FrameLayout root = new FrameLayout(ModSettingsActivity.this);
        final LinearLayout content = new LinearLayout(ModSettingsActivity.this);
        private final ScrollView scroll = new ScrollView(ModSettingsActivity.this);
        private final FrameLayout toolbar = new FrameLayout(ModSettingsActivity.this);
        private final TextView small = new TextView(ModSettingsActivity.this);
        private Runnable onInsetsChanged;
        private final List<java.util.function.Consumer<Boolean>> descriptions = new ArrayList<>();
        private ImageView info;
        private boolean expanded;

        Page(String title) {
            this.root.setBackgroundColor(palette.background);
            this.root.setClickable(true);
            content.setOrientation(LinearLayout.VERTICAL);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.setOverScrollMode(View.OVER_SCROLL_IF_CONTENT_SCROLLS);
            scroll.setClipToPadding(false);
            scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
            this.root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

            // The navigation bar fills in as content scrolls underneath it.
            ColorDrawable toolbarFill = new ColorDrawable(palette.background);
            toolbarFill.setAlpha(0);
            toolbar.setBackground(toolbarFill);
            ImageView back = new ImageView(ModSettingsActivity.this);
            back.setImageDrawable(new Glyph(Glyph.Kind.BACK, palette.textPrimary, dp(24)));
            back.setScaleType(ImageView.ScaleType.CENTER);
            back.setContentDescription(I18n.get(S.BACK));
            back.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), null, null));
            back.setOnClickListener(Safe.click("settings", view -> {
                if (canNavigateBack()) pop();
                else finish();
            }));
            FrameLayout.LayoutParams backParams = new FrameLayout.LayoutParams(dp(48), dp(48),
                    Gravity.START | Gravity.CENTER_VERTICAL);
            backParams.setMarginStart(dp(4));
            toolbar.addView(back, backParams);
            small.setText(title);
            small.setTextColor(palette.textPrimary);
            small.setTextSize(17);
            small.setTypeface(Fonts.bold(ModSettingsActivity.this));
            small.setMaxLines(3);
            small.setPadding(0, dp(4), 0, dp(4));
            small.setEllipsize(TextUtils.TruncateAt.END);
            small.setGravity(Gravity.CENTER);
            int toolbarHeight = dp(52);
            small.setMinHeight(toolbarHeight);
            FrameLayout.LayoutParams smallParams = new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM);
            smallParams.setMarginStart(dp(52));
            int endMargin = dp(52);
            if (title.indexOf(' ') < 0) {
                // A long word can use the empty side of the toolbar before it has to wrap.
                int textWidth = (int) Math.ceil(small.getPaint().measureText(title));
                int spare = getResources().getDisplayMetrics().widthPixels - smallParams.getMarginStart() - textWidth;
                endMargin = Math.max(dp(16), Math.min(endMargin, spare));
            }
            smallParams.setMarginEnd(endMargin);
            toolbar.addView(small, smallParams);
            this.root.addView(toolbar, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));

            View large = null;
            if (Build.VERSION.SDK_INT >= 28) small.setAccessibilityHeading(true);
            if (title.equals(I18n.get(S.MOD_SETTINGS))) {
                TextView heading = new TextView(ModSettingsActivity.this);
                heading.setText(title);
                heading.setTextColor(palette.textPrimary);
                heading.setTextSize(28);
                // Large type reads looser than it is; a slightly negative tracking tightens it.
                heading.setTypeface(Fonts.bold(ModSettingsActivity.this));
                int titleSide = dp(24);
                heading.setPadding(titleSide, dp(8), titleSide, dp(14));
                if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
                content.addView(heading);
                large = heading;
                small.setAlpha(0f);
            }
            View largeTitle = large;
            scroll.setOnScrollChangeListener((view, x, y, oldX, oldY) -> {
                toolbarFill.setAlpha(Math.round(255 * clamp(y / (float) dp(20))));
                if (largeTitle == null) return;
                float fade = Math.max(0f, Math.min(1f, (y - largeTitle.getHeight() * 0.5f) / (largeTitle.getHeight() * 0.4f)));
                small.setAlpha(fade);
            });
            this.root.setTag(R_ID_CONTENT, content);
            // A translated heading or a larger system font may need two or three lines.
            // Remeasure only when the title's actual height changes, never on every scroll.
            small.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
                if (Math.max(toolbarHeight, b - t) != Math.max(toolbarHeight, ob - ot)) applyInsets(this.root);
            });
            this.root.setTag(R_ID_INSETS, (Insettable) (top, bottom) -> {
                toolbar.setPadding(0, top, 0, 0);
                int height = Math.max(toolbarHeight, small.getHeight());
                int extra = title.equals(I18n.get(S.MOD_SETTINGS)) ? 0 : dp(8);
                int footer = !reserveRestartSpace ? dp(24) : dp(96);
                scroll.setPadding(0, top + height + extra, 0, bottom + footer);
                if (onInsetsChanged != null) onInsetsChanged.run();
            });
        }

        void detail(java.util.function.Consumer<Boolean> binding) {
            if (info == null) {
                info = new ImageView(ModSettingsActivity.this);
                info.setScaleType(ImageView.ScaleType.CENTER);
                info.setFocusable(true);
                info.setBackground(new RippleDrawable(ColorStateList.valueOf(palette.pressed), null, null));
                info.setOnClickListener(Safe.click("setting details", v -> toggleDetails()));
                FrameLayout.LayoutParams action = new FrameLayout.LayoutParams(dp(48), dp(48),
                        Gravity.END | Gravity.CENTER_VERTICAL);
                action.setMarginEnd(dp(4));
                // The long-word exception is only safe on pages without a trailing action.
                ((FrameLayout.LayoutParams) small.getLayoutParams()).setMarginEnd(dp(52));
                CharSequence title = small.getText();
                if (TextUtils.indexOf(title, ' ') < 0) {
                    float room = getResources().getDisplayMetrics().widthPixels - dp(104) - 2;
                    float measured = small.getPaint().measureText(title.toString());
                    // Avoid an orphan letter next to the info button. At larger font scales
                    // keep the user's size and let the toolbar grow instead of truncating it.
                    if (measured > room && room >= measured * .90f) {
                        small.setTextSize(TypedValue.COMPLEX_UNIT_PX, small.getTextSize() * room / measured);
                    }
                }
                toolbar.addView(info, action);
                paintInfo();
            }
            descriptions.add(binding);
            binding.accept(expanded);
        }

        private void paintInfo() {
            info.setContentDescription(I18n.get(expanded ? S.HIDE_HINTS : S.SHOW_HINTS));
            info.setSelected(expanded);
            info.setImageDrawable(new Glyph(expanded ? Glyph.Kind.INFO_FILLED : Glyph.Kind.INFO,
                    palette.textPrimary, dp(23)));
        }

        void showInfo(boolean show) {
            if (info != null) info.setVisibility(show ? View.VISIBLE : View.GONE);
        }

        /** Keep the first visible setting in place when the preceding hints change height. */
        private void toggleDetails() {
            if (pages.peek() != root || sheet != null) return;
            int y = scroll.getScrollY();
            View anchor = null;
            for (int i = 0; y > 0 && i < content.getChildCount() && anchor == null; i++) {
                View group = content.getChildAt(i);
                if (!(group instanceof OptionsCard) || group.getBottom() <= y) continue;
                OptionsCard rows = (OptionsCard) group;
                for (int n = 0; n < rows.getChildCount(); n++) {
                    View row = rows.getChildAt(n);
                    if (row.getVisibility() == View.VISIBLE && group.getTop() + row.getBottom() > y) {
                        anchor = row;
                        break;
                    }
                }
            }
            if (anchor != null) {
                View first = anchor;
                View parent = (View) first.getParent();
                int offset = Math.max(0, y - parent.getTop() - first.getTop());
                content.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                    @Override public void onLayoutChange(View view, int l, int t, int r, int b,
                            int oldL, int oldT, int oldR, int oldB) {
                        view.removeOnLayoutChangeListener(this);
                        if (pages.peek() == root && first.isShown()) scroll.scrollTo(0,
                                parent.getTop() + first.getTop() + Math.min(offset, first.getHeight() / 2));
                    }
                });
            }
            expanded = !expanded;
            paintInfo();
            for (java.util.function.Consumer<Boolean> binding : descriptions) binding.accept(expanded);
        }

        /** Keep the search box fixed while the adapter manages its own scrolling and keyboard insets. */
        void listBelow(View header, android.widget.ListView list, int gap) {
            root.addView(list, 1, new FrameLayout.LayoutParams(-1, -1));
            onInsetsChanged = () -> {
                FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) list.getLayoutParams();
                int top = scroll.getPaddingTop() + header.getBottom() + dp(gap);
                int bottom = scroll.getPaddingBottom();
                if (params.topMargin == top && params.bottomMargin == bottom) return;
                params.topMargin = top;
                params.bottomMargin = bottom;
                list.setLayoutParams(params);
            };
            header.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> onInsetsChanged.run());
            if (header.isLaidOut()) onInsetsChanged.run();
        }

        void section(String title) { header(content, title); }

        LinearLayout card() { return ModSettingsActivity.this.card(content); }

        LinearLayout options() { return optionsCard(content, this); }

        void footer(String text) {
            TextView footer = new TextView(ModSettingsActivity.this);
            footer.setText(text);
            footer.setTextColor(palette.textTertiary);
            footer.setTextSize(13);
            footer.setTypeface(Fonts.regular(ModSettingsActivity.this));
            footer.setPadding(dp(24), dp(8), dp(24), 0);
            content.addView(footer);
        }
    }
}
