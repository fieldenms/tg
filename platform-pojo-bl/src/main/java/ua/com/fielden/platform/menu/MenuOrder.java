package ua.com.fielden.platform.menu;

import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static java.util.Comparator.comparingInt;

/// Reconciles an order chosen by a user with the entries that there are.
///
/// A saved order may differ from the entries of a section, because access to items changes, and so does the menu itself.
/// Also, the mobile menu has fewer items than the desktop one, while the order is shared by both.
///
final class MenuOrder {

    private MenuOrder() {}

    /// Returns `entries` in the order of `savedOrder`.
    /// Entries missing from `savedOrder` go last, and retain their relative order.
    /// Keys in `savedOrder` without a respective entry are ignored.
    ///
    static <T> List<T> reconcile(final List<T> entries, final Function<? super T, String> keyOf, final List<String> savedOrder) {
        final Map<String, Integer> positions = new HashMap<>();
        savedOrder.forEach(key -> positions.putIfAbsent(key, positions.size()));
        // The sorting is stable.
        return entries.stream().sorted(comparingInt(entry -> positions.getOrDefault(keyOf.apply(entry), Integer.MAX_VALUE))).toList();
    }

    /// Rearranges `order`, so that the keys listed in `newOrder` follow each other as they do there.
    /// They take the places that they occupied in `order` together, and all other keys stay in their places.
    ///
    /// This way, reordering the entries of a menu does not affect the entries that are not there, e.g., those of the desktop menu upon reordering the mobile one.
    ///
    /// @param newOrder  keys that are a subset of `order`
    ///
    static List<String> rearrange(final List<String> order, final List<String> newOrder) {
        final var reordered = new LinkedHashSet<>(newOrder);
        final Iterator<String> nextReordered = reordered.iterator();
        return order.stream().map(key -> reordered.contains(key) ? nextReordered.next() : key).toList();
    }

}
