package com.codepoetics.protonpack.collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static java.util.stream.Collectors.toList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.sameInstance;

/**
 * The futures are created incomplete and completed afterwards, from another thread, in a fixed shuffled order, so
 * every test sees asynchronous, out-of-order completion without sleeping and without depending on scheduling.
 */
public class CompletableFuturesTest {

    private static final int COUNT = 1000;

    private final ExecutorService completer = Executors.newSingleThreadExecutor();

    @AfterEach
    void shutDown() {
        completer.shutdownNow();
    }

    /** One incomplete future for each value in [from, to). */
    private static List<CompletableFuture<Integer>> incompleteFutures(int from, int to) {
        return IntStream.range(from, to).mapToObj(i -> new CompletableFuture<Integer>()).collect(toList());
    }

    /** The indexes 0..size-1 in a shuffled order that is the same on every run. */
    private static List<Integer> shuffledOrder(int size) {
        List<Integer> order = IntStream.range(0, size).boxed().collect(toList());
        Collections.shuffle(order, new Random(42));
        return order;
    }

    /**
     * Completes every future but the last in {@code order} on the completer thread, waits for that, checks the
     * result is still pending, then completes the last one on the completer thread too.
     */
    private <R> R completeOutOfOrder(List<CompletableFuture<Integer>> futures, int firstValue, CompletableFuture<R> result)
            throws InterruptedException, ExecutionException, TimeoutException {
        List<Integer> order = shuffledOrder(futures.size());
        assertThat("the shuffle must not be stream order", order, not(equalTo(IntStream.range(0, futures.size()).boxed().collect(toList()))));
        List<Integer> allButLast = order.subList(0, order.size() - 1);
        int last = order.get(order.size() - 1);

        assertThat(result.isDone(), is(false));
        completer.submit(() -> allButLast.forEach(i -> futures.get(i).complete(firstValue + i))).get(10, TimeUnit.SECONDS);
        assertThat("result completed before every future had", result.isDone(), is(false));
        completer.submit(() -> futures.get(last).complete(firstValue + last));
        return result.get(10, TimeUnit.SECONDS);
    }

    @Test
    public void collectsValuesFromCompletableFutures() throws Exception {
        List<CompletableFuture<Integer>> futures = incompleteFutures(0, COUNT);
        CompletableFuture<List<Integer>> integers = futures.stream().collect(CompletableFutures.toFutureList());

        assertThat(
                completeOutOfOrder(futures, 0, integers),
                equalTo(IntStream.range(0, COUNT).boxed().collect(toList())));
    }

    @Test
    public void completesWithEmptyListForEmptyStream() throws ExecutionException, InterruptedException, TimeoutException {
        CompletableFuture<List<Integer>> empty = Stream.<CompletableFuture<Integer>>empty()
                .collect(CompletableFutures.toFutureList());

        assertThat(empty.get(1, TimeUnit.SECONDS).size(), equalTo(0));
    }

    @Test
    public void failsFastOnAnyFutureFailure() throws Exception {
        List<CompletableFuture<Integer>> futures = incompleteFutures(0, COUNT);
        CompletableFuture<List<Integer>> integers = futures.stream().collect(CompletableFutures.toFutureList());
        IllegalStateException expectedException = new IllegalStateException("19! Aaargh!");

        // Only future 19 completes (exceptionally); the result must fail without waiting for the other 999.
        completer.submit(() -> futures.get(19).completeExceptionally(expectedException));

        Throwable failure = integers.handle((success, error) -> error).get(10, TimeUnit.SECONDS);
        assertThat(failure, sameInstance(expectedException));
        assertThat(futures.get(20).isDone(), is(false));
    }

    @Test
    public void reducesFutureInts() throws Exception {
        List<CompletableFuture<Integer>> futures = incompleteFutures(1, COUNT);

        // Parallel, so the collector's combiner is exercised as well as its accumulator.
        CompletableFuture<Optional<Integer>> collected = futures.stream()
                .parallel()
                .collect(CompletableFutures.reducing((l, r) -> l + r));

        assertThat(completeOutOfOrder(futures, 1, collected), equalTo(Optional.of(499500)));
    }
}
