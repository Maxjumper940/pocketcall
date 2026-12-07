package dev.pocketcall.client;

import java.util.*;

/** UI state of the held phone (client only). The real inventory is never touched. */
public final class PhoneState {
    public enum App { HOME, PHONE, MESSAGES, THREAD, SETTINGS }
    public record Text(boolean mine, String body, long at) {}

    private static boolean out;
    private static long changedAt;
    public static App app = App.HOME;
    public static UUID threadWith;
    public static String threadName = "";
    public static final StringBuilder input = new StringBuilder();
    public static int scroll;
    public static final Map<UUID, List<Text>> threads = new LinkedHashMap<>();
    public static final Map<UUID, String> threadNames = new HashMap<>();
    public static final Set<UUID> unread = new HashSet<>();
    public static String banner; public static long bannerAt;
    public static long putAwayAt;

    private PhoneState() {}

    public static boolean isOut() { return out || progress() > 0.001f; }
    public static boolean wantsOut() { return out; }

    public static void pullOut() {
        if (!out) { out = true; changedAt = System.currentTimeMillis(); }
        putAwayAt = 0;
    }

    public static void putAway() {
        if (out) { out = false; changedAt = System.currentTimeMillis(); }
        putAwayAt = 0;
    }

    /** 0 = in pocket, 1 = fully held up. Short ease animation. */
    public static float progress() {
        float t = Math.min(1f, (System.currentTimeMillis() - changedAt) / 220f);
        float e = 1 - (1 - t) * (1 - t);
        return out ? e : 1 - e;
    }

    public static void open(App a) { app = a; scroll = 0; }

    public static void openThread(UUID id, String name) {
        threadWith = id; threadName = name; unread.remove(id); input.setLength(0); open(App.THREAD);
    }

    public static void addText(UUID with, String name, boolean mine, String body) {
        List<Text> l = threads.computeIfAbsent(with, k -> new ArrayList<>());
        l.add(new Text(mine, body, System.currentTimeMillis()));
        while (l.size() > 60) l.remove(0);
        threadNames.put(with, name);
        if (!mine && !(app == App.THREAD && with.equals(threadWith) && out)) unread.add(with);
    }

    public static void tick() {
        if (putAwayAt != 0 && System.currentTimeMillis() >= putAwayAt) putAway();
    }

    public static void reset() {
        out = false; changedAt = 0; app = App.HOME; input.setLength(0); threads.clear(); unread.clear(); banner = null; putAwayAt = 0;
    }
}
