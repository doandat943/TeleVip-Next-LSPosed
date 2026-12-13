package com.magiii.televipnext.xposed.pipelines;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Shared copy-on-write sorted registry helper for unified hook pipelines. */
final class PipelineSupport {

    interface EntryMeta {
        String id();
        int priority();
        long seq();
    }

    private PipelineSupport() {}

    static <E extends EntryMeta> List<E> upsertSorted(List<E> current, E entry) {
        List<E> next = new ArrayList<>(current.size() + 1);
        for (int i = 0; i < current.size(); i++) {
            E existing = current.get(i);
            if (!existing.id().equals(entry.id())) {
                next.add(existing);
            }
        }
        next.add(entry);
        next.sort(Comparator.comparingInt(EntryMeta::priority).thenComparingLong(EntryMeta::seq));
        return next;
    }
}
