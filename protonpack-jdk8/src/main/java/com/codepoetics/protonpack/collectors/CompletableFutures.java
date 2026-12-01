package com.codepoetics.protonpack.collectors;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiFunction;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collector;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;

import static java.util.stream.Collectors.toList;

/**
 * Collectors that gather a stream of {@link CompletableFuture}s into a single future.
 */
public final class CompletableFutures {

    private CompletableFutures() {
    }

    /**
     * Collector which converts a stream of CompletableFuture&lt;T&gt; into a CompletableFuture&lt;List&lt;T&gt;&gt;
     * @param <T> The type of value returned by each {@link CompletableFuture} in the stream.
     * @return A {@link CompletableFuture} which completes with a list of all the values returned by futures in the
     *         stream, once they have all completed, or fails if any future in the stream fails.
     */
    public static <T extends @Nullable Object> Collector<CompletableFuture<T>, ?, CompletableFuture<List<T>>> toFutureList() {
        return Collectors.collectingAndThen(
                Collectors.<CompletableFuture<T>>toList(),
                futures -> {
                    AtomicLong resultsRemaining = new AtomicLong(futures.size());
                    CompletableFuture<List<T>> result = new CompletableFuture<>();
                    if (futures.isEmpty()) {
                        result.complete(new ArrayList<>());
                        return result;
                    }

                    BiFunction<T, Throwable, Void> handler = (success, failure) -> {
                        if (failure == null) {
                            if (resultsRemaining.decrementAndGet() == 0) {
                                result.complete(
                                        futures.stream()
                                                .map(CompletableFutures::safeGet)
                                                .collect(toList()));
                            }
                        } else {
                            result.completeExceptionally(failure);
                        }
                        return null;
                    };

                    futures.forEach(future -> future.handle(handler));
                    return result;
                });
    }

    private static <T extends @Nullable Object> T safeGet(CompletableFuture<T> future) {
        try {
            return future.get();
        } catch (InterruptedException | ExecutionException e) {
            throw new IllegalStateException("safeGet called on failed future: " + e);
        }
    }

    private interface FutureReducer<T extends @Nullable Object, A extends @Nullable Object> {

        static <T extends @Nullable Object, A extends @Nullable Object> FutureReducer<T, A> of(A identity, BiFunction<T, A, A> reducer, BinaryOperator<A> combiner) {
            return new SingleFutureReducer<>(identity, reducer, combiner);
        }

        CompletableFuture<A> complete();

        FutureReducer<T, A> addFuture(CompletableFuture<T> future);

        FutureReducer<T, A> combine(FutureReducer<T, A> other);
    }

    private static final class SingleFutureReducer<T extends @Nullable Object, A extends @Nullable Object> implements FutureReducer<T, A> {


        private AtomicLong futureCount = new AtomicLong(0L);
        private long resultsReceived = 0;
        private @Nullable CompletableFuture<A> output = null;
        private @Nullable Throwable exception = null;

        private A accumulator;
        private final BiFunction<T, A, A> reducer;
        private final BinaryOperator<A> combiner;

        private SingleFutureReducer(A accumulator, BiFunction<T, A, A> reducer, BinaryOperator<A> combiner) {
            this.accumulator = accumulator;
            this.reducer = reducer;
            this.combiner = combiner;
        }

        private synchronized void resultReceived(T result) {
            try {
                accumulator = reducer.apply(result, accumulator);
                resultsReceived += 1;
                completeIfReady();
            } catch (Exception e) {
                exceptionReceived(e);
            }
        }

        private synchronized void exceptionReceived(Throwable exception) {
            this.exception = exception;
            completeIfReady();
        }

        @Override
        public synchronized CompletableFuture<A> complete() {
            output = new CompletableFuture<>();
            completeIfReady();
            return output;
        }

        private void completeIfReady() {
            if (output == null) {
                return;
            }
            if (exception != null) {
                output.completeExceptionally(exception);
            } else if (futureCount.get() == resultsReceived) {
                output.complete(accumulator);
            }
        }

        @Override
        public FutureReducer<T, A> addFuture(CompletableFuture<T> future) {
            futureCount.incrementAndGet();
            future.handle((result, error) -> {
                if (error != null) {
                    exceptionReceived(error);
                } else {
                    resultReceived(result);
                }
                return null;
            });
            return this;
        }

        @Override
        public FutureReducer<T, A> combine(FutureReducer<T, A> other) {
            return new CombinedFutureReducer<>(this, other, combiner);
        }
    }

