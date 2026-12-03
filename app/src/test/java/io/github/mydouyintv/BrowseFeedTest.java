package io.github.mydouyintv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;
import java.util.function.Function;

public class BrowseFeedTest {
    @Test public void appendsInOrderAndStopsWhenItemsRepeat() throws Exception {
        BrowseFeed<String> feed = new BrowseFeed<>(1, 8, page -> switch (page) {
            case 1 -> List.of("01", "02");
            case 2 -> List.of("02", "03", "");
            default -> List.of("03");
        }, Function.identity());

        List<String> first = feed.loadNext();
        assertEquals(first, feed.loadNext());
        feed.append(first);
        feed.append(feed.loadNext());
        assertEquals(List.of("01", "02", "03"), feed.items);
        assertTrue(feed.hasMore());

        feed.append(feed.loadNext());
        assertFalse(feed.hasMore());
    }
}
