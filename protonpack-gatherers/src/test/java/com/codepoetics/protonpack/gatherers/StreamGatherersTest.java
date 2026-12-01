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
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Gatherer;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertThrows;

class StreamGatherersTest {

    /** Inputs with runs, repeats and nulls-free variety; lengths 0 to 9. */
    private static final List<List<Integer>> INPUTS = IntStream.rangeClosed(0, 9)
            .mapToObj(n -> IntStream.range(0, n).map(i -> (i * 7 + n) % 4).boxed().toList())
            .toList();

    private static final List<Predicate<Integer>> CONDITIONS = List.of(
            i -> i < 2, i -> i == 3, i -> i % 2 == 0, _ -> true, _ -> false);

    /** Each case: same output from the gatherer as from the StreamUtils method it mirrors. */
    private record Case<R>(String name,
                           Function<Stream<Integer>, Stream<R>> classic,
                           Gatherer<Integer, ?, R> gatherer) {

        DynamicTest on(List<Integer> input) {
            return DynamicTest.dynamicTest(name + " on " + input, () -> assertThat(
                    input.stream().gather(gatherer).toList(),
                    equalTo(classic.apply(input.stream()).toList())));
        }
    }

    @TestFactory
    Stream<DynamicTest> gatherersMatchStreamUtils() {
        List<Case<?>> cases = new ArrayList<>();

        for (int c = 0; c < CONDITIONS.size(); c++) {
            var condition = CONDITIONS.get(c);
            cases.add(new Case<>("takeWhileInclusive#" + c, s -> StreamUtils.takeWhileInclusive(s, condition), StreamGatherers.takeWhileInclusive(condition)));
            cases.add(new Case<>("takeUntil#" + c, s -> StreamUtils.takeUntil(s, condition), StreamGatherers.takeUntil(condition)));
            cases.add(new Case<>("takeUntilInclusive#" + c, s -> StreamUtils.takeUntilInclusive(s, condition), StreamGatherers.takeUntilInclusive(condition)));
            cases.add(new Case<>("skipWhileInclusive#" + c, s -> StreamUtils.skipWhileInclusive(s, condition), StreamGatherers.skipWhileInclusive(condition)));
            cases.add(new Case<>("skipUntil#" + c, s -> StreamUtils.skipUntil(s, condition), StreamGatherers.skipUntil(condition)));
            cases.add(new Case<>("skipUntilInclusive#" + c, s -> StreamUtils.skipUntilInclusive(s, condition), StreamGatherers.skipUntilInclusive(condition)));
        }

        for (int size = 1; size <= 4; size++) {
            for (int skip = 1; skip <= 5; skip++) {
                for (boolean lesser : new boolean[] {false, true}) {
                    int sz = size, sk = skip;
                    cases.add(new Case<>("windowed(%d,%d,%b)".formatted(size, skip, lesser),
                            s -> StreamUtils.windowed(s, sz, sk, lesser), StreamGatherers.windowed(size, skip, lesser)));
                }
            }
            int sz = size;
            cases.add(new Case<>("aggregateOnListCondition(size<" + size + ")",
                    s -> StreamUtils.aggregateOnListCondition(s, (list, _) -> list.size() < sz),
                    StreamGatherers.aggregateOnListCondition((list, _) -> list.size() < sz)));
        }

        cases.add(new Case<>("aggregate(<=)", s -> StreamUtils.aggregate(s, (a, b) -> a <= b), StreamGatherers.aggregate((a, b) -> a <= b)));
        cases.add(new Case<>("groupRuns()", StreamUtils::groupRuns, StreamGatherers.groupRuns()));
        cases.add(new Case<>("groupRuns(parity)",
                s -> StreamUtils.groupRuns(s, Comparator.comparingInt(i -> i % 2)),
                StreamGatherers.groupRuns(Comparator.comparingInt(i -> i % 2))));
        cases.add(new Case<>("zipWithIndex", StreamUtils::zipWithIndex, StreamGatherers.zipWithIndex()));

        StateMachine<Integer, Integer, Integer> runningTotalUntilOverTen = StateMachine.create(
                () -> 0,
                (total, i) -> Transition.to(total + i, total + i),
                total -> total > 10,
                total -> Stream.of(-total));
        cases.add(new Case<>("stateful(runningTotal)",
                s -> Statefully.transform(s, runningTotalUntilOverTen), StreamGatherers.stateful(runningTotalUntilOverTen)));

        return cases.stream().flatMap(c -> INPUTS.stream().map(c::on));
    }

    @Test
    void windowsMayContainNulls() {
        List<Integer> withNull = new ArrayList<>();
        withNull.add(1);
        withNull.add(null);
        withNull.add(3);

        var windows = withNull.stream().gather(StreamGatherers.windowed(2)).toList();

        assertThat(windows, equalTo(List.of(
                java.util.Arrays.asList(1, null),
                java.util.Arrays.asList(null, 3))));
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
                .gather(java.util.stream.Gatherers.windowFixed(2))
                .toList();

        assertThat(result, contains(List.of(7, 8), List.of(1, 2)));
        assertThat(Stream.<Integer>empty().gather(StreamGatherers.groupRuns()).toList(), empty());
    }
}