    private static final class CombinedFutureReducer<T extends @Nullable Object, A extends @Nullable Object> implements FutureReducer<T, A> {
        private final FutureReducer<T, A> left;
        private final FutureReducer<T, A> right;
        private final BinaryOperator<A> combiner;

        private CombinedFutureReducer(FutureReducer<T, A> left, FutureReducer<T, A> right, BinaryOperator<A> combiner) {
            this.left = left;
            this.right = right;
            this.combiner = combiner;
        }

        @Override
        public CompletableFuture<A> complete() {
            return left.complete().thenCombine(right.complete(), combiner);
        }

        @Override
        public FutureReducer<T, A> addFuture(CompletableFuture<T> future) {
            throw new IllegalStateException("Cannot add futures after combination");
        }

        @Override
        public FutureReducer<T, A> combine(FutureReducer<T, A> other) {
            return new CombinedFutureReducer<>(this, other, combiner);
        }
    }

    /**
     * Collector which reduces the results of a stream of futures into a single future result.
     * Results are combined in the order the futures complete, so the reducer should be associative and commutative.
     * @param reducer The function used to combine results.
     * @param <A> The type of value returned by each future, and of the reduced result.
     * @return A future which completes with the reduced result (empty if the stream was empty), or fails
     *         if any future in the stream fails.
     */
    public static <A> Collector<CompletableFuture<A>, ?, CompletableFuture<Optional<A>>> reducing(BinaryOperator<A> reducer) {
        Objects.requireNonNull(reducer, "reducer must not be null");
        return toFuture(
                Optional::empty,

                (left, maybeRight) -> maybeRight.isPresent()
                    ? maybeRight.map(right -> reducer.apply(right, left))
                    : Optional.of(left),

                (maybeLeft, maybeRight) -> maybeLeft.isPresent()
                    ? maybeLeft.flatMap(left -> maybeRight.map(right -> reducer.apply(left, right)))
                    : maybeRight);
    }

    /**
     * Collector which folds the results of a stream of futures into a single future result.
     * Results are folded in the order the futures complete, which may differ from stream order.
     * @param identitySupplier Supplies the initial accumulator value.
     * @param reducer Folds each result into the accumulator.
     * @param combiner Combines accumulators from parallel collection.
     * @param <T> The type of value returned by each future.
     * @param <A> The type of the accumulator.
     * @return A future which completes with the accumulated result, or fails if any future in the stream fails.
     */
    public static <T extends @Nullable Object, A extends @Nullable Object> Collector<CompletableFuture<T>, ?, CompletableFuture<A>> toFuture(
            Supplier<A> identitySupplier, BiFunction<T, A, A> reducer, BinaryOperator<A> combiner) {
        Objects.requireNonNull(identitySupplier, "identitySupplier must not be null");
        Objects.requireNonNull(reducer, "reducer must not be null");
        Objects.requireNonNull(combiner, "combiner must not be null");
        return toFuture(identitySupplier, reducer, combiner, Function.identity());
    }

    /**
     * Collector which folds the results of a stream of futures into a single future result, then transforms it.
     * Results are folded in the order the futures complete, which may differ from stream order.
     * @param identitySupplier Supplies the initial accumulator value.
     * @param reducer Folds each result into the accumulator.
     * @param combiner Combines accumulators from parallel collection.
     * @param completer Transforms the final accumulator value into the result.
     * @param <T> The type of value returned by each future.
     * @param <A> The type of the accumulator.
     * @param <R> The type of the result.
     * @return A future which completes with the transformed result, or fails if any future in the stream fails.
     */
    public static <T extends @Nullable Object, A extends @Nullable Object, R extends @Nullable Object> Collector<CompletableFuture<T>, ?, CompletableFuture<R>> toFuture(
            Supplier<A> identitySupplier, BiFunction<T, A, A> reducer, BinaryOperator<A> combiner, Function<? super A, ? extends R> completer) {
        Objects.requireNonNull(identitySupplier, "identitySupplier must not be null");
        Objects.requireNonNull(reducer, "reducer must not be null");
        Objects.requireNonNull(combiner, "combiner must not be null");
        Objects.requireNonNull(completer, "completer must not be null");
        return Collector.of(
                    () -> FutureReducer.of(identitySupplier.get(), reducer, combiner),
                    FutureReducer::addFuture,
                    FutureReducer::combine,
                    fr -> fr.complete().thenApply(completer));
    }

}
