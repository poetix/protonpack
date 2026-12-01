package com.codepoetics.protonpack;

import com.codepoetics.protonpack.maps.MapStream;
import com.codepoetics.protonpack.stateful.TaggedValue;
import com.codepoetics.protonpack.stateful.Transition;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.arrayContainingInAnyOrder;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for API that is new in protonpack 2.0. The API carried over from protonpack 1.x is tested by
 * the other test classes in this module.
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
    void taggedValueIsARecord() {
        var tagged = TaggedValue.of("state", 42);
        assertThat(tagged, instanceOf(Record.class));
        assertThat(tagged.tag(), equalTo(tagged.getTag()));
        assertThat(tagged.value(), equalTo(42));
    }

    @Test
    void transitionIsAFinalClassWithBothAccessorStyles() {
        assertThat(Transition.class.isRecord(), equalTo(false));
        assertThat(Modifier.isFinal(Transition.class.getModifiers()), equalTo(true));
        assertThat(Transition.class.getConstructors().length, equalTo(0));

        var transition = Transition.to("next", 1, 2, 3);
        assertThat(transition.newState(), equalTo("next"));
        assertThat(transition.getNewState(), equalTo("next"));
        assertThat(transition.getOutputs(), sameInstance(transition.outputs()));
        assertThat(transition.outputs().toList(), contains(1, 2, 3));
    }

    @Test
    void transitionToStringShowsTheStateWithoutConsumingTheOutputs() {
        var consumed = new AtomicInteger();
        var transition = Transition.to("next", Stream.of(1, 2).peek(i -> consumed.incrementAndGet()));

        assertThat(transition.toString(), equalTo("Transition[newState=next]"));
        assertThat(consumed.get(), equalTo(0));
        assertThat(transition.outputs().toList(), contains(1, 2));
    }

    @Test
    void transitionsAreEqualOnlyToThemselves() {
        var transition = Transition.to("s");
        assertThat(transition, equalTo(transition));
        assertThat(transition, not(equalTo(Transition.to("s"))));
    }

    @Test
    void seqIsSealedIntoPublicEmptyAndCons() {
        Seq<Integer> seq = Seq.of(1, 2, 3);

        assertThat(sum(seq), equalTo(6));
        assertThat(seq, instanceOf(Seq.Cons.class));
        assertThat(seq, instanceOf(Record.class));
        assertThat(Seq.empty(), instanceOf(Seq.Empty.class));
        assertThat(Seq.empty(), sameInstance(Seq.<String>empty()));
        assertThat(Seq.empty(), equalTo(Seq.<String>empty()));
        assertThat(Seq.of(1, null, 3).toString(), equalTo("(1,null,3)"));
        assertThat(Seq.class.getPermittedSubclasses(), arrayContainingInAnyOrder(Seq.Empty.class, Seq.Cons.class));
    }

    @Test
    void seqEmptyCannotBeInstantiatedAgain() {
        assertThat(Seq.Empty.class.getConstructors().length, equalTo(0));
        assertThat(Modifier.isFinal(Seq.Empty.class.getModifiers()), equalTo(true));
        assertThat(Seq.Empty.class.isRecord(), equalTo(false));
    }

    @Test
    void seqConsCanBeBuiltDirectlyAndEqualsTheFactoryResult() {
        Seq<Integer> built = new Seq.Cons<>(1, new Seq.Cons<>(2, Seq.empty()));
        assertThat(built, equalTo(Seq.of(1, 2)));
        assertThat(built.hashCode(), equalTo(Seq.of(1, 2).hashCode()));
        assertThat(built.toString(), equalTo("(1,2)"));
        var thrown = assertThrows(NullPointerException.class, () -> new Seq.Cons<>(1, null));
        assertThat(thrown.getMessage(), equalTo("tail must not be null"));
    }

    @Test
    void emptySeqHasNoHeadOrTail() {
        assertThrows(UnsupportedOperationException.class, () -> Seq.empty().head());
        assertThrows(UnsupportedOperationException.class, () -> Seq.empty().tail());
        assertThat(Seq.empty().toString(), equalTo("()"));
        assertThat(Seq.empty().hashCode(), equalTo(0));
    }

    @Test
    void seqCanBeTakenApartByPatternMatching() {
        assertThat(join(Seq.of("a", "b", "c")), equalTo("a-b-c"));
        assertThat(join(Seq.singleton("a")), equalTo("a"));
        assertThat(join(Seq.empty()), equalTo(""));
        assertThat(reverse(Seq.of(1, 2, 3), Seq.empty()), equalTo(Seq.of(3, 2, 1)));
    }

    // Pattern instanceof only: this module's tests compile with --release 17.
    private static String join(Seq<String> seq) {
        if (seq instanceof Seq.Empty<String>) {
            return "";
        }
        if (seq instanceof Seq.Cons<String> cons) {
            return cons.tail() instanceof Seq.Cons<String> ? cons.head() + "-" + join(cons.tail()) : cons.head();
        }
        throw new AssertionError("Seq has only two permitted subtypes");
    }

    private static <T> Seq<T> reverse(Seq<T> seq, Seq<T> acc) {
        return seq instanceof Seq.Cons<T> cons ? reverse(cons.tail(), acc.cons(cons.head())) : acc;
    }

    private static int sum(Seq<Integer> seq) {
        return seq instanceof Seq.Cons<Integer> cons ? cons.head() + sum(cons.tail()) : 0;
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
