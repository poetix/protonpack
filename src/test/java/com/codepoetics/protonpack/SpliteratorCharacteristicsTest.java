package com.codepoetics.protonpack;

import com.codepoetics.protonpack.selectors.Selectors;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Spliterator;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Checks that every spliterator behind a StreamUtils operation only reports characteristics that hold for the
 * elements it actually produces, and keeps encounter order when its sources have one.
 */
public class SpliteratorCharacteristicsTest {

    private static final class Named<T> {
        final String name;
        final T value;

        Named(String name, T value) {
            this.name = name;
            this.value = value;
        }
    }

    private static <T> Named<T> named(String name, T value) {
        return new Named<>(name, value);
    }

    private static final List<Named<Supplier<Stream<Integer>>>> SOURCES = Arrays.asList(
            named("list", () -> Arrays.asList(3, 1, 4, 1, 5, 9, 2, 6).stream()),
            named("sorted set", () -> new TreeSet<>(Arrays.asList(3, 1, 4, 5, 9, 2, 6)).stream()),
            named("unsized", () -> Arrays.asList(3, 1, 4, 1, 5, 9, 2, 6).stream().filter(i -> i != 4)),
            named("empty", Stream::<Integer>empty));

    private static final List<Named<Function<Stream<Integer>, Stream<?>>>> OPERATIONS = Arrays.asList(
            named("zip", s -> StreamUtils.zip(s, Stream.of(10, 11, 12, 13), Integer::sum)),
            named("zip3 (source in the middle)", s -> StreamUtils.zip(
                    Stream.of(10, 11, 12, 13, 14, 15, 16, 17, 18, 19), s, Stream.of(10, 11, 12, 13, 14, 15, 16, 17, 18, 19),
                    (a, b, c) -> a + b + c)),
            named("zip list", s -> StreamUtils.zip(Arrays.asList(s, Stream.of(10, 11, 12)), l -> l)),
            named("zipWithIndex", StreamUtils::zipWithIndex),
            named("interleave", s -> StreamUtils.interleave(Selectors.roundRobin(), s, Stream.of(10, 11))),
            named("interleaveBy", s -> StreamUtils.interleaveBy(Selectors.roundRobin(), s, Stream.of(10, 11))),
            named("merge", s -> StreamUtils.mergeToList(s, Stream.of(10, 11))),
            named("windowed", s -> StreamUtils.windowed(s, 2)),
            named("windowed lesser", s -> StreamUtils.windowed(s, 3, 2, true)),
            named("groupRuns", StreamUtils::groupRuns),
            named("aggregate", s -> StreamUtils.aggregate(s, 2)),
            named("aggregate by predicate", s -> StreamUtils.aggregate(s, (a, b) -> a < b)),
            named("takeWhile", s -> StreamUtils.takeWhile(s, i -> i < 5)),
            named("takeWhileInclusive", s -> StreamUtils.takeWhileInclusive(s, i -> i < 5)),
            named("skipWhile", s -> StreamUtils.skipWhile(s, i -> i < 4)),
            named("skipUntilInclusive", s -> StreamUtils.skipUntilInclusive(s, i -> i > 3)),
            named("unfold", s -> StreamUtils.unfold(1, i -> i < 5 ? Optional.of(i + 1) : Optional.empty())));

    @TestFactory
    public Stream<DynamicTest> reportedCharacteristicsHold() {
        return OPERATIONS.stream().flatMap(op -> SOURCES.stream().map(source ->
                DynamicTest.dynamicTest(op.name + " over " + source.name, () -> {
                    boolean sourceOrdered = source.value.get().spliterator().hasCharacteristics(Spliterator.ORDERED);
                    check(op.value.apply(source.value.get()).spliterator(), sourceOrdered);
                })));
    }

    /**
     * Checks the spliterator's reported characteristics against what it produces, consuming it.
     * @param spliterator The spliterator to check.
     * @param shouldBeOrdered Whether it must report ORDERED.
     * @param <T> The type of the elements.
     */
    public static <T> void check(Spliterator<T> spliterator, boolean shouldBeOrdered) {
        int characteristics = spliterator.characteristics();
        long estimate = spliterator.estimateSize();
        Comparator<? super T> comparator = has(characteristics, Spliterator.SORTED) ? spliterator.getComparator() : null;

        List<T> elements = new ArrayList<>();
        spliterator.forEachRemaining(elements::add);

        if (shouldBeOrdered) {
            assertTrue(has(characteristics, Spliterator.ORDERED), "ordered sources should give an ORDERED result");
        }
        if (has(characteristics, Spliterator.SUBSIZED)) {
            assertTrue(has(characteristics, Spliterator.SIZED), "SUBSIZED requires SIZED");
        }
        if (has(characteristics, Spliterator.SIZED)) {
            assertEquals(elements.size(), estimate, "SIZED, so the estimate must be exact");
        }
        if (has(characteristics, Spliterator.NONNULL)) {
            assertTrue(elements.stream().allMatch(Objects::nonNull), "NONNULL, but produced a null");
        }
        if (has(characteristics, Spliterator.DISTINCT)) {
            assertEquals(elements.size(), new HashSet<>(elements).size(), "DISTINCT, but produced duplicates");
        }
        if (has(characteristics, Spliterator.SORTED)) {
            assertSorted(elements, comparator);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static <T> void assertSorted(List<T> elements, Comparator<? super T> comparator) {
        for (int i = 1; i < elements.size(); i++) {
            T previous = elements.get(i - 1);
            T current = elements.get(i);
            int order;
            if (comparator != null) {
                order = comparator.compare(previous, current);
            } else if (previous instanceof Comparable) {
                order = ((Comparable) previous).compareTo(current);
            } else {
                fail("SORTED in natural order, but " + previous.getClass().getSimpleName() + " is not Comparable");
                return;
            }
            assertTrue(order <= 0, "SORTED, but " + previous + " came before " + current);
        }
    }

    private static boolean has(int characteristics, int characteristic) {
        return (characteristics & characteristic) != 0;
    }
}
