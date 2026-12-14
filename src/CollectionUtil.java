import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Small generic helpers.
 *
 * Viva points:
 *  - Generic method with TWO type parameters: <T, R> mapList(...)
 *  - Generic method with a BOUNDED type parameter: <T extends Comparable<? super T>> maxOf(...)
 *    The bound is what allows calling compareTo() inside the method.
 *  - Function / Predicate are the standard functional interfaces (java.util.function),
 *    so these methods accept lambdas and method references.
 */
public final class CollectionUtil {

    private CollectionUtil() {
        // utility class: never instantiated
    }

    /** Turns a list of T into a list of R using a lambda or method reference. */
    public static <T, R> List<R> mapList(List<T> items, Function<T, R> mapper) {
        List<R> result = new ArrayList<>();
        for (T item : items) {
            result.add(mapper.apply(item));
        }
        return result;
    }

    /** Keeps only items that match the predicate. */
    public static <T> List<T> filterList(List<T> items, Predicate<T> test) {
        List<T> result = new ArrayList<>();
        for (T item : items) {
            if (test.test(item)) {
                result.add(item);
            }
        }
        return result;
    }

    /**
     * Bounded generic: T must be comparable to itself, which is why compareTo
     * can be called here even though the method knows nothing about T.
     */
    public static <T extends Comparable<? super T>> T maxOf(List<T> items) {
        if (items.isEmpty()) {
            return null;
        }
        T best = items.get(0);
        for (T item : items) {
            if (item.compareTo(best) > 0) {
                best = item;
            }
        }
        return best;
    }

    /** Same idea but with an explicit ordering. */
    public static <T> T maxOf(List<T> items, Comparator<T> order) {
        if (items.isEmpty()) {
            return null;
        }
        T best = items.get(0);
        for (T item : items) {
            if (order.compare(item, best) > 0) {
                best = item;
            }
        }
        return best;
    }
}
