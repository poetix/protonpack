package com.codepoetics.protonpack;

import com.codepoetics.protonpack.selectors.ListSelector;
import com.codepoetics.protonpack.selectors.Selector;
import com.codepoetics.protonpack.selectors.Selectors;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class InterleaveByTest {

    // ---------------------------------------------------------------- issue #43

    @Test
    void aSelectorLambdaForAConcreteElementTypeWorks() {
        // The reproducer from issue #43, which fails with ClassCastException when passed to interleave.
        Stream<String> interleaved = StreamUtils.interleaveBy(options -> options.get(0) == null ? 1 : 0, Stream.of("a"), Stream.of("b"));

        assertThat(interleaved.collect(Collectors.toList()), contains("a", "b"));
    }

    @Test
    void aSelectorVariableForAConcreteElementTypeWorks() {
        ListSelector<Integer> takeSmallest = options -> {
            int best = -1;
            for (int i = 0; i < options.size(); i++) {
                Integer option = options.get(i);
                if (option != null && (best < 0 || option < options.get(best))) {
                    best = i;
                }
            }
            return best;
        };

        assertThat(StreamUtils.interleaveBy(takeSmallest, Stream.of(1, 4, 6), Stream.of(2, 3, 5)).collect(Collectors.toList()),
                contains(1, 2, 3, 4, 5, 6));
        assertThat(StreamUtils.interleaveBy(takeSmallest, Arrays.asList(Stream.of(1, 4, 6), Stream.of(2, 3, 5))).collect(Collectors.toList()),
                contains(1, 2, 3, 4, 5, 6));
    }

    @Test
    void aSelectorForASupertypeCanBeUsed() {
        ListSelector<Number> preferSecond = options -> options.get(1) != null ? 1 : 0;
        Stream<Integer> interleaved = StreamUtils.interleaveBy(preferSecond, Stream.of(1, 2), Stream.of(10, 11));

        assertThat(interleaved.collect(Collectors.toList()), contains(10, 11, 1, 2));
    }

    // ---------------------------------------------------------------- parity with interleave

    private static final class Named<T> {
        final String name;
        final T value;

        Named(String name, T value) {
            this.name = name;
            this.value = value;
        }
    }

    private static final List<Named<Supplier<Selector<Integer>>>> SELECTORS = Arrays.asList(
            new Named<>("roundRobin", Selectors::roundRobin),
            new Named<>("takeMin", Selectors::takeMin),
            new Named<>("takeMax", Selectors::takeMax),
            new Named<>("takeMin(comparator)", () -> Selectors.takeMin(Comparator.comparing((Integer i) -> i % 3))),
            new Named<>("takeMax(comparator)", () -> Selectors.takeMax(Comparator.comparing((Integer i) -> i % 3))));

    private static final List<List<List<Integer>>> SOURCE_SETS = Arrays.asList(
            Arrays.asList(Arrays.asList(1, 5, 9), Arrays.asList(2, 3, 8, 10, 11), Arrays.asList(0, 4)),
            Arrays.asList(Collections.emptyList(), Arrays.asList(7, 3, 1)),
            Arrays.asList(Arrays.asList(4, 2), Collections.emptyList()),
            Arrays.asList(Collections.emptyList(), Collections.emptyList()),
            Arrays.asList(Arrays.asList(6, 2, 9, 4)),
            Arrays.asList(Arrays.asList(1, 2, 3), Arrays.asList(1, 2, 3), Collections.emptyList(), Arrays.asList(3, 2, 1)));

    private static List<Stream<Integer>> streams(List<List<Integer>> sources) {
        return sources.stream().map(List::stream).collect(Collectors.toList());
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Stream<Integer>[] streamArray(List<List<Integer>> sources) {
        return streams(sources).toArray(new Stream[0]);
    }

    @TestFactory
    Stream<DynamicTest> interleaveByGivesTheSameOutputAsInterleaveWithTheBuiltInSelectors() {
        return SELECTORS.stream().flatMap(selector -> SOURCE_SETS.stream().map(sources ->
                DynamicTest.dynamicTest(selector.name + " over " + sources, () -> {
                    List<Integer> classic = StreamUtils.interleave(selector.value.get(), streamArray(sources)).collect(Collectors.toList());
                    List<Integer> classicList = StreamUtils.interleave(selector.value.get(), streams(sources)).collect(Collectors.toList());
                    List<Integer> byArray = StreamUtils.interleaveBy(selector.value.get(), streamArray(sources)).collect(Collectors.toList());
                    List<Integer> byList = StreamUtils.interleaveBy(selector.value.get(), streams(sources)).collect(Collectors.toList());

                    assertThat(classicList, equalTo(classic));
                    assertThat(byArray, equalTo(classic));
                    assertThat(byList, equalTo(classic));
                    assertThat(byArray.size(), is(sources.stream().mapToInt(List::size).sum()));
                })));
    }

    @Test
    void theBuiltInSelectorsWorkWithInterleaveBy() {
        assertThat(StreamUtils.interleaveBy(Selectors.roundRobin(), Stream.of("a", "b", "c"), Stream.of("1", "2")).collect(Collectors.toList()),
                contains("a", "1", "b", "2", "c"));
        assertThat(StreamUtils.interleaveBy(Selectors.takeMin(), Stream.of(1, 4), Stream.of(2, 3)).collect(Collectors.toList()),
                contains(1, 2, 3, 4));
        assertThat(StreamUtils.interleaveBy(Selectors.takeMax(), Stream.of(4, 1), Stream.of(3, 2)).collect(Collectors.toList()),
                contains(4, 3, 2, 1));
    }

    // ---------------------------------------------------------------- the list given to the selector

    @Test
    void theSelectorIsGivenASnapshotItCanKeep() {
        List<List<Integer>> seen = new ArrayList<>();
        Selector<Integer> roundRobin = Selectors.roundRobin();
        ListSelector<Integer> keeping = options -> {
            seen.add(options);
            return roundRobin.select(options);
        };

        List<Integer> interleaved = StreamUtils.interleaveBy(keeping, Stream.of(1, 2), Stream.of(10)).collect(Collectors.toList());

        assertThat(interleaved, contains(1, 10, 2));
        assertThat(seen, contains(
                Arrays.asList(1, 10),
                Arrays.asList(2, 10),
                Arrays.asList(2, null)));
        assertThat("each call is given a new list", seen.get(0), not(sameInstance(seen.get(1))));
    }

    @Test
    void theListGivenToTheSelectorIsUnmodifiable() {
        List<String> failures = new ArrayList<>();
        ListSelector<Integer> meddling = options -> {
            List<Runnable> attempts = Arrays.asList(
                    () -> options.set(0, 99),
                    () -> options.add(99),
                    () -> options.remove(0),
                    options::clear,
                    () -> options.replaceAll(i -> 99),
                    () -> options.sort(null));
            for (Runnable attempt : attempts) {
                try {
                    attempt.run();
                    failures.add("modified " + options);
                } catch (UnsupportedOperationException expected) {
                    // as it should be
                }
            }
            return options.get(0) != null ? 0 : 1;
        };

        assertThat(StreamUtils.interleaveBy(meddling, Stream.of(2, 1), Stream.of(3)).collect(Collectors.toList()), contains(2, 1, 3));
        assertThat(failures, is(empty()));
    }

    // ---------------------------------------------------------------- stream behaviour

    @Test
    void aNullElementEndsItsStream() {
        Stream<Integer> withNull = Arrays.asList(1, null, 3).stream();

        assertThat(StreamUtils.interleaveBy(Selectors.roundRobin(), withNull, Stream.of(10, 11, 12)).collect(Collectors.toList()),
                contains(1, 10, 11, 12));
        assertThat(StreamUtils.interleaveBy(Selectors.<Integer>roundRobin(), Stream.of(10, 11, 12), Arrays.asList(null, 2).stream()).collect(Collectors.toList()),
                contains(10, 11, 12));
    }

    @Test
    void anInterleavingOfNoStreamsIsEmpty() {
        assertThat(StreamUtils.interleaveBy(Selectors.<Integer>roundRobin()).collect(Collectors.toList()), is(empty()));
        assertThat(StreamUtils.interleaveBy(Selectors.<Integer>roundRobin(), Collections.<Stream<Integer>>emptyList()).collect(Collectors.toList()), is(empty()));
    }

    @Test
    void closingTheInterleavedStreamClosesEverySource() {
        AtomicInteger closes = new AtomicInteger();
        StreamUtils.interleaveBy(Selectors.roundRobin(),
                Stream.of(1).onClose(closes::incrementAndGet),
                Stream.of(2).onClose(closes::incrementAndGet),
                Stream.<Integer>empty().onClose(closes::incrementAndGet)).close();
        assertThat(closes.get(), is(3));

        StreamUtils.interleaveBy(Selectors.roundRobin(), Arrays.asList(
                Stream.of(1).onClose(closes::incrementAndGet),
                Stream.of(2).onClose(closes::incrementAndGet))).close();
        assertThat(closes.get(), is(5));
    }

    @Test
    void closingRunsEveryCloseHandlerEvenIfOneFails() {
        AtomicInteger closes = new AtomicInteger();
        Stream<Integer> interleaved = StreamUtils.interleaveBy(Selectors.roundRobin(),
                Stream.of(1).onClose(() -> {
                    throw new IllegalStateException("first");
                }),
                Stream.of(2).onClose(closes::incrementAndGet));

        RuntimeException thrown = assertThrows(RuntimeException.class, interleaved::close);
        assertThat(thrown.getCause().getMessage(), is("first"));
        assertThat(closes.get(), is(1));
    }

    @Test
    void theInterleavedStreamIsSequential() {
        Stream<Integer> interleaved = StreamUtils.interleaveBy(Selectors.roundRobin(),
                Stream.of(1, 2, 3).parallel(), Stream.of(4, 5).parallel());
        Stream<Integer> fromList = StreamUtils.interleaveBy(Selectors.roundRobin(),
                Arrays.asList(Stream.of(1, 2, 3).parallel(), Stream.of(4, 5).parallel()));

        assertThat(interleaved.isParallel(), is(false));
        assertThat(fromList.isParallel(), is(false));
    }

    // ---------------------------------------------------------------- selectors that break the contract

    @Test
    void anIndexOutOfRangeFailsWithIndexOutOfBoundsException() {
        IndexOutOfBoundsException tooHigh = assertThrows(IndexOutOfBoundsException.class,
                () -> StreamUtils.<Integer>interleaveBy(options -> 2, Stream.of(1), Stream.of(2)).collect(Collectors.toList()));
        assertThat(tooHigh.getMessage(), is("selector returned index 2, but there are 2 streams"));

        assertThrows(IndexOutOfBoundsException.class,
                () -> StreamUtils.<Integer>interleaveBy(options -> -1, Arrays.asList(Stream.of(1), Stream.of(2))).collect(Collectors.toList()));
    }

    @Test
    void theIndexOfAStreamThatHasRunOutFailsWithIllegalStateException() {
        // Takes from stream 0 until it has run out, then asks for it once more.
        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> StreamUtils.<Integer>interleaveBy(options -> 0, Stream.of(1), Stream.of(2)).collect(Collectors.toList()));
        assertThat(thrown.getMessage(), is("selector returned index 0, but that stream has no more values"));
    }

    // ---------------------------------------------------------------- Selector as a ListSelector

    @Test
    void aSelectorBridgesToSelectThroughAnObjectArray() {
        List<Object> arrays = new ArrayList<>();
        Selector<Integer> recording = recordingFirstNonNull(arrays);

        assertThat(recording.select(Arrays.asList(null, 5)), is(1));
        assertThat(arrays.get(0).getClass(), equalTo(Object[].class));
        assertThrows(NullPointerException.class, () -> recording.select(null));
    }

    private static <T> Selector<T> recordingFirstNonNull(List<Object> arrays) {
        return options -> {
            arrays.add(options);
            int i = 0;
            while (options[i] == null) {
                i++;
            }
            return i;
        };
    }

    @Test
    void aSelectorLambdaForAConcreteElementTypeStillFailsThroughTheBridge() {
        // Selector.select passes apply an Object[], as interleave does; such selectors should be ListSelectors.
        Selector<String> concrete = options -> options[0] == null ? 1 : 0;

        assertThrows(ClassCastException.class,
                () -> StreamUtils.interleaveBy(concrete, Stream.of("a"), Stream.of("b")).collect(Collectors.toList()));
    }

    @Test
    void aFunctionCanBeAdaptedToAListSelector() {
        Function<List<String>, Integer> function = options -> options.get(0) == null ? 1 : 0;

        assertThat(StreamUtils.interleaveBy(function::apply, Stream.of("a"), Stream.of("b")).collect(Collectors.toList()), contains("a", "b"));
    }
}
