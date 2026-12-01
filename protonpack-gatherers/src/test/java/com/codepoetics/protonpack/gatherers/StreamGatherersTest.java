package com.codepoetics.protonpack.gatherers;

import com.codepoetics.protonpack.Indexed;
import com.codepoetics.protonpack.StreamUtils;
import com.codepoetics.protonpack.stateful.StateMachine;
import com.codepoetics.protonpack.stateful.StateMachines;
import com.codepoetics.protonpack.stateful.Statefully;
import com.codepoetics.protonpack.stateful.Transition;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Gatherer;
import java.util.stream.Gatherers;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StreamGatherersTest {

    /** Lengths 0 to 9, with runs and repeats of the values 0 to 3. */
    private static final List<List<Integer>> INPUTS = IntStream.rangeClosed(0, 9)
            .mapToObj(n -> IntStream.range(0, n).map(i -> (i * 7 + n) % 4).boxed().toList())
            .toList();

    /** A predicate that names itself in test names. */
    private record Condition(String description, Predicate<Integer> predicate) implements Predicate<Integer> {
        @Override
        public boolean test(Integer i) {
            return predicate.test(i);
        }

        @Override
        public String toString() {
            return description;
        }
    }

    private static final List<Condition> CONDITIONS = List.of(
            new Condition("i < 2", i -> i < 2),
            new Condition("i == 3", i -> i == 3),
            new Condition("i is even", i -> i % 2 == 0),
            new Condition("always", _ -> true),
            new Condition("never", _ -> false));

    private record WindowShape(int size, int skip, boolean allowLesserSize) {
        @Override
        public String toString() {
            return "%d, %d, %b".formatted(size, skip, allowLesserSize);
        }
    }

    private static final List<WindowShape> WINDOW_SHAPES = IntStream.rangeClosed(1, 4).boxed()
            .flatMap(size -> IntStream.rangeClosed(1, 5).boxed()
                    .flatMap(skip -> Stream.of(false, true).map(lesser -> new WindowShape(size, skip, lesser))))
            .toList();

    private static final StateMachine<Integer, Integer, Integer> RUNNING_TOTAL_UNTIL_OVER_TEN = StateMachine.create(
            () -> 0,
            (total, i) -> Transition.to(total + i, total + i),
            total -> total > 10,
            total -> Stream.of(-total));

    /** Right-hand sides for zipping: across INPUTS, each is sometimes shorter, equal in length, and longer. */
    private static final List<List<Integer>> OTHERS = List.of(
            List.of(),
            List.of(10, 11, 12, 13),
            IntStream.range(10, 19).boxed().toList(),
            IntStream.range(10, 22).boxed().toList());

    /**
     * Pairs of a StreamUtils operation and the gatherer that should mirror it, each becoming one test per input:
     * the gatherer must produce the same list as the StreamUtils method.
     */
    private static final class CaseList {

        /** The gatherer comes from a supplier, so that single-use gatherers can be made afresh for each input. */
        private record Case<R>(String name,
                               Function<Stream<Integer>, Stream<R>> classic,
                               Supplier<Gatherer<Integer, ?, R>> gatherer) {

            DynamicTest on(List<Integer> input) {
                return DynamicTest.dynamicTest(name + " on " + input, () -> assertThat(
                        input.stream().gather(gatherer.get()).toList(),
                        equalTo(classic.apply(input.stream()).toList())));
            }
        }

        private final List<Case<?>> cases = new ArrayList<>();

        /** Adds one case, whose gatherer is reused across every input. */
        <R> CaseList add(String name,
                         Function<Stream<Integer>, Stream<R>> classic,
                         Gatherer<Integer, ?, R> gatherer) {
            cases.add(new Case<>(name, classic, () -> gatherer));
            return this;
        }

        /** Adds one case per parameter, with a gatherer made afresh for each input. */
        <P, R> CaseList addForEachFresh(String name,
                                        List<P> parameters,
                                        BiFunction<Stream<Integer>, P, Stream<R>> classic,
                                        Function<P, Gatherer<Integer, ?, R>> gatherer) {
            for (P parameter : parameters) {
                cases.add(new Case<>(name + "(" + parameter + ")",
                        s -> classic.apply(s, parameter),
                        () -> gatherer.apply(parameter)));
            }
            return this;
        }

        /** Adds one case per parameter, named {@code name(parameter)}. */
        <P, R> CaseList addForEach(String name,
                                   List<P> parameters,
                                   BiFunction<Stream<Integer>, P, Stream<R>> classic,
                                   Function<P, Gatherer<Integer, ?, R>> gatherer) {
            for (P parameter : parameters) {
                add(name + "(" + parameter + ")", s -> classic.apply(s, parameter), gatherer.apply(parameter));
            }
            return this;
        }

        Stream<DynamicTest> testsOn(List<List<Integer>> inputs) {
            return cases.stream().flatMap(c -> inputs.stream().map(c::on));
        }
    }

    @TestFactory
    Stream<DynamicTest> gatherersMatchStreamUtils() {
        return new CaseList()
                .addForEach("takeWhileInclusive", CONDITIONS, StreamUtils::takeWhileInclusive, StreamGatherers::takeWhileInclusive)
                .addForEach("takeUntil", CONDITIONS, StreamUtils::takeUntil, StreamGatherers::takeUntil)
                .addForEach("takeUntilInclusive", CONDITIONS, StreamUtils::takeUntilInclusive, StreamGatherers::takeUntilInclusive)
                .addForEach("skipWhileInclusive", CONDITIONS, StreamUtils::skipWhileInclusive, StreamGatherers::skipWhileInclusive)
                .addForEach("skipUntil", CONDITIONS, StreamUtils::skipUntil, StreamGatherers::skipUntil)
                .addForEach("skipUntilInclusive", CONDITIONS, StreamUtils::skipUntilInclusive, StreamGatherers::skipUntilInclusive)

                .addForEach("windowed", WINDOW_SHAPES,
                        (s, w) -> StreamUtils.windowed(s, w.size(), w.skip(), w.allowLesserSize()),
                        w -> StreamGatherers.windowed(w.size(), w.skip(), w.allowLesserSize()))

                .addForEach("aggregateOnListCondition(size < n)", List.of(1, 2, 3, 4),
                        (s, n) -> StreamUtils.aggregateOnListCondition(s, (list, _) -> list.size() < n),
                        n -> StreamGatherers.aggregateOnListCondition((list, _) -> list.size() < n))
                .add("aggregate(a <= b)",
                        s -> StreamUtils.aggregate(s, (a, b) -> a <= b),
                        StreamGatherers.aggregate((a, b) -> a <= b))

                .add("groupRuns()", StreamUtils::groupRuns, StreamGatherers.groupRuns())
                .add("groupRuns(by parity)",
                        s -> StreamUtils.groupRuns(s, Comparator.comparingInt(i -> i % 2)),
                        StreamGatherers.groupRuns(Comparator.comparingInt(i -> i % 2)))

                .add("zipWithIndex()", StreamUtils::zipWithIndex, StreamGatherers.zipWithIndex())
                .add("stateful(running total until over ten)",
                        s -> Statefully.transform(s, RUNNING_TOTAL_UNTIL_OVER_TEN),
                        StreamGatherers.stateful(RUNNING_TOTAL_UNTIL_OVER_TEN))

                .addForEach("zipWith(Iterable)", OTHERS,
                        (s, other) -> StreamUtils.zip(s, other.stream(), StreamGatherersTest::pair),
                        other -> StreamGatherers.zipWith(other, StreamGatherersTest::pair))
                .addForEachFresh("zipWith(Stream)", OTHERS,
                        (s, other) -> StreamUtils.zip(s, other.stream(), StreamGatherersTest::pair),
                        other -> StreamGatherers.zipWith(other.stream(), StreamGatherersTest::pair))

                .testsOn(INPUTS);
    }

    @Test
    void windowsMayContainNulls() {
        List<Integer> withNull = Arrays.asList(1, null, 3);

        var windows = withNull.stream().gather(StreamGatherers.windowed(2)).toList();

        assertThat(windows, equalTo(List.of(
                Arrays.asList(1, null),
                Arrays.asList(null, 3))));
    }

    @Test
    void emittedListsAreUnmodifiable() {
        var runs = Stream.of(1, 1, 2).gather(StreamGatherers.groupRuns()).toList();

        assertThat(runs, contains(List.of(1, 1), List.of(2)));
        assertThrows(UnsupportedOperationException.class, () -> runs.getFirst().add(3));
    }

    @Test
    void worksMidPipelineOnInfiniteStreams() {
        var pulled = new AtomicInteger();
        var windows = Stream.iterate(0, i -> i + 1)
                .peek(_ -> pulled.incrementAndGet())
                .gather(StreamGatherers.windowed(3, 2))
                .limit(2)
                .toList();

        assertThat(windows, contains(List.of(0, 1, 2), List.of(2, 3, 4)));
        assertThat(pulled.get(), equalTo(5));
    }

    @Test
    void statefulStopsPullingOnceTerminal() {
        var pulled = new AtomicInteger();
        var outputs = Stream.iterate(1, i -> i + 1)
                .peek(_ -> pulled.incrementAndGet())
                .gather(StreamGatherers.stateful(StateMachines.checkingSubset(Set.of(2, 4))))
                .toList();

        assertThat(outputs, contains(1, 2, 3, 4));
        assertThat(pulled.get(), equalTo(4));
    }

    @Test
    void zipWithIndexCountsFromZero() {
        var indexed = Stream.of("a", "b").gather(StreamGatherers.zipWithIndex()).toList();

        assertThat(indexed, contains(Indexed.index(0, "a"), Indexed.index(1, "b")));
        if (indexed.getLast() instanceof Indexed<String>(long index, String value)) {
            assertThat(index, equalTo(1L));
            assertThat(value, equalTo("b"));
        }
    }

    @Test
    void windowedRejectsNonPositiveArguments() {
        assertThrows(IllegalArgumentException.class, () -> StreamGatherers.windowed(0));
        assertThrows(IllegalArgumentException.class, () -> StreamGatherers.windowed(2, 0));
    }

    @Test
    void composesWithJdkGatherers() {
        var result = Stream.of(5, 6, 7, 8, 1, 2)
                .gather(StreamGatherers.skipUntil(i -> i == 7))
                .gather(Gatherers.windowFixed(2))
                .toList();

        assertThat(result, contains(List.of(7, 8), List.of(1, 2)));
        assertThat(Stream.<Integer>empty().gather(StreamGatherers.groupRuns()).toList(), empty());
    }

    private static String pair(Object left, Object right) {
        return left + ":" + right;
    }

    /** Counts the elements taken from it. */
    private static final class CountingIterable<T> implements Iterable<T> {
        private final Iterable<T> source;
        private final AtomicInteger taken = new AtomicInteger();

        CountingIterable(Iterable<T> source) {
            this.source = source;
        }

        @Override
        public Iterator<T> iterator() {
            Iterator<T> iterator = source.iterator();
            return new Iterator<>() {
                @Override
                public boolean hasNext() {
                    return iterator.hasNext();
                }

                @Override
                public T next() {
                    taken.incrementAndGet();
                    return iterator.next();
                }
            };
        }
    }

    @Test
    void zipWithStopsPullingAnInfiniteStreamOnceOtherRunsOut() {
        var pulled = new AtomicInteger();
        var zipped = Stream.iterate(0, i -> i + 1)
                .peek(_ -> pulled.incrementAndGet())
                .gather(StreamGatherers.zipWith(List.of("a", "b", "c"), StreamGatherersTest::pair))
                .toList();

        assertThat(zipped, contains("0:a", "1:b", "2:c"));
        // The fourth element is pulled before zipWith can find that other has run out.
        assertThat(pulled.get(), equalTo(4));
    }

    @Test
    void zipWithAcceptsAnInfiniteOther() {
        var taken = new AtomicInteger();
        var zipped = Stream.of("a", "b", "c")
                .gather(StreamGatherers.zipWith(
                        Stream.iterate(0, i -> i + 1).peek(_ -> taken.incrementAndGet()),
                        StreamGatherersTest::pair))
                .toList();

        assertThat(zipped, contains("a:0", "b:1", "c:2"));
        assertThat(taken.get(), equalTo(3));
    }

    @Test
    void zipWithTakesNothingFromOtherBeyondTheLastPair() {
        var other = new CountingIterable<>(IntStream.range(0, 10).boxed().toList());

        assertThat(Stream.of("a", "b").gather(StreamGatherers.zipWith(other, StreamGatherersTest::pair)).toList(),
                contains("a:0", "b:1"));
        assertThat(other.taken.get(), equalTo(2));

        var pulled = new AtomicInteger();
        assertThat(Stream.of("a", "b", "c", "d")
                        .peek(_ -> pulled.incrementAndGet())
                        .gather(StreamGatherers.zipWith(other, StreamGatherersTest::pair))
                        .limit(2)
                        .toList(),
                contains("a:0", "b:1"));
        assertThat(other.taken.get(), equalTo(4));
        assertThat(pulled.get(), equalTo(2));
    }

    @Test
    void zipWithPairsNullsOnEitherSide() {
        var zipped = Stream.of("a", null, "c")
                .gather(StreamGatherers.zipWith(Arrays.asList(null, 2, null), StreamGatherersTest::pair))
                .toList();

        assertThat(zipped, contains("a:null", "null:2", "c:null"));

        List<String> combined = Stream.of(1, 2)
                .gather(StreamGatherers.<Integer, Integer, String>zipWith(Stream.of(3, 4), (_, _) -> null))
                .toList();
        assertThat(combined, equalTo(Arrays.asList(null, null)));
    }

    @Test
    void zipWithIterableCanBeReused() {
        var other = new CountingIterable<>(List.of("x", "y"));
        Gatherer<Integer, ?, String> zipping = StreamGatherers.zipWith(other, StreamGatherersTest::pair);

        assertThat(Stream.of(1, 2, 3).gather(zipping).toList(), contains("1:x", "2:y"));
        assertThat(Stream.of(4).gather(zipping).toList(), contains("4:x"));
        assertThat(other.taken.get(), equalTo(3));
    }

    @Test
    void zipWithStreamCanBeUsedOnlyOnce() {
        Gatherer<Integer, ?, String> zipping = StreamGatherers.zipWith(Stream.of("x", "y"), StreamGatherersTest::pair);

        assertThat(Stream.of(1, 2).gather(zipping).toList(), contains("1:x", "2:y"));
        assertThrows(IllegalStateException.class, () -> Stream.of(3).gather(zipping).toList());
    }

    @Test
    void zipWithRejectsNullArguments() {
        var nullOther = assertThrows(NullPointerException.class,
                () -> StreamGatherers.zipWith((Iterable<Integer>) null, StreamGatherersTest::pair));
        assertThat(nullOther.getMessage(), equalTo("other must not be null"));
        assertThrows(NullPointerException.class,
                () -> StreamGatherers.zipWith((Stream<Integer>) null, StreamGatherersTest::pair));

        var nullCombiner = assertThrows(NullPointerException.class,
                () -> StreamGatherers.zipWith(List.of(1), null));
        assertThat(nullCombiner.getMessage(), equalTo("combiner must not be null"));
        assertThrows(NullPointerException.class,
                () -> StreamGatherers.zipWith(Stream.of(1), null));
    }
}
