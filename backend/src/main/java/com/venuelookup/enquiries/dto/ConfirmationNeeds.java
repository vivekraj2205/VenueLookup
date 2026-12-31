package com.venuelookup.enquiries.dto;

import java.util.List;
import java.util.ArrayList;
import java.util.Comparator;

/** Canonical ordering for exact snapshots. Do not discard invalid or oversized inputs. */
public final class ConfirmationNeeds {
    private ConfirmationNeeds() {}
    public static List<String> normalize(List<String> values) {
        if (values == null) return List.of();
        var copy = new ArrayList<>(values);
        copy.sort(Comparator.nullsFirst(Comparator.naturalOrder()));
        return java.util.Collections.unmodifiableList(copy);
    }
}
