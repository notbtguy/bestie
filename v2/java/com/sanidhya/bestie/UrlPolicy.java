package com.sanidhya.bestie;

/**
 * Which Instagram paths the app refuses to render.
 *
 * Deliberately narrow: only the two browsing surfaces (explore and the reels feed)
 * are blocked here. The home feed ("/") is handled by the injected script, which waits
 * for Instagram to settle its route first, because Instagram briefly puts "/" in the
 * address bar while switching to a profile or the activity page and an instant bounce
 * would cancel that navigation.
 */
final class UrlPolicy {

    private UrlPolicy() {}

    static boolean isInstagramHost(String host) {
        if (host == null) return false;
        host = host.toLowerCase();
        return host.equals("instagram.com") || host.endsWith(".instagram.com");
    }

    static boolean blocked(String path) {
        if (path == null) return false;
        String p = path.trim();
        int i = p.indexOf('?');
        if (i >= 0) p = p.substring(0, i);
        if (p.isEmpty()) return false;                 /* bare host: let Instagram route it */
        String q = p.endsWith("/") ? p : p + "/";
        if (q.equals("/explore/") || q.startsWith("/explore/")) return true;
        if (q.equals("/reels/")) return true;          /* the reels feed, not a single reel */
        return false;
    }
}
