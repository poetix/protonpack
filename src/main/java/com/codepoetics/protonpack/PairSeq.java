package com.codepoetics.protonpack;

import java.util.Objects;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

final class PairSeq<T extends @Nullable Object> implements Seq<T> {
    private final T head;
    private final Seq<T> tail;

    PairSeq(T head, Seq<T> tail) {
        this.head = head;
        this.tail = tail;
    }

    @Override
    public T head() {
        return head;
    }

    @Override
    public Seq<T> tail() {
        return tail;
    }

    @Override
    public Seq<T> cons(T item) {
        return new PairSeq<>(item, this);
    }

    @Override
    public boolean isEmpty() {
        return false;
    }

    @Override
    public boolean equals(@Nullable Object o) {
        if (!(o instanceof PairSeq)) return false;
        // A loop, not recursion on the tails, so that a long sequence cannot overflow the stack.
        Seq<?> left = this;
        Seq<?> right = (PairSeq<?>) o;
        while (left instanceof PairSeq && right instanceof PairSeq) {
            if (left == right) return true;
            if (!Objects.equals(((PairSeq<?>) left).head, ((PairSeq<?>) right).head)) return false;
            left = ((PairSeq<?>) left).tail;
            right = ((PairSeq<?>) right).tail;
        }
        return left.equals(right);
    }

    @Override
    public int hashCode() {
        int result = 0;
        Seq<?> rest = this;
        while (rest instanceof PairSeq) {
            result = 31 * result + Objects.hashCode(((PairSeq<?>) rest).head);
            rest = ((PairSeq<?>) rest).tail;
        }
        return 31 * result + rest.hashCode();
    }

    @Override
    public String toString() {
        return stream().map(Object::toString).collect(Collectors.joining(",", "(", ")"));
    }
}
