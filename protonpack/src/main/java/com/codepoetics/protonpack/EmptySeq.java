package com.codepoetics.protonpack;

final class EmptySeq<T> implements Seq<T> {

    private static final EmptySeq<?> INSTANCE = new EmptySeq<>();

    @SuppressWarnings("unchecked")
    static <T> EmptySeq<T> instance() {
        return (EmptySeq<T>) INSTANCE;
    }

    private EmptySeq() {
    }

    @Override
    public T head() {
        throw new UnsupportedOperationException("Empty sequence has no head");
    }

    @Override
    public Seq<T> tail() {
        throw new UnsupportedOperationException("Empty sequence has no tail");
    }

    @Override
    public Seq<T> cons(T item) {
        return new PairSeq<>(item, this);
    }

    @Override
    public boolean isEmpty() {
        return true;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Seq<?> other && other.isEmpty();
    }

    @Override
    public int hashCode() {
        return 0;
    }

    @Override
    public String toString() {
        return "()";
    }
}
