package com.sanidhya.bestie;

/** Decides which Instagram paths the app is allowed to show. Everything else is bounced to DMs. */
final class UrlPolicy {

    private UrlPolicy() {}

    static boolean isInstagramHost(String host) {
        if (host == null) return false;
        host = host.toLowerCase();
        return host.equals("instagram.com") || host.endsWith(".instagram.com");
    }

    /** Paths that must never render: the home feed, explore, and the reels feed. */
    static boolean blocked(String path) {
        if (path == null || path.isEmpty()) return true;
        String p = path;
        int i = p.indexOf('?');
        if (i >= 0) p = p.substring(0, i);
        String q = p.endsWith("/") ? p : p + "/";
        if (q.equals("/")) return true;
        if (q.startsWith("/explore/")) return true;
        if (q.equals("/reels/")) return true;
        return false;
    }
}
