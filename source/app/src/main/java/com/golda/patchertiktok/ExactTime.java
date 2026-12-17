package com.golda.patchertiktok;

import android.content.Context;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Dates as a date and time instead of "2d ago": under feed videos and in story headers, on
 * comments and on reposts. TikTok formats each of these with small static helpers that take
 * milliseconds; while one of the named screens binds, those helpers answer with the absolute time
 * instead. The feed path uses the older prefix helper or the inline state builder in 48.x.
 * Model times are not touched.
 */
final class ExactTime {
    private static final String FEED_VM = "com.ss.android.ugc.aweme.feed.assem.videoauthorinfo.VideoAuthorInfoVM";
    private static final String ITEM = "com.ss.android.ugc.aweme.feed.model.VideoItemParams";
    private static final String AWEME = "com.ss.android.ugc.aweme.feed.model.Aweme";
    private static final String CELL = "com.ss.android.ugc.aweme.commentv2.commentlist.powercell.BaseCommentCell";
    private static final String COMMENT = "com.ss.android.ugc.aweme.comment.model.Comment";
    /** Repost panels and the profile repost tab: their dates go through the same helpers. */
    private static final String[] REPOSTS = {
            "com.ss.android.ugc.aweme.upvote.detail.panel.UpvotePanelListCell",
            "com.ss.android.ugc.aweme.upvote.detail.replypanel.list.BaseRepostCell",
            "com.ss.android.ugc.aweme.upvote.detail.reposttab.RepostListCell"};
    /** Times TikTok can show: after 2014, before tomorrow. Anything else is a count, not a time. */
    private static final long EARLIEST = 1_400_000_000_000L;

    /** Nesting depth of the screens whose date helpers answer with absolute times. */
    private static final ThreadLocal<int[]> SCOPE = ThreadLocal.withInitial(() -> new int[1]);
    /** Validated feed creation time in milliseconds while its row state is built, else 0. */
    private static final ThreadLocal<long[]> POST = ThreadLocal.withInitial(() -> new long[1]);

    private ExactTime() { }

    static void install(ClassLoader loader) {
        Set<Method> helpers = new LinkedHashSet<>();
        int scopes = 0;
        Class<?> cell = Hooks.findClass(CELL, loader);
        if (cell != null) {
            for (Method method : Reflect.methods(cell)) {
                Class<?>[] p = method.getParameterTypes();
                if (p.length != 2 || p[0] != int.class || p[1] != boolean.class || method.getReturnType() != void.class) continue;
                List<String> calls = Discovery.invokedBy(cell.getName(), method.getName());
                if (!calls.contains(COMMENT + "#getCreateTime")) continue;
                scopes += scope(method);
                helpers.addAll(dateHelpers(loader, calls));
            }
        }
        for (String name : REPOSTS) {
            Class<?> owner = Hooks.findClass(name, loader);
            if (owner == null) continue;
            for (Method method : Reflect.methods(owner)) {
                if (Modifier.isAbstract(method.getModifiers())) continue;
                Set<Method> found = dateHelpers(loader, Discovery.invokedBy(owner.getName(), method.getName()));
                if (found.isEmpty()) continue;
                scopes += scope(method);
                helpers.addAll(found);
            }
        }
        int installedHelpers = 0;
        for (Method helper : helpers) {
            if (Hooks.tryHook(helper, new Hooks.Hook() {
                @Override protected void after(Hooks.Call param) {
                    if (SCOPE.get()[0] == 0 || !Prefs.on(Prefs.EXACT_TIME) || !(param.args[0] instanceof Long)) return;
                    long millis = (Long) param.args[0];
                    if (millis >= EARLIEST && millis < System.currentTimeMillis() + 86_400_000L) param.setResult(format(millis));
                }
            })) installedHelpers++;
        }
        int feed = installFeed(loader);
        if (feed == 0) RuntimeLog.log("exact time: feed date unavailable");
        RuntimeLog.log("exact time: scopes=" + scopes + " helpers=" + installedHelpers + " feed=" + feed);
    }

