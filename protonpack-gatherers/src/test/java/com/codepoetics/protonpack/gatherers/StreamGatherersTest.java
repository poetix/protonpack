package com.codepoetics.protonpack.gatherers;

import com.codepoetics.protonpack.Indexed;
import com.codepoetics.protonpack.StreamUtils;
import com.codepoetics.protonpack.selectors.ListSelector;
import com.codepoetics.protonpack.selectors.Selector;
import com.codepoetics.protonpack.selectors.Selectors;
import com.codepoetics.protonpack.stateful.StateMachine;
import com.codepoetics.protonpack.stateful.StateMachines;
import com.codepoetics.protonpack.stateful.Statefully;
import com.codepoetics.protonpack.stateful.Transition;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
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
import static org.hamcrest.Matchers.is;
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

    /** Second sources for merging and interleaving, with values that overlap those of INPUTS: lengths 0, 4, 9 and 12. */
    private static final List<List<Integer>> SECOND_SOURCES = Stream.of(0, 4, 9, 12)
            .map(n -> IntStream.range(0, n).map(i -> (i * 3 + 1) % 4).boxed().toList())
            .toList();

    /** A non-commutative fold, so that the order in which merge folds elements shows in the result. */
    private static String fold(String soFar, Integer element) {
        return soFar + element + ";";
    }

    /** A selector, named for test names, made afresh for each run because selectors may be stateful. */
    private record SelectorSource(String name, Supplier<ListSelector<Integer>> make) {
        @Override
        public String toString() {
            return name;
        }
    }

    /**
     * Takes this stream's element on every third call and other's on the rest, falling back to whichever side
     * remains. Stateful, so it shows whether the selector is called the same number of times in the same order.
     * A lambda for {@code Integer} elements, which a {@link ListSelector} may be.
     */
    private static ListSelector<Integer> oneInThree() {
        int[] calls = {0};
        return options -> {
            int preferred = calls[0]++ % 3 == 0 ? 0 : 1;
            return options.get(preferred) != null ? preferred : 1 - preferred;
        };
    }

    private static final List<SelectorSource> SELECTORS = List.of(
            new SelectorSource("roundRobin", Selectors::roundRobin),
            new SelectorSource("takeMin", Selectors::takeMin),
            new SelectorSource("takeMax", Selectors::takeMax),
            new SelectorSource("oneInThree", StreamGatherersTest::oneInThree));

    private record InterleaveCase(SelectorSource selector, List<Integer> other) {
        @Override
        public String toString() {
            return other + ", " + selector;
        }
    }

    private static final List<InterleaveCase> INTERLEAVE_CASES = SELECTORS.stream()
            .flatMap(selector -> SECOND_SOURCES.stream().map(other -> new InterleaveCase(selector, other)))
            .toList();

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

                .addForEach("mergeWith(Iterable)", SECOND_SOURCES,
                        (s, other) -> StreamUtils.merge(() -> "", StreamGatherersTest::fold, s, other.stream()),
                        other -> StreamGatherers.mergeWith(other, () -> "", StreamGatherersTest::fold))
                .addForEachFresh("mergeWith(Stream)", SECOND_SOURCES,
                        (s, other) -> StreamUtils.merge(() -> "", StreamGatherersTest::fold, s, other.stream()),
                        other -> StreamGatherers.mergeWith(other.stream(), () -> "", StreamGatherersTest::fold))
                .addForEach("mergeToListWith(Iterable)", SECOND_SOURCES,
                        (s, other) -> StreamUtils.mergeToList(s, other.stream()),
                        StreamGatherers::mergeToListWith)
                .addForEachFresh("mergeToListWith(Stream)", SECOND_SOURCES,
                        (s, other) -> StreamUtils.mergeToList(s, other.stream()),
                        other -> StreamGatherers.mergeToListWith(other.stream()))

                // Fresh gatherers even for Iterable: each run needs a fresh selector on both sides.
                .addForEachFresh("interleaveWith(Iterable)", INTERLEAVE_CASES,
                        (s, c) -> StreamUtils.interleaveBy(c.selector().make().get(), s, c.other().stream()),
                        c -> StreamGatherers.interleaveWith(c.other(), c.selector().make().get()))
                .addForEachFresh("interleaveWith(Stream)", INTERLEAVE_CASES,
                        (s, c) -> StreamUtils.interleaveBy(c.selector().make().get(), s, c.other().stream()),
                        c -> StreamGatherers.interleaveWith(c.other().stream(), c.selector().make().get()))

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

    // ---------------------------------------------------------------- merging

    @Test
    void mergeWithStopsPullingAnInfiniteStreamUnderLimit() {
        var pulled = new AtomicInteger();
        var other = new CountingIterable<>(List.of(10, 11));

        var merged = Stream.iterate(0, i -> i + 1)
                .peek(_ -> pulled.incrementAndGet())
                .gather(StreamGatherers.mergeToListWith(other))
                .limit(4)
                .toList();

        assertThat(merged, contains(List.of(0, 10), List.of(1, 11), List.of(2), List.of(3)));
        assertThat(pulled.get(), equalTo(4));
        assertThat(other.taken.get(), equalTo(2));
    }

    @Test
    void mergeWithDrainsAnInfiniteOtherUnderLimit() {
        var taken = new AtomicInteger();

        var merged = Stream.of(0, 1)
                .gather(StreamGatherers.mergeWith(
                        Stream.iterate(10, i -> i + 1).peek(_ -> taken.incrementAndGet()),
                        () -> 0, Integer::sum))
                .limit(5)
                .toList();

        assertThat(merged, contains(10, 12, 12, 13, 14));
        assertThat(taken.get(), equalTo(5));
    }

    @Test
    void mergeWithStopsDrainingOtherWhenDownstreamStops() {
        var other = new CountingIterable<>(IntStream.range(10, 20).boxed().toList());
        var units = new AtomicInteger();

        var merged = Stream.of(0, 1)
                .gather(StreamGatherers.mergeWith(other, () -> {
                    units.incrementAndGet();
                    return "";
                }, StreamGatherersTest::fold))
                .limit(4)
                .toList();

        assertThat(merged, contains("0;10;", "1;11;", "12;", "13;"));
        assertThat(other.taken.get(), equalTo(4));
        assertThat(units.get(), equalTo(4));
    }

    /** Elements pulled from the first and second source, and the output, for one run under {@code limit}. */
    private record Pulls(int first, int second, List<?> output) {
    }

    private static Pulls mergePulls(boolean gatherer, int firstLength, int secondLength, int limit) {
        var first = new AtomicInteger();
        var second = new AtomicInteger();
        Stream<Integer> firstSource = IntStream.range(0, firstLength).boxed().peek(_ -> first.incrementAndGet());
        Stream<Integer> secondSource = IntStream.range(10, 10 + secondLength).boxed().peek(_ -> second.incrementAndGet());
        List<List<Integer>> output = (gatherer
                ? firstSource.gather(StreamGatherers.mergeToListWith(secondSource))
                : StreamUtils.mergeToList(firstSource, secondSource))
                .limit(limit)
                .toList();
        return new Pulls(first.get(), second.get(), output);
    }

    @Test
    void mergeWithPullsAsManyElementsAsStreamUtilsMerge() {
        for (int firstLength = 0; firstLength <= 4; firstLength++) {
            for (int secondLength = 0; secondLength <= 4; secondLength++) {
                for (int limit = 0; limit <= 5; limit++) {
                    assertThat("lengths " + firstLength + ", " + secondLength + ", limit " + limit,
                            mergePulls(true, firstLength, secondLength, limit),
                            equalTo(mergePulls(false, firstLength, secondLength, limit)));
                }
            }
        }
    }

    @Test
    void mergeWithIterableCanBeReused() {
        var other = new CountingIterable<>(List.of(10, 11));
        Gatherer<Integer, ?, List<Integer>> merging = StreamGatherers.mergeToListWith(other);

        assertThat(Stream.of(1).gather(merging).toList(), contains(List.of(1, 10), List.of(11)));
        assertThat(Stream.of(2, 3, 4).gather(merging).toList(), contains(List.of(2, 10), List.of(3, 11), List.of(4)));
        assertThat(other.taken.get(), equalTo(4));
    }

    @Test
    void mergeWithStreamCanBeUsedOnlyOnce() {
        Gatherer<Integer, ?, Integer> merging = StreamGatherers.mergeWith(Stream.of(10), () -> 0, Integer::sum);

        assertThat(Stream.of(1, 2).gather(merging).toList(), contains(11, 2));
        assertThrows(IllegalStateException.class, () -> Stream.of(3).gather(merging).toList());

        Gatherer<Integer, ?, List<Integer>> toLists = StreamGatherers.mergeToListWith(Stream.of(10));
        assertThat(Stream.of(1).gather(toLists).toList(), contains(List.of(1, 10)));
        assertThrows(IllegalStateException.class, () -> Stream.of(3).gather(toLists).toList());
    }

    @Test
    void mergeWithMergesNullsOnEitherSide() {
        List<Integer> first = Arrays.asList(1, null);
        List<Integer> second = Arrays.asList(null, 2, null);

        var merged = first.stream().gather(StreamGatherers.mergeToListWith(second)).toList();

        assertThat(merged, equalTo(List.of(Arrays.asList(1, null), Arrays.asList(null, 2), Collections.singletonList(null))));
        assertThat(merged, equalTo(StreamUtils.mergeToList(first.stream(), second.stream()).toList()));
        assertThat(first.stream().gather(StreamGatherers.mergeWith(second, () -> "", StreamGatherersTest::fold)).toList(),
                contains("1;null;", "null;2;", "null;"));
    }

    @Test
    void mergeToListWithEmitsUnmodifiableLists() {
        var merged = Stream.of(1).gather(StreamGatherers.mergeToListWith(List.of(2))).toList();

        assertThat(merged, contains(List.of(1, 2)));
        assertThrows(UnsupportedOperationException.class, () -> merged.getFirst().add(3));
    }

    @Test
    void mergeWithRejectsNullArguments() {
        BiFunction<Integer, Integer, Integer> sum = Integer::sum;
        Supplier<Integer> zero = () -> 0;

        assertThat(assertThrows(NullPointerException.class,
                () -> StreamGatherers.mergeWith((Iterable<Integer>) null, zero, sum)).getMessage(),
                equalTo("other must not be null"));
        assertThat(assertThrows(NullPointerException.class,
                () -> StreamGatherers.mergeWith((Stream<Integer>) null, zero, sum)).getMessage(),
                equalTo("other must not be null"));
        assertThat(assertThrows(NullPointerException.class,
                () -> StreamGatherers.mergeWith(List.of(1), null, sum)).getMessage(),
                equalTo("unitSupplier must not be null"));
        assertThat(assertThrows(NullPointerException.class,
                () -> StreamGatherers.mergeWith(Stream.of(1), zero, null)).getMessage(),
                equalTo("merger must not be null"));
        assertThat(assertThrows(NullPointerException.class,
                () -> StreamGatherers.mergeToListWith((Iterable<Integer>) null)).getMessage(),
                equalTo("other must not be null"));
        assertThat(assertThrows(NullPointerException.class,
                () -> StreamGatherers.mergeToListWith((Stream<Integer>) null)).getMessage(),
                equalTo("other must not be null"));
    }

    // ---------------------------------------------------------------- interleaving

    private static Pulls interleavePulls(boolean gatherer, Stream<Integer> firstSource, Stream<Integer> secondSource, int limit) {
        var first = new AtomicInteger();
        var second = new AtomicInteger();
        Stream<Integer> firstCounted = firstSource.peek(_ -> first.incrementAndGet());
        Stream<Integer> secondCounted = secondSource.peek(_ -> second.incrementAndGet());
        List<Integer> output = (gatherer
                ? firstCounted.gather(StreamGatherers.interleaveWith(secondCounted, Selectors.roundRobin()))
                : StreamUtils.interleaveBy(Selectors.<Integer>roundRobin(), firstCounted, secondCounted))
                .limit(limit)
                .toList();
        return new Pulls(first.get(), second.get(), output);
    }

    @Test
    void interleaveWithStopsPullingAnInfiniteStreamUnderLimit() {
        var gathered = interleavePulls(true, Stream.iterate(0, i -> i + 1), Stream.of(10, 11), 6);
        var classic = interleavePulls(false, Stream.iterate(0, i -> i + 1), Stream.of(10, 11), 6);

        assertThat(gathered.output(), contains(0, 10, 1, 11, 2, 3));
        assertThat(gathered.output(), equalTo(classic.output()));
        // StreamUtils reads 4 after passing on 3; the gatherer does not.
        assertThat(gathered.first(), equalTo(4));
        assertThat(classic.first(), equalTo(5));
        assertThat(gathered.second(), equalTo(2));
        assertThat(classic.second(), equalTo(2));
    }

    @Test
    void interleaveWithDrainsAnInfiniteOtherUnderLimit() {
        var gathered = interleavePulls(true, Stream.of(0, 1), Stream.iterate(10, i -> i + 1), 5);
        var classic = interleavePulls(false, Stream.of(0, 1), Stream.iterate(10, i -> i + 1), 5);

        assertThat(gathered.output(), contains(0, 10, 1, 11, 12));
        assertThat(gathered.output(), equalTo(classic.output()));
        assertThat(gathered.first(), equalTo(2));
        assertThat(classic.first(), equalTo(2));
        // StreamUtils reads 13 after passing on 12; the gatherer does not.
        assertThat(gathered.second(), equalTo(3));
        assertThat(classic.second(), equalTo(4));
    }

    @Test
    void interleaveWithStopsDrainingOtherWhenDownstreamStops() {
        var other = new CountingIterable<>(IntStream.range(10, 20).boxed().toList());
        List<String> calls = new ArrayList<>();

        var interleaved = Stream.of(1)
                .gather(StreamGatherers.interleaveWith(other, recording(Selectors.<Integer>roundRobin(), calls)))
                .limit(4)
                .toList();

        assertThat(interleaved, contains(1, 10, 11, 12));
        assertThat(other.taken.get(), equalTo(3));
        assertThat(calls, contains("[1, 10] -> 0", "[null, 10] -> 1", "[null, 11] -> 1", "[null, 12] -> 1"));
    }

    @Test
    void interleaveWithPullsAsManyElementsAsStreamUtilsInterleaveByUntilDownstreamStops() {
        for (int firstLength = 0; firstLength <= 4; firstLength++) {
            for (int secondLength = 0; secondLength <= 4; secondLength++) {
                for (int limit = 0; limit <= 9; limit++) {
                    String name = "lengths " + firstLength + ", " + secondLength + ", limit " + limit;
                    var gathered = interleavePulls(true, IntStream.range(0, firstLength).boxed(),
                            IntStream.range(10, 10 + secondLength).boxed(), limit);
                    var classic = interleavePulls(false, IntStream.range(0, firstLength).boxed(),
                            IntStream.range(10, 10 + secondLength).boxed(), limit);
                    assertThat(name, gathered.output(), equalTo(classic.output()));
                    if (limit > firstLength + secondLength) {
                        // Every element is passed on and downstream never stops it: the same reads.
                        assertThat(name, gathered, equalTo(classic));
                    } else if (limit > 0) {
                        // Downstream stopped at the last element: StreamUtils has read one more from the side that
                        // supplied it, if that side had one left.
                        long passedOnFromFirst = gathered.output().stream().filter(i -> (Integer) i < 10).count();
                        long passedOnFromSecond = limit - passedOnFromFirst;
                        boolean lastFromFirst = (Integer) gathered.output().getLast() < 10;
                        int firstExtra = lastFromFirst && passedOnFromFirst < firstLength ? 1 : 0;
                        int secondExtra = !lastFromFirst && passedOnFromSecond < secondLength ? 1 : 0;
                        assertThat(name, gathered.first(), equalTo(classic.first() - firstExtra));
                        assertThat(name, gathered.second(), equalTo(classic.second() - secondExtra));
                    }
                }
            }
        }
    }

    @Test
    void interleaveWithShowsTheSelectorTheSameOptionsAsStreamUtilsInterleaveBy() {
        int legacyComparisons = 0;
        for (List<Integer> input : INPUTS) {
            for (List<Integer> other : SECOND_SOURCES) {
                for (SelectorSource selector : SELECTORS) {
                    List<String> gatheredCalls = new ArrayList<>();
                    List<String> classicCalls = new ArrayList<>();
                    var gathered = input.stream()
                            .gather(StreamGatherers.interleaveWith(other, recording(selector.make().get(), gatheredCalls)))
                            .toList();
                    var classic = StreamUtils.interleaveBy(recording(selector.make().get(), classicCalls),
                            input.stream(), other.stream()).toList();
                    String name = input + ", " + other + ", " + selector;
                    assertThat(name, gathered, equalTo(classic));
                    assertThat(name, gatheredCalls, equalTo(classicCalls));

                    // The ready-made selectors also work with the array-based StreamUtils.interleave: same calls again.
                    if (selector.make().get() instanceof Selector<Integer> fresh) {
                        List<String> legacyCalls = new ArrayList<>();
                        var legacy = StreamUtils.interleave(recordingArrays(fresh, legacyCalls),
                                input.stream(), other.stream()).toList();
                        assertThat(name, legacy, equalTo(classic));
                        assertThat(name, legacyCalls, equalTo(classicCalls));
                        legacyComparisons++;
                    }
                }
            }
        }
        assertThat(legacyComparisons, equalTo(INPUTS.size() * SECOND_SOURCES.size() * 3));
    }

    private static ListSelector<Integer> recording(ListSelector<Integer> selector, List<String> calls) {
        return options -> {
            int selected = selector.select(options);
            calls.add(options + " -> " + selected);
            return selected;
        };
    }

    private static <T> Selector<T> recordingArrays(Selector<T> selector, List<String> calls) {
        return options -> {
            int selected = selector.apply(options);
            calls.add(Arrays.toString(options) + " -> " + selected);
            return selected;
        };
    }

    @Test
    void interleaveWithIterableCanBeReusedWithAStatelessSelector() {
        var other = new CountingIterable<>(List.of(10, 11));
        Gatherer<Integer, ?, Integer> interleaving = StreamGatherers.interleaveWith(other, takeOtherFirst());

        assertThat(Stream.of(1, 2).gather(interleaving).toList(), contains(10, 11, 1, 2));
        assertThat(Stream.of(3).gather(interleaving).toList(), contains(10, 11, 3));
        assertThat(other.taken.get(), equalTo(4));
    }

    private static ListSelector<Integer> takeOtherFirst() {
        return options -> options.get(1) != null ? 1 : 0;
    }

    @Test
    void interleaveWithAcceptsASelectorLambdaForTheElementType() {
        ListSelector<Integer> smallerFirst = options -> options.get(1) == null
                || (options.get(0) != null && options.get(0) < options.get(1)) ? 0 : 1;

        assertThat(Stream.of(1, 4, 6).gather(StreamGatherers.interleaveWith(List.of(2, 3, 5), smallerFirst)).toList(),
                contains(1, 2, 3, 4, 5, 6));
        assertThat(Stream.of(1, 4, 6).gather(StreamGatherers.interleaveWith(Stream.of(2, 3, 5), smallerFirst)).toList(),
                contains(1, 2, 3, 4, 5, 6));
        assertThat(Stream.of("a", "bbb").gather(StreamGatherers.interleaveWith(List.of("cc"),
                        options -> options.get(1) != null && (options.get(0) == null || options.get(1).length() < options.get(0).length()) ? 1 : 0))
                .toList(), contains("a", "cc", "bbb"));
    }

    @Test
    void interleaveWithGivesTheSelectorAnUnmodifiableSnapshotItCanKeep() {
        List<List<Integer>> seen = new ArrayList<>();
        List<String> modified = new ArrayList<>();
        ListSelector<Integer> roundRobin = Selectors.roundRobin();
        ListSelector<Integer> keeping = options -> {
            seen.add(options);
            try {
                options.set(0, 99);
                modified.add(options.toString());
            } catch (UnsupportedOperationException expected) {
                // as it should be
            }
            return roundRobin.select(options);
        };

        assertThat(Stream.of(1, 2).gather(StreamGatherers.interleaveWith(List.of(10), keeping)).toList(), contains(1, 10, 2));
        assertThat(seen, contains(Arrays.asList(1, 10), Arrays.asList(2, 10), Arrays.asList(2, null)));
        assertThat(modified, is(empty()));
    }

    @Test
    void interleaveWithRejectsTheIndexOfAMissingOrFinishedSideAsStreamUtilsInterleaveByDoes() {
        ListSelector<Integer> two = options -> 2;
        assertThat(assertThrows(IndexOutOfBoundsException.class,
                () -> Stream.of(1).gather(StreamGatherers.interleaveWith(List.of(2), two)).toList()).getMessage(),
                equalTo(assertThrows(IndexOutOfBoundsException.class,
                        () -> StreamUtils.interleaveBy(two, Stream.of(1), Stream.of(2)).toList()).getMessage()));

        // Always 1: other runs out after one element, and the selector chooses it again.
        ListSelector<Integer> one = options -> 1;
        assertThat(assertThrows(IllegalStateException.class,
                () -> Stream.of(1).gather(StreamGatherers.interleaveWith(List.of(2), one)).toList()).getMessage(),
                equalTo(assertThrows(IllegalStateException.class,
                        () -> StreamUtils.interleaveBy(one, Stream.of(1), Stream.of(2)).toList()).getMessage()));

        // Always 0: this stream runs out, and the selector chooses it again.
        ListSelector<Integer> zero = options -> 0;
        assertThat(assertThrows(IllegalStateException.class,
                () -> Stream.of(1).gather(StreamGatherers.interleaveWith(List.of(2), zero)).toList()).getMessage(),
                equalTo(assertThrows(IllegalStateException.class,
                        () -> StreamUtils.interleaveBy(zero, Stream.of(1), Stream.of(2)).toList()).getMessage()));
    }

    @Test
    void interleaveWithStreamCanBeUsedOnlyOnce() {
        Gatherer<Integer, ?, Integer> interleaving = StreamGatherers.interleaveWith(Stream.of(10), Selectors.roundRobin());

        assertThat(Stream.of(1, 2).gather(interleaving).toList(), contains(1, 10, 2));
        assertThrows(IllegalStateException.class, () -> Stream.of(3).gather(interleaving).toList());
    }

    @Test
    void interleaveWithTakesANullElementAsTheEndOfItsSide() {
        var pulled = new AtomicInteger();
        List<Integer> first = Arrays.asList(1, null, 3);
        List<Integer> second = List.of(10, 11, 12);

        var interleaved = first.stream()
                .peek(_ -> pulled.incrementAndGet())
                .gather(StreamGatherers.interleaveWith(second, Selectors.roundRobin()))
                .toList();

        assertThat(interleaved, contains(1, 10, 11, 12));
        assertThat(interleaved, equalTo(StreamUtils.interleaveBy(Selectors.<Integer>roundRobin(),
                first.stream(), second.stream()).toList()));
        // 3 is never read.
        assertThat(pulled.get(), equalTo(2));

        List<Integer> nullInOther = Arrays.asList(10, null, 12);
        var otherCut = Stream.of(1, 2, 3)
                .gather(StreamGatherers.interleaveWith(nullInOther, Selectors.roundRobin()))
                .toList();
        assertThat(otherCut, contains(1, 10, 2, 3));
        assertThat(otherCut, equalTo(StreamUtils.interleaveBy(Selectors.<Integer>roundRobin(),
                Stream.of(1, 2, 3), nullInOther.stream()).toList()));

        List<Integer> leadingNull = Arrays.asList(null, 2);
        assertThat(leadingNull.stream().gather(StreamGatherers.interleaveWith(List.of(10), Selectors.roundRobin())).toList(),
                contains(10));
    }

    @Test
    void interleaveWithRejectsNullArguments() {
        Selector<Integer> roundRobin = Selectors.roundRobin();

        assertThat(assertThrows(NullPointerException.class,
                () -> StreamGatherers.interleaveWith((Iterable<Integer>) null, roundRobin)).getMessage(),
                equalTo("other must not be null"));
        assertThat(assertThrows(NullPointerException.class,
                () -> StreamGatherers.interleaveWith((Stream<Integer>) null, roundRobin)).getMessage(),
                equalTo("other must not be null"));
        assertThat(assertThrows(NullPointerException.class,
                () -> StreamGatherers.<Integer>interleaveWith(List.of(1), null)).getMessage(),
                equalTo("selector must not be null"));
        assertThat(assertThrows(NullPointerException.class,
                () -> StreamGatherers.<Integer>interleaveWith(Stream.of(1), null)).getMessage(),
                equalTo("selector must not be null"));
    }
}
