package io.github.mydouyintv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class FeedParserTest {
    @Test public void preservesTitlesAndGroupsAndResolvesRelativeLinks() {
        var entries = FeedParser.playlist("https://example.org/lists/playlist.m3u", """
                \uFEFF#EXTM3U
                #EXTINF:-1 group-title="News, Radio",First, HD
                ../live/index.m3u8
                #EXTINF:-1,Second
                #EXTGRP:My group
                https://example.org/movie file.mp4
                https://example.org/live/index.m3u8
                file:///etc/passwd
                """);
        assertEquals(2, entries.size());
        assertEquals(new MediaEntry("First, HD", "https://example.org/live/index.m3u8", "News, Radio"), entries.get(0));
        assertEquals(new MediaEntry("Second", "https://example.org/movie%20file.mp4", "My group"), entries.get(1));
    }

    @Test public void distinguishesHlsFromAChannelPlaylist() {
        assertTrue(FeedParser.isHls("#EXTM3U\n#EXT-X-TARGETDURATION:7\n#EXTINF:7,\nchunk.ts"));
        assertFalse(FeedParser.isHls("#EXTM3U\n#EXTINF:-1,Channel\nhttps://example.org/stream.m3u8"));
        assertTrue(FeedParser.isMedia("https://example.org/video.M3U8?token=abc"));
    }

    @Test public void preservesFragmentInsideEpisodeAndSkipsUnsupportedProtocols() {
        var entries = FeedParser.episodes("https://example.org/", "Series", "Drama",
                "01$https://example.org/a.mp4#cut#02$https://example.org/b.m3u8$$$03$plugin://file");
        assertEquals(2, entries.size());
        assertEquals("Series · 01", entries.get(0).title());
        assertEquals("https://example.org/a.mp4#cut", entries.get(0).url());
        assertEquals("https://example.org/b.m3u8", entries.get(1).url());
        assertNull(FeedParser.resolve(null, "https://user:secret@example.org/file"));
        assertNull(FeedParser.resolve(null, "javascript:alert(1)"));
    }

    @Test public void anEmptyMediaAddressDoesNotResolveToTheCatalogItself() {
        String base = "https://example.org/catalog.json?ac=detail";
        assertNull(FeedParser.resolve(base, "  "));
        assertTrue(FeedParser.episodes(base, "Unavailable episode", "Drama", "").isEmpty());
        assertEquals("https://example.org/episode.mp4", FeedParser.resolve(base, "episode.mp4"));
    }
}
