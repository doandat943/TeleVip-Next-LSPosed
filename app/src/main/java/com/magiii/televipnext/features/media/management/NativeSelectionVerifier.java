package com.magiii.televipnext.features.media.management;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Prevents false "N items selected" claims when the host SparseArrays are
 * incomplete, duplicated, or failed to accept a click.
 */
public final class NativeSelectionVerifier {
    private NativeSelectionVerifier() {}

    public static boolean matches(int rawNativeCount,
                                  List<MediaEntry> identified,
                                  int rejectedOperations) {
        if (rawNativeCount < 0 || identified == null || rejectedOperations != 0
                || rawNativeCount != identified.size()) return false;
        Set<MediaKey> distinct = new HashSet<>();
        for (MediaEntry entry : identified) {
            if (entry == null || !distinct.add(entry.key)) return false;
        }
        return distinct.size() == rawNativeCount;
    }
}
