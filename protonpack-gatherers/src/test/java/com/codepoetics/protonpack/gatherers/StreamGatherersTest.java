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
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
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

    /**
     * Pairs of a StreamUtils operation and the gatherer that should mirror it, each becoming one test per input:
     * the gatherer must produce the same list as the StreamUtils method.
     */
    private static final class CaseList {

        private record Case<R>(String name,
                               Function<Stream<Integer>, Stream<R>> classic,
                               Gatherer<Integer, ?, R> gatherer) {

            DynamicTest on(List<Integer> input) {
                return DynamicTest.dynamicTest(name + " on " + input, () -> assertThat(
                        input.stream().gather(gatherer).toList(),
                        equalTo(classic.apply(input.stream()).toList())));
            }
        }

        private final List<Case<?>> cases = new ArrayList<>();

        /** Adds one case. */
        <R> CaseList add(String name,
                         Function<Stream<Integer>, Stream<R>> classic,
                         Gatherer<Integer, ?, R> gatherer) {
            cases.add(new Case<>(name, classic, gatherer));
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
}