    /** Static (long) or (long, Context) -> String methods a screen calls: TikTok's date helpers. */
    private static Set<Method> dateHelpers(ClassLoader loader, List<String> calls) {
        Set<Method> found = new LinkedHashSet<>();
        for (String call : calls) {
            String[] parts = call.split("#", 2);
            if (parts.length != 2 || parts[1].startsWith("<")) continue;
            Class<?> type = Hooks.findClass(parts[0], loader);
            if (type == null || type.getName().startsWith("java.") || type.getName().startsWith("android.")) continue;
            for (Method method : Reflect.methods(type)) {
                Class<?>[] p = method.getParameterTypes();
                if (!method.getName().equals(parts[1]) || !Modifier.isStatic(method.getModifiers())
                        || method.getReturnType() != String.class || p.length == 0 || p[0] != long.class) continue;
                if (p.length == 1 || (p.length == 2 && p[1] == Context.class)) found.add(method);
            }
        }
        return found;
    }

    private static int scope(Method method) {
        return Hooks.tryHook(method, new Hooks.Hook() {
            @Override protected void before(Hooks.Call param) { SCOPE.get()[0]++; }
            @Override protected void after(Hooks.Call param) { SCOPE.get()[0]--; }
        }) ? 1 : 0;
    }

    /** Feed and story header: the state builder and its "· " + date helper. */
    private static int installFeed(ClassLoader loader) {
        Class<?> vm = Hooks.findClass(FEED_VM, loader);
        Class<?> item = Hooks.findClass(ITEM, loader);
        if (vm == null || item == null) return 0;
        Method prefix = null;
        int prefixes = 0;
        for (Method method : Reflect.methods(vm)) {
            Class<?>[] p = method.getParameterTypes();
            if (Modifier.isStatic(method.getModifiers()) && method.getReturnType() == String.class && p.length == 1 && p[0] == String.class) {
                prefix = method;
                prefixes++;
            }
        }
        if (prefixes != 1) return installInlineFeed(loader, vm, item);
        int hooks = 0;
        for (Method method : Reflect.methods(vm)) {
            Class<?>[] p = method.getParameterTypes();
            if (!method.getName().equals("paramSync2StateAccept") || p.length != 2 || p[1] != item) continue;
            if (Hooks.tryHook(method, new Hooks.Hook() {
                @Override protected void before(Hooks.Call param) {
                    Object created = Prefs.on(Prefs.EXACT_TIME)
                            ? Reflect.call(Reflect.call(param.args[1], "getAweme"), "getCreateTime") : null;
                    POST.get()[0] = FeedDate.millis(created, System.currentTimeMillis());
                }
                @Override protected void after(Hooks.Call param) { POST.get()[0] = 0; }
            })) hooks++;
        }
        if (hooks == 0) return 0;
        return Hooks.tryHook(prefix, new Hooks.Hook() {
            @Override protected void after(Hooks.Call param) {
                long millis = POST.get()[0];
                Object shown = param.getResult();
                if (millis == 0 || !Prefs.on(Prefs.EXACT_TIME) || !(shown instanceof String) || ((String) shown).isEmpty()) return;
                // TikTok's prefix stays; only the date after it changes.
                String text = (String) shown;
                String date = (String) param.args[0];
                int at = date == null || date.isEmpty() ? -1 : text.lastIndexOf(date);
                param.setResult((at >= 0 ? text.substring(0, at) : "· ") + format(millis));
            }
        }) ? hooks + 1 : 0;
    }

