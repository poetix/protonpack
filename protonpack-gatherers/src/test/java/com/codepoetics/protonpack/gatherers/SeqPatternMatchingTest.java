package com.codepoetics.protonpack.gatherers;

import com.codepoetics.protonpack.Seq;
import org.junit.jupiter.api.Test;

import java.util.function.BinaryOperator;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;

/**
 * Checks, from outside the {@code protonpack} module and at a source level with pattern matching for {@code switch}
 * and record patterns, that {@link Seq} can be taken apart by an exhaustive {@code switch}: these methods have no
 * {@code default} case, so they compile only because {@code Seq} is sealed with public permitted subtypes.
 */
class SeqPatternMatchingTest {

    private static <T> int length(Seq<T> seq) {
        return switch (seq) {
            case Seq.Empty<T> _ -> 0;
            case Seq.Cons<T>(var _, var tail) -> 1 + length(tail);
        };
    }

    private static <T> T foldRight(Seq<T> seq, T zero, BinaryOperator<T> op) {
        return switch (seq) {
            case Seq.Empty<T> _ -> zero;
            case Seq.Cons<T>(var head, var tail) -> op.apply(head, foldRight(tail, zero, op));
        };
    }

    private static String describe(Seq<String> seq) {
        return switch (seq) {
            case Seq.Empty<String> _ -> "empty";
            case Seq.Cons<String>(var head, Seq.Empty<String> _) -> "just " + head;
            case Seq.Cons<String>(var head, Seq.Cons<String>(var second, var _)) -> head + ", " + second + ", ...";
        };
    }

    @Test
    void exhaustiveSwitchWithRecordPatterns() {
        assertThat(length(Seq.of(1, 2, 3)), equalTo(3));
        assertThat(length(Seq.empty()), equalTo(0));
        assertThat(foldRight(Seq.of("a", "b", "c"), "", String::concat), equalTo("abc"));
        assertThat(foldRight(Seq.of(1, 2, 3, 4), 0, Integer::sum), equalTo(10));
    }

    @Test
    void nestedRecordPatterns() {
        assertThat(describe(Seq.empty()), equalTo("empty"));
        assertThat(describe(Seq.of("a")), equalTo("just a"));
        assertThat(describe(Seq.of("a", "b", "c")), equalTo("a, b, ..."));
    }

    @Test
    void instanceofWithRecordPattern() {
        Seq<Integer> seq = Seq.of(1, 2);
        if (seq instanceof Seq.Cons<Integer>(var head, Seq.Cons<Integer>(var second, var _))) {
            assertThat(head + second, equalTo(3));
        } else {
            throw new AssertionError("expected two items, got " + seq);
        }
    }
}
