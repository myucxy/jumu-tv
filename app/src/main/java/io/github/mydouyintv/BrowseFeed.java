package io.github.mydouyintv;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

final class BrowseFeed<T> {
    interface Loader<T> { List<T> load(int page) throws Exception; }

    final List<T> items = new ArrayList<>();
    private final Set<String> ids = new HashSet<>();
    private final Loader<T> loader;
    private final Function<T, String> id;
    private final int lastPage;
    private int nextPage;
    private boolean finished;

    BrowseFeed(int firstPage, int lastPage, Loader<T> loader, Function<T, String> id) {
        nextPage = firstPage;
        this.lastPage = lastPage;
        this.loader = loader;
        this.id = id;
    }

    boolean hasMore() { return !finished && nextPage <= lastPage; }

    List<T> loadNext() throws Exception { return loader.load(nextPage); }

    void append(List<T> batch) {
        int count = items.size();
        for (T item : batch) {
            String key = id.apply(item);
            if (!key.isEmpty() && ids.add(key)) items.add(item);
        }
        nextPage++;
        finished = items.size() == count;
    }
}
