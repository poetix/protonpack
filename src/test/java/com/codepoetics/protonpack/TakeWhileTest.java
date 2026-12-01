package com.codepoetics.protonpack;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasSize;

public class TakeWhileTest {

    @Test public void
    take_while_takes_items_while_condition_is_met() {
        Stream<Integer> infiniteInts = Stream.iterate(0, i -> i + 1);
        Stream<Integer> finiteInts = StreamUtils.takeWhile(infiniteInts, i -> i < 10);

        assertThat(finiteInts.collect(Collectors.toList()), hasSize(10));
    }

    @Test public void
    take_while_inclusive_takes_items_while_condition_is_met_but_includes_first_condition_breaker() {
        Stream<Integer> infiniteInts = Stream.iterate(0, i -> i + 1);
        Stream<Integer> finiteInts = StreamUtils.takeWhileInclusive(infiniteInts, i -> i < 10);

        assertThat(finiteInts.collect(Collectors.toList()), hasSize(11));
    }

    @Test public void
    take_until_takes_items_until_condition_is_met() {
        Stream<Integer> infiniteInts = Stream.iterate(0, i -> i + 1);
        Stream<Integer> finiteInts = StreamUtils.takeUntil(infiniteInts, i -> i > 10);

        assertThat(finiteInts.collect(Collectors.toList()), hasSize(11));
    }

    @Test public void
    take_until_inclusive_takes_items_until_condition_is_met_but_includes_first_condition_meeter() {
        Stream<Integer> infiniteInts = Stream.iterate(0, i -> i + 1);
        Stream<Integer> finiteInts = StreamUtils.takeUntilInclusive(infiniteInts, i -> i > 10);

        assertThat(finiteInts.collect(Collectors.toList()), hasSize(12));
    }

    @SuppressWarnings("deprecation")
    @Test public void
    take_methods_return_sequential_streams_from_parallel_sources() {
        Stream<Integer> takeWhile = StreamUtils.takeWhile(Stream.of(1, 2, 3, 4, 5).parallel(), i -> i < 3);
        Stream<Integer> takeWhileInclusive = StreamUtils.takeWhileInclusive(Stream.of(1, 2, 3, 4, 5).parallel(), i -> i < 3);
        Stream<Integer> takeUntil = StreamUtils.takeUntil(Stream.of(1, 2, 3, 4, 5).parallel(), i -> i > 2);
        Stream<Integer> takeUntilInclusive = StreamUtils.takeUntilInclusive(Stream.of(1, 2, 3, 4, 5).parallel(), i -> i > 2);

        assertThat(Arrays.asList(takeWhile.isParallel(), takeWhileInclusive.isParallel(), takeUntil.isParallel(), takeUntilInclusive.isParallel()),
                contains(false, false, false, false));

        assertThat(takeWhile.collect(Collectors.toList()), contains(1, 2));
        assertThat(takeWhileInclusive.collect(Collectors.toList()), contains(1, 2, 3));
        assertThat(takeUntil.collect(Collectors.toList()), contains(1, 2));
        assertThat(takeUntilInclusive.collect(Collectors.toList()), contains(1, 2, 3));
    }

    // A regression guard, not a test of the change that added .sequential(): sequential() returns the same
    // pipeline, so the source's close handler carries over with or without it. It would catch a future
    // rewrite that builds a new stream (from the spliterator, say) and forgets onClose(source::close).
    @SuppressWarnings("deprecation")
    @Test public void
    take_while_and_take_until_keep_the_source_close_handler() {
        AtomicInteger closes = new AtomicInteger();

        StreamUtils.takeWhile(Stream.of(1, 2, 3).parallel().onClose(closes::incrementAndGet), i -> i < 2).close();
        StreamUtils.takeUntil(Stream.of(1, 2, 3).parallel().onClose(closes::incrementAndGet), i -> i > 1).close();

        assertThat(closes.get(), equalTo(2));
    }
}
