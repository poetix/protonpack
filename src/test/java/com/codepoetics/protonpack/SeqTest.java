package com.codepoetics.protonpack;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.not;

public class SeqTest {

    @Test
    public void emptySeqsAreEqual() {
        assertThat(Seq.empty(), equalTo(Seq.empty()));
    }

    @Test
    public void seqsWithSameContentsAreEqual() {
        assertThat(Seq.of(1, 2, 3), equalTo(Seq.of(1, 2, 3)));
    }

    @Test
    public void seqsWithDifferentContentsAreNotEqual() {
        assertThat(Seq.of(1, 2, 4), not(equalTo(Seq.of(1, 2, 3))));
    }

    @Test
    public void seqsHaveAStringRepresentation() {
        assertThat(Seq.of("Hello", "World").toString(), equalTo("(Hello,World)"));
    }

    @Test
    public void seqsAreAppendable() {
        assertThat(Seq.of(1, 2, 3).append(Seq.of(4, 5, 6)), equalTo(Seq.of(1, 2, 3, 4, 5, 6)));
    }

    @Test
    public void valuesCanBeConsedOntoAStream() {
        assertThat(Seq.of("Blankets").cons("In").cons("Pigs"), equalTo(Seq.of("Pigs", "In", "Blankets")));
    }

    @Test
    public void ofParallelStreamGivesTheSameResultAsOfSequentialStream() {
        List<Integer> items = IntStream.range(0, 10_000).boxed().collect(Collectors.toList());

        List<Integer> reversed = Seq.of(items.stream()).toList();

        assertThat(Seq.of(items.parallelStream()).toList(), equalTo(reversed));
        assertThat(Streamable.of(() -> items.parallelStream()).toSeq().toList(), equalTo(reversed));
    }

    @Test
    public void longSequencesCanBeComparedAndHashedWithoutOverflowingTheStack() {
        List<Integer> items = IntStream.range(0, 1_000_000).boxed().collect(Collectors.toList());
        Seq<Integer> left = Seq.of(items);
        Seq<Integer> right = Seq.of(items);

        assertThat(left.equals(right), equalTo(true));
        assertThat(left.hashCode(), equalTo(right.hashCode()));
        assertThat(left.equals(right.tail()), equalTo(false));
        assertThat(left.reverse().cons(-1).reverse().equals(right), equalTo(false));
    }

    @Test
    public void equalityComparesItemsInOrder() {
        assertThat(Seq.of(1, 2, 3).equals(Seq.of(1, 2)), equalTo(false));
        assertThat(Seq.of(1, 2).equals(Seq.of(1, 2, 3)), equalTo(false));
        assertThat(Seq.of(1, 2, 3).equals(Seq.of(1, 2, 4)), equalTo(false));
        assertThat(Seq.of(1, 2, 3).equals(Seq.of(3, 2, 1)), equalTo(false));
        assertThat(Seq.of(1, 2, 3).equals(Seq.empty()), equalTo(false));
        assertThat(Seq.empty().equals(Seq.of(1)), equalTo(false));
        assertThat(Seq.of(1, 2, 3).equals(Arrays.asList(1, 2, 3)), equalTo(false));
        assertThat(Seq.of(1, null, 3), equalTo(Seq.of(1, null, 3)));
        assertThat(Seq.of(1, null, 3).hashCode(), equalTo(Seq.of(1, null, 3).hashCode()));
        assertThat(Seq.of(Seq.of(1), Seq.of(2)), equalTo(Seq.of(Seq.of(1), Seq.of(2))));

        Seq<Integer> shared = Seq.of(2, 3);
        assertThat(shared.cons(1), equalTo(shared.cons(1)));
        assertThat(shared.cons(1).hashCode(), equalTo(Seq.of(1, 2, 3).hashCode()));
    }
}
