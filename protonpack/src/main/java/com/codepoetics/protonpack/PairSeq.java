package com.codepoetics.protonpack;

import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

record PairSeq<T extends @Nullable Object>(T head, Seq<T> tail) implements Seq<T> {

    @Override
    public Seq<T> cons(T item) {
        return new PairSeq<>(item, this);
    }

    @Override
    public boolean isEmpty() {
        return false;
    }

    @Override
    public String toString() {
        return stream().map(String::valueOf).collect(Collectors.joining(",", "(", ")"));
    }
}
