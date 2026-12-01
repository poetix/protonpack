package com.codepoetics.protonpack;

import com.codepoetics.protonpack.maps.MapStream;
import com.codepoetics.protonpack.stateful.TaggedValue;
import com.codepoetics.protonpack.stateful.Transition;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.instanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for API that exists only in the Java 17 artifact. The shared API contract is tested by
 * protonpack-jdk8's suite, which this module also runs.
 */
class ModernApiTest {

    @Test
    void indexedIsARecordWithBothAccessorStyles() {
        var indexed = Indexed.index(3, "c");

        assertThat(indexed, instanceOf(Record.class));
        assertThat(indexed.index(), equalTo(3L));
        assertThat(indexed.value(), equalTo("c"));
        assertThat(indexed, equalTo(new Indexed<>(3, "c")));
        assertThat(indexed.getIndex(), equalTo(indexed.index()));
        assertThat(indexed.getValue(), equalTo(indexed.value()));
        assertThat(indexed.toString(), equalTo("Indexed { index: 3, value: c }"));
    }

    @Test
    void taggedValueAndTransitionAreRecords() {
        var tagged = TaggedValue.of("state", 42);
        assertThat(tagged.tag(), equalTo(tagged.getTag()));
        assertThat(tagged.value(), equalTo(42));

        var transition = Transition.to("next", 1, 2, 3);
        assertThat(transition.newState(), equalTo("next"));
        assertThat(transition.outputs().toList(), contains(1, 2, 3));
    }

    @Test
    void seqIsSealedIntoEmptyAndPair() {
        Seq<Integer> seq = Seq.of(1, 2, 3);

        assertThat(sum(seq), equalTo(6));
        assertThat(seq, instanceOf(PairSeq.class));
        assertThat(Seq.empty(), instanceOf(EmptySeq.class));
        assertThat(Seq.empty(), equalTo(Seq.<String>empty()));
        assertThat(Seq.of(1, null, 3).toString(), equalTo("(1,null,3)"));
    }

    private static int sum(Seq<Integer> seq) {
        return seq instanceof PairSeq<Integer> pair ? pair.head() + sum(pair.tail()) : 0;
    }

    @Test
    void mapStreamTakeWhileAndDropWhileStayMapStreams() {
        Map<String, Integer> source = new LinkedHashMap<>();
        source.put("a", 1);
        source.put("b", 2);
        source.put("c", 3);

        MapStream<String, Integer> taken = MapStream.of(source).takeWhile(e -> e.getValue() < 3);
        assertThat(taken.mapValues(v -> v * 10).collect(), equalTo(Map.of("a", 10, "b", 20)));

        MapStream<String, Integer> dropped = MapStream.of(source).dropWhile(e -> e.getValue() < 3);
        assertThat(dropped.collect(), equalTo(Map.of("c", 3)));
    }

    @Test
    void unfoldDoesNotCallGeneratorBeyondWhatIsConsumed() {
        var calls = new AtomicInteger();
        List<Integer> firstThree = StreamUtils.unfold(1, i -> {
            calls.incrementAndGet();
            return Optional.of(i + 1);
        }).limit(3).toList();

        assertThat(firstThree, contains(1, 2, 3));
        assertThat(calls.get(), equalTo(2));
    }

    @Test
    void takeWhileAndSkipWhileKeepCloseHandlers() {
        var closed = new AtomicInteger();
        try (Stream<Integer> s = StreamUtils.takeWhile(Stream.of(1, 2, 3).onClose(closed::incrementAndGet), i -> i < 3)) {
            assertThat(s.toList(), contains(1, 2));
        }
        try (Stream<Integer> s = StreamUtils.skipUntil(Stream.of(1, 2, 3).onClose(closed::incrementAndGet), i -> i > 1)) {
            assertThat(s.toList(), contains(2, 3));
        }
        assertThat(closed.get(), equalTo(2));
    }

    @Test
    void closingAZippedStreamReportsEveryFailure() {
        var zipped = StreamUtils.zip(
                Stream.of(1).onClose(() -> { throw new IllegalStateException("left"); }),
                Stream.of(2).onClose(() -> { throw new IllegalStateException("right"); }),
                Integer::sum);

        var thrown = assertThrows(RuntimeException.class, zipped::close);
        assertThat(thrown.getCause().getMessage(), equalTo("left"));
        assertThat(thrown.getCause().getSuppressed()[0].getMessage(), equalTo("right"));
    }
}
