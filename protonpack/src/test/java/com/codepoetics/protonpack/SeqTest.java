package com.codepoetics.protonpack;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.IntStream;
import java.util.stream.Stream;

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

    // ---------------------------------------------------------------- the order each factory gives

    @Test
    public void ofVarargsKeepsArgumentOrder() {
        assertThat(Seq.of(1, 2, 3).toList(), equalTo(List.of(1, 2, 3)));
        assertThat(Seq.of(1, null, 3).toString(), equalTo("(1,null,3)"));
    }

    @Test
    public void ofListKeepsListOrder() {
        assertThat(Seq.of(List.of(1, 2, 3)).toList(), equalTo(List.of(1, 2, 3)));
        assertThat(Seq.of(new LinkedList<>(List.of(1, 2, 3))).toList(), equalTo(List.of(1, 2, 3)));
        assertThat(Seq.of(Arrays.asList(1, null, 3)).toString(), equalTo("(1,null,3)"));
    }

    @Test
    public void ofCollectionKeepsIterationOrder() {
        assertThat(Seq.of(new LinkedHashSet<>(List.of(1, 2, 3))).toList(), equalTo(List.of(1, 2, 3)));
        assertThat(Seq.of(new TreeSet<>(List.of(3, 1, 2))).toList(), equalTo(List.of(1, 2, 3)));
        assertThat(Seq.of(new ArrayDeque<>(List.of(1, 2, 3))).toList(), equalTo(List.of(1, 2, 3)));
    }

    @Test
    public void ofCollectionAgreesWithOfList() {
        List<Integer> list = List.of(1, 2, 3);
        assertThat(Seq.of(new LinkedHashSet<>(list)), equalTo(Seq.of(list)));
    }

    @Test
    public void ofStreamReversesEncounterOrder() {
        assertThat(Seq.of(Stream.of(1, 2, 3)).toList(), equalTo(List.of(3, 2, 1)));
    }

    @Test
    public void ofParallelStreamGivesTheSameResultAsOfSequentialStream() {
        List<Integer> items = IntStream.range(0, 10_000).boxed().toList();

        List<Integer> reversed = Seq.of(items.stream()).toList();

        assertThat(Seq.of(items.parallelStream()).toList(), equalTo(reversed));
        assertThat(Streamable.of(() -> items.parallelStream()).toSeq().toList(), equalTo(reversed));
    }

    @Test
    public void streamableToSeqReversesEncounterOrder() {
        assertThat(Streamable.of(1, 2, 3).toSeq().toList(), equalTo(List.of(3, 2, 1)));
    }

    @Test
    public void seqToSeqIsTheSameSequence() {
        Seq<Integer> seq = Seq.of(1, 2, 3);
        assertThat(seq.toSeq(), equalTo(seq));
    }

    @Test
    public void reverseReversesTheSequence() {
        assertThat(Seq.of(1, 2, 3).reverse().toList(), equalTo(List.of(3, 2, 1)));
        assertThat(Seq.<Integer>empty().reverse(), equalTo(Seq.empty()));
    }

    @Test
    public void singletonAndConsPutItemsAtTheFront() {
        assertThat(Seq.singleton(1).cons(0).toList(), equalTo(List.of(0, 1)));
    }

    @Test
    public void appendPutsTheArgumentAfterThisSequence() {
        assertThat(Seq.of(1, 2).append(Seq.of(3, 4)).toList(), equalTo(List.of(1, 2, 3, 4)));
        assertThat(Seq.<Integer>empty().append(Seq.of(1)).toList(), equalTo(List.of(1)));
        assertThat(Seq.of(1).append(Seq.empty()).toList(), equalTo(List.of(1)));
    }

    @Test
    public void concatenatedStreamableToSeqReversesTheConcatenation() {
        assertThat(Streamable.of(1, 2).concat(Streamable.of(3, 4)).toSeq().toList(), equalTo(List.of(4, 3, 2, 1)));
    }

    @Test
    public void longSequencesCanBeComparedAndHashedWithoutOverflowingTheStack() {
        List<Integer> items = IntStream.range(0, 1_000_000).boxed().toList();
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