    /**
     * 48.1.3 and 48.2.4 inline the old helper. Only the creation-date branch asks whether the
     * post is scheduled. View counts and highlight repost times also start with a middle dot,
     * so guessing from the text alone would overwrite both. Resolve the state by its constructor
     * and the VM's return type. Never write into a model or hook a general text widget.
     */
    private static int installInlineFeed(ClassLoader loader, Class<?> vm, Class<?> item) {
        for (Method method : Reflect.methods(vm)) {
            Class<?>[] params = method.getParameterTypes();
            if (!method.getName().equals("paramSync2StateAccept") || params.length != 2 || params[1] != item) continue;
            List<String> calls = Discovery.invokedBy(vm.getName(), method.getName());
            if (!calls.contains(AWEME + "#getCreateTime")) continue;
            Method scheduled = null;
            Constructor<?> state = null;
            for (String call : calls) {
                if (call.endsWith("#isScheduleVideo")) {
                    Class<?> type = Hooks.findClass(call.substring(0, call.indexOf('#')), loader);
                    if (type == null) continue;
                    for (Method candidate : Reflect.methods(type)) {
                        Class<?>[] args = candidate.getParameterTypes();
                        if (!candidate.getName().equals("isScheduleVideo") || args.length != 1
                                || !AWEME.equals(args[0].getName()) || candidate.getReturnType() != boolean.class
                                || !Modifier.isStatic(candidate.getModifiers())) continue;
                        if (scheduled != null && !scheduled.equals(candidate)) return 0;
                        scheduled = candidate;
                    }
                } else if (call.endsWith("#<init>")) {
                    Class<?> type = Hooks.findClass(call.substring(0, call.indexOf('#')), loader);
                    if (type == null || !method.getReturnType().isAssignableFrom(type)) continue;
                    for (Constructor<?> ctor : Reflect.constructors(type)) {
                        Class<?>[] args = ctor.getParameterTypes();
                        if (args.length != 5 || args[0] != String.class || args[1] != int.class
                                || args[2] != int.class || !"kotlin.Pair".equals(args[3].getName())
                                || args[4] != String.class) continue;
                        if (state != null && !state.equals(ctor)) return 0;
                        state = ctor;
                    }
                }
            }
            if (scheduled == null || state == null) continue;
            ThreadLocal<FeedDate.Bind> binding = new ThreadLocal<>();
            if (!Hooks.tryHook(state, new Hooks.Hook() {
                @Override protected void before(Hooks.Call call) {
                    FeedDate.Bind bind = binding.get();
                    Object post = bind == null ? null : bind.datedPost();
                    if (post == null || !(call.args[4] instanceof String)) return;
                    String original = (String) call.args[4];
                    if (FeedDate.prefix(original) == null) return;
                    long time = Prefs.on(Prefs.EXACT_TIME)
                            ? FeedDate.millis(Reflect.call(post, "getCreateTime"), System.currentTimeMillis()) : 0;
                    String flag = Prefs.on(Prefs.AUTHOR_REGION) ? RegionFlag.of(AuthorRegion.region(post)) : null;
                    if (time > 0 || flag != null) {
                        call.args[4] = FeedDate.label(original, time > 0 ? format(time) : null, flag);
                    }
                }
            })) return 0;
            if (!Hooks.tryHook(scheduled, new Hooks.Hook() {
                @Override protected void after(Hooks.Call call) {
                    FeedDate.Bind bind = binding.get();
                    if (bind != null) bind.scheduled(call.args[0], call.getResult());
                }
            })) return 0;
            if (!Hooks.tryHook(method, new Hooks.Hook() {
                @Override protected void before(Hooks.Call call) {
                    FeedDate.Bind parent = binding.get();
                    boolean enabled = Prefs.on(Prefs.EXACT_TIME) || Prefs.on(Prefs.AUTHOR_REGION);
                    if (enabled || parent != null) {
                        Object post = enabled ? Reflect.call(call.args[1], "getAweme") : null;
                        binding.set(new FeedDate.Bind(parent, post));
                    }
                }
                @Override protected void after(Hooks.Call call) {
                    FeedDate.Bind bind = binding.get();
                    if (bind == null) return;
                    if (bind.parent == null) binding.remove();
                    else binding.set(bind.parent);
                }
            })) return 0;
            return 3;
        }
        return 0;
    }

    private static final ThreadLocal<PostTime> FORMATS = ThreadLocal.withInitial(PostTime::new);

    static String format(long millis) {
        return FORMATS.get().format(millis, System.currentTimeMillis(), I18n.locale(),
                java.util.TimeZone.getDefault(), Prefs.on(Prefs.EXACT_TIME_SECONDS),
                android.text.format.DateFormat::getBestDateTimePattern);
    }
}
