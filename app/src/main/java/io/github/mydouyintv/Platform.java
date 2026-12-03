package io.github.mydouyintv;

enum Platform {
    DOUYIN("douyin", "抖音", "抖", 0xFFFF769A, false),
    HONGGUO("hongguo", "红果短剧", "果", 0xFFFF9C82, true),
    TIKTOK("tiktok", "TikTok", "T", 0xFF74ECD5, false),
    BILI("bilibili", "哔哩哔哩", "B", 0xFF9CD8FF, false),
    YOUTUBE("youtube", "YouTube", "▶", 0xFFFF888D, false),
    RENREN("renren", "人人视频", "人", 0xFFF5BC92, true),
    MYTV("mytv", "影视库", "片", TvUi.MINT, false);

    final String id;
    final String name;
    final String glyph;
    final int accent;
    final boolean episodic;

    Platform(String id, String name, String glyph, int accent, boolean episodic) {
        this.id = id;
        this.name = name;
        this.glyph = glyph;
        this.accent = accent;
        this.episodic = episodic;
    }

    static Platform forEntry(MediaEntry entry) {
        if (Bilibili.recognizes(entry.url())) return BILI;
        if (entry.url().startsWith("provider:")) {
            String id = entry.url().split(":", 3)[1];
            for (Platform mode : values()) if (mode.id.equals(id)) return mode;
        }
        for (Platform mode : values()) if (mode.name.equals(entry.group())) return mode;
        if ("直播".equals(entry.group())) {
            String host = android.net.Uri.parse(entry.url()).getHost();
            if (host != null && host.contains("douyin")) return DOUYIN;
        }
        return MYTV;
    }
}
