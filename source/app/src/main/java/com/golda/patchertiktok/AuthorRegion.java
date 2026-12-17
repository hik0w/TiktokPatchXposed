package com.golda.patchertiktok;

import android.app.Activity;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Shows the creator's country as a flag after the post date ("· 5 d 🇩🇪"), or after the author's
 * name where TikTok shows no date: the author's region,
 * or the video's when the author has none. The flag is set when the video on screen renders its
 * first frame and stays pinned: if TikTok rewrites the date, the flag comes back. On a profile, the account name gets the flag of that user's region while the name
 * shown is that user's.
 */
final class AuthorRegion {
    private static final String PANEL = "com.ss.android.ugc.aweme.feed.panel.BaseListFragmentPanel";
    private static final String DATE_LABEL = "tv_post_time";
    private static final String USER = "com.ss.android.ugc.aweme.profile.model.User";
    private static final String PROFILE_MODEL = "com.ss.android.ugc.profile.platform.base.viewmodel.ProfilePlatformViewModel";
    private static final String ACCOUNT_NAME = "com.ss.android.ugc.profile.platform.business.header.business.info.business.userinfo.base.AccountNameInfoComponent";
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());

    private static java.lang.ref.WeakReference<Object> profileUser = new java.lang.ref.WeakReference<>(null);
    private static java.lang.ref.WeakReference<TextView> accountName = new java.lang.ref.WeakReference<>(null);

    private static final String PAGER = "com.ss.android.ugc.aweme.common.widget.VerticalViewPager";
    private static final String FLAG = "com.golda.patchertiktok.flag";
    private static final String OWNER = "com.golda.patchertiktok.flagOwner";
    private static final String WATCHED = "com.golda.patchertiktok.flagWatched";
    private static final String WRITTEN = "com.golda.patchertiktok.flagWritten";
    private static Method currentAweme;
    private static Method pager;
    private static int dateId;

    private AuthorRegion() { }

    static void install(ClassLoader loader) {
        // Profiles first: they also carry the account date, which does not need the feed panel.
        installProfile(loader);
        Class<?> panel = Hooks.findClass(PANEL, loader);
        if (panel == null || (currentAweme = RenderedAdSkip.currentAweme(panel)) == null) {
            RuntimeLog.log("author region unavailable: feed panel not found");
            return;
        }
        currentAweme.setAccessible(true);
        for (Method method : Reflect.methods(panel)) {
            if (method.getParameterCount() == 0 && PAGER.equals(method.getReturnType().getName())) {
                method.setAccessible(true);
                pager = method;
            }
        }
        int hooks = 0;
        for (Method method : Reflect.methods(panel)) {
            if (!"onRenderFirstFrame".equals(method.getName()) || method.getReturnType() != void.class) continue;
            Hooks.hook(method, new Hooks.Hook() {
                @Override protected void after(Hooks.Call param) {
                    if (Prefs.on(Prefs.AUTHOR_REGION) || Prefs.on(Prefs.EXACT_TIME) || Prefs.on(Prefs.VIDEO_INFO))
                        show(param.thisObject);
                }
            });
            hooks++;
        }
        if (pager == null || hooks == 0) RuntimeLog.log("author region unavailable: feed binding not found");
        RuntimeLog.log("author region: hooks=" + hooks);
    }

    private static boolean profileWanted() {
        return Prefs.on(Prefs.AUTHOR_REGION) || Prefs.on(Prefs.ACCOUNT_DATE) || Prefs.on(Prefs.COPY_PROFILE);
    }

    private static int id(View view) {
        if (dateId == 0) {
            dateId = view.getResources().getIdentifier(DATE_LABEL, "id", view.getContext().getPackageName());
            if (dateId == 0) dateId = -1;
        }
        return dateId;
    }

    /**
     * Puts {@code flag} at the end of the label. TikTok reuses labels for other videos and users, so
     * when it writes new text the flag is dropped, unless the name still matches {@code owner}
     * exactly: then the flag belongs to that text and comes back. A null flag removes ours.
     */
    private static void pin(TextView label, String flag, String owner) {
        Hooks.setExtra(label, FLAG, flag);
        Hooks.setExtra(label, OWNER, owner);
        if (Hooks.getExtra(label, WATCHED) == null) {
            Hooks.setExtra(label, WATCHED, Boolean.TRUE);
            label.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) { }

                @Override public void onTextChanged(CharSequence text, int start, int before, int count) { }

                @Override public void afterTextChanged(android.text.Editable text) {
                    try {
                        guardedAfterTextChanged(text);
                    } catch (Throwable error) {
                        Safe.log("author region", error);
                    }
                }

                private void guardedAfterTextChanged(android.text.Editable text) {
                    // Our own write is not news.
                    if (label.getText().toString().equals(Hooks.getExtra(label, WRITTEN))) return;
                    if (Hooks.getExtra(label, OWNER) == null) {
                        // A new 48.x date bind may already contain the new post's flag. Preserve
                        // that suffix only on the date label. Never restore the previous one.
                        String value = text.toString();
                        int at = label.getId() == dateId ? RegionFlag.at(value) : -1;
                        Hooks.setExtra(label, FLAG, at < 0 ? null : value.substring(at));
                    }
                    label.post(Safe.run("author region", () -> refresh(label)));
                }
            });
        }
        refresh(label);
    }

    // Profiles can end in a real flag chosen by the author. Only trim our own marked text.
    private static int originalEnd(CharSequence text, boolean profile) {
        if (profile) return FeedAuthorLabel.originalEnd(text);
        // Inline date binds in TikTok 48 carry a plain-text flag from ExactTime.
        int at = RegionFlag.at(text.toString());
        return at < 0 ? text.length() : at - 1;
    }

    private static void refresh(TextView label) {
        Object flag = Hooks.getExtra(label, FLAG);
        Object owner = Hooks.getExtra(label, OWNER);
        CharSequence text = label.getText();
        if (text == null) return;
        int end = originalEnd(text, owner != null);
        boolean matches = owner == null || FeedAuthorLabel.matches(text, 0, end, (String) owner);
        boolean wanted = matches && flag instanceof String && end > 0 && Prefs.on(Prefs.AUTHOR_REGION);
        if (!wanted) RegionCard.clear(label);
        if (end == text.length() && !wanted) return;
        String suffix = wanted ? " " + flag : "";
        if (end + suffix.length() == text.length()
                && android.text.TextUtils.regionMatches(text, end, suffix, 0, suffix.length())) return;
        android.text.SpannableStringBuilder result = FeedAuthorLabel.withSuffix(text, end, suffix);
        Hooks.setExtra(label, WRITTEN, result.toString());
        label.setText(result);
    }

    private static void installProfile(ClassLoader loader) {
        Class<?> user = Hooks.findClass(USER, loader);
        Class<?> model = Hooks.findClass(PROFILE_MODEL, loader);
        Class<?> component = Hooks.findClass(ACCOUNT_NAME, loader);
        Method label = null;
        if (component != null) {
            for (Method method : Reflect.methods(component)) {
                if (method.getParameterCount() == 0 && TextView.class.isAssignableFrom(method.getReturnType())) {
                    if (label != null) {
                        label = null;
                        break;
                    }
                    label = method;
                }
            }
        }
        if (user == null || model == null || label == null) {
            RuntimeLog.log("author region on profiles unavailable: profile header not recognised");
            return;
        }
        label.setAccessible(true);
        Method nameView = label;
        // The profile's user arrives through the view model; any method handing it a User counts.
        for (Method method : Reflect.methods(model)) {
            int index = -1;
            Class<?>[] types = method.getParameterTypes();
            for (int i = 0; i < types.length; i++) if (types[i] == user) index = i;
            if (index < 0 || method.getReturnType() != void.class) continue;
            int position = index;
            Hooks.hook(method, new Hooks.Hook() {
                @Override protected void after(Hooks.Call param) {
                    Object value = param.args[position];
                    if (value == null || !profileWanted()) return;
                    profileUser = new java.lang.ref.WeakReference<>(value);
                    // The header can bind before or after the user arrives; look again shortly.
                    MAIN.post(Safe.run("author region", AuthorRegion::markProfile));
                    MAIN.postDelayed(Safe.run("author region", AuthorRegion::markProfile), 400);
                    MAIN.postDelayed(Safe.run("author region", AuthorRegion::markProfile), 1_200);
                }
            });
        }
        // The name line binds after the data; mark it whenever the component refreshes.
        for (Method method : Reflect.methods(component)) {
            if (method.getReturnType() != void.class || Modifier.isStatic(method.getModifiers())) continue;
            Hooks.hook(method, new Hooks.Hook() {
                @Override protected void after(Hooks.Call param) {
                    if (!profileWanted()) return;
                    try {
                        Object view = nameView.invoke(param.thisObject);
                        if (view instanceof TextView) accountName = new java.lang.ref.WeakReference<>((TextView) view);
                    } catch (Throwable ignored) {
                        return;
                    }
                    markProfile();
                    MAIN.postDelayed(Safe.run("author region", AuthorRegion::markProfile), 300);
                }
            });
        }
    }

    /** Adds the flag when the account name on screen belongs to the profile's user. */
    private static void markProfile() {
        TextView name = accountName.get();
        Object user = profileUser.get();
        if (name == null || user == null) return;
        Object handle = Reflect.call(user, "getUniqueId");
        Object nickname = Reflect.call(user, "getNickname");
        String region = userRegion(user);
        remember(handle, region);
        CharSequence text = name.getText();
        if (text == null || text.length() == 0) return;
        int end = originalEnd(text, true);
        String owner = null;
        if (handle instanceof String && FeedAuthorLabel.matches(text, 0, end, (String) handle)) owner = (String) handle;
        else if (nickname instanceof String && FeedAuthorLabel.matches(text, 0, end, (String) nickname)) owner = (String) nickname;
        if (owner == null) return;
        AccountDate.show(name, user);
        ProfileCopy.attachName(name, user);
        String flag = Prefs.on(Prefs.AUTHOR_REGION) ? RegionFlag.of(region) : null;
        if (flag != null) RegionCard.attach(name, region, user, null, null);
        else RegionCard.clear(name);
        if (flag != null || Hooks.getExtra(name, WATCHED) != null) pin(name, flag, owner);
    }

    static String userRegion(Object user) { return PostRegion.creator(user); }

    private static void show(Object panel) {
        Object activity = Reflect.call(panel, "getActivity");
        if (!(activity instanceof Activity) || pager == null) return;
        View root = ((Activity) activity).getWindow().getDecorView();
        id(root);
        // Now if the label is already bound, and once more after the pending layout pass.
        if (Prefs.on(Prefs.AUTHOR_REGION) && dateId > 0
                && android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) mark(panel, false);
        root.post(Safe.run("author region", () -> {
            TextView date = mark(panel, true);
            if (Prefs.on(Prefs.VIDEO_INFO) && dateId > 0) {
                // A cold start can present a cached frame before its author row exists.
                // Retry only for the same post when the first label is missing or recycled.
                Object post = currentPost(panel);
                if (post != null) verifyDate(root, panel, post, date, false);
            }
        }));
    }

    private static Object currentPost(Object panel) {
        try { return currentAweme.invoke(panel); }
        catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) { return null; }
    }

    private static void verifyDate(View root, Object panel, Object post, TextView label, boolean last) {
        root.postDelayed(Safe.run("video info", () -> {
            if (!Prefs.on(Prefs.VIDEO_INFO) || !root.isAttachedToWindow()
                    || currentPost(panel) != post || VideoInfoTap.boundTo(label, post)) return;
            TextView date = mark(panel, true);
            if (!last && !VideoInfoTap.boundTo(date, post)) verifyDate(root, panel, post, date, true);
        }), last ? 770 : 250);
    }

    private static TextView mark(Object panel, boolean laidOut) {
        // Read the video again when drawing: the pager may have moved on since the event.
        Object aweme;
        Object feed;
        try {
            aweme = currentAweme.invoke(panel);
            feed = pager.invoke(panel);
        } catch (Throwable error) {
            return null;
        }
        if (!(feed instanceof View) || aweme == null) return null;
        View pages = (View) feed;
        // A visible placeholder or a missing resource is not a date. Never treat NO_ID as
        // a real id: most labels, captions and buttons also have NO_ID.
        TextView label = dateId > 0 ? visibleLabel(pages) : null;
        if (label == null && !laidOut) return null;
        Object author = PostRegion.author(aweme);
        String code = Prefs.on(Prefs.AUTHOR_REGION) ? region(aweme, author) : null;
        if (label != null) {
            FeedAuthorLabel.clear(pages);
            if (code != null) {
                RegionCard.attach(label, code, author, aweme, null);
                pin(label, RegionFlag.of(code), null);
            } else if (Hooks.getExtra(label, WATCHED) != null) {
                RegionCard.clear(label);
                pin(label, null, null);
            }
            if (laidOut && Prefs.on(Prefs.VIDEO_INFO)) VideoInfoTap.bind(label, panel, currentAweme, aweme);
            return label;
        }
        // Some layouts omit the date altogether (#21). Decorate the matching author only,
        // once layout has settled. A real time or counter above always keeps its own slot.
        long created = Prefs.on(Prefs.EXACT_TIME)
                ? FeedDate.millis(Reflect.call(aweme, "getCreateTime"), System.currentTimeMillis()) : 0;
        FeedAuthorLabel.show(pages, author, aweme, code, created == 0 ? null : ExactTime.format(created));
        return null;
    }

    static String region(Object aweme) {
        return region(aweme, PostRegion.author(aweme));
    }

    private static String region(Object aweme, Object author) {
        String code = userRegion(author);
        if (RegionFlag.valid(code)) {
            remember(Reflect.call(author, "getUniqueId"), code);
            return code;
        }
        // The publish region is a fallback for this post only. It must not be used as
        // the person's country when the same handle appears in another video's comments.
        return PostRegion.video(aweme);
    }

    /** Countries of people seen in the feed or on their profile, by @handle: comments carry none. */
    private static final java.util.Map<String, String> SEEN = new java.util.LinkedHashMap<String, String>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, String> eldest) { return size() > 512; }
    };

    private static void remember(Object handle, String region) {
        if (!(handle instanceof String) || ((String) handle).isEmpty() || !RegionFlag.valid(region)) return;
        synchronized (SEEN) {
            SEEN.put((String) handle, region);
        }
    }

    /** The country last seen for this @handle, or null. */
    static String seen(String handle) {
        if (handle == null) return null;
        synchronized (SEEN) {
            return SEEN.get(handle);
        }
    }

    /** The date label of the item that is fully on screen; others in the pager are off screen. */
    private static TextView visibleLabel(View view) {
        if (view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f) return null;
        if (view.getId() == dateId && view instanceof TextView) {
            if (!FeedDate.hasContent(((TextView) view).getText())) return null;
            Rect rect = new Rect();
            return view.getGlobalVisibleRect(rect) && rect.height() > 0 ? (TextView) view : null;
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                TextView found = visibleLabel(group.getChildAt(index));
                if (found != null) return found;
            }
        }
        return null;
    }
}
