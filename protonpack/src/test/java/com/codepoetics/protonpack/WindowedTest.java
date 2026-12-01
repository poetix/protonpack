package com.codepoetics.protonpack;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import static java.util.Arrays.asList;
import static java.util.stream.Collectors.maxBy;
import static java.util.stream.Collectors.toList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.iterableWithSize;
import static org.hamcrest.Matchers.equalTo;
import static org.junit.jupiter.api.Assertions.assertThrows;

public class WindowedTest {
    @Test
    public void
    windowing_on_list() {
        Stream<Integer> integerStream = Stream.of(1, 2, 3, 4, 5);

        List<List<Integer>> windows = StreamUtils.windowed(integerStream, 2).collect(toList());

        assertThat(windows, contains(
                asList(1, 2),
                asList(2, 3),
                asList(3, 4),
                asList(4, 5)));
    }

    @Test
    public void
    windowing_on_list_two_overlap() {
        Stream<Integer> integerStream = Stream.of(1, 2, 3, 4, 5);

        List<List<Integer>> windows = StreamUtils.windowed(integerStream, 3, 2).collect(toList());

        assertThat(windows, contains(
                asList(1, 2, 3),
                asList(3, 4, 5)));
    }

    @Test
    public void
    windowing_on__empty_list() {
        ArrayList<Integer> ints = new ArrayList<>();

        ints.stream().collect(maxBy(Comparator.comparing(Object::toString)));

        List<List<Integer>> windows = StreamUtils.windowed(ints.stream(), 2).collect(toList());

        assertThat(windows, iterableWithSize(0));
    }

    @Test
    public void windowing_on_list_shorter_than_window_not_allowing_lesser_size() {
        Stream<Integer> stream = Stream.of(1);

        List<List<Integer>> windows = StreamUtils.windowed(stream, 2).collect(toList());

        assertThat(windows, iterableWithSize(0));
    }

    @Test
    public void windowing_on_list_shorter_than_window_allowing_lesser_size() {
        Stream<Integer> stream = Stream.of(1);

        List<List<Integer>> windows = StreamUtils.windowed(stream, 2, 1, true).collect(toList());

        assertThat(windows, iterableWithSize(1));
    }

    @Test
    public void
    windowing_on_list_two_overlap_allow_lesser_size() {
        Stream<Integer> integerStream = Stream.of(1, 2, 3, 4, 5);

        List<List<Integer>> windows = StreamUtils.windowed(integerStream, 2, 2, true).collect(toList());

        assertThat(windows, contains(
                asList(1, 2),
                asList(3, 4),
            Collections.singletonList(5)));
    }

    @Test
    public void
    windowing_on_list_one_overlap_allow_lesser_size_multiple_lesser_windows() {
        Stream<Integer> integerStream = Stream.of(1, 2, 3, 4, 5);

        List<List<Integer>> windows = StreamUtils.windowed(integerStream, 3, 1, true).collect(toList());

        assertThat(windows, contains(
                asList(1, 2, 3),
                asList(2, 3, 4),
                asList(3, 4, 5),
                asList(4, 5),
            Collections.singletonList(5)));
    }

    @Test
    public void
    windowsMayContainNulls() {
        Stream<Integer> integerStream = Stream.of(1, null, 3);

        List<List<Integer>> windows = StreamUtils.windowed(integerStream, 2).collect(toList());

        assertThat(windows, contains(
                asList(1, null),
                asList(null, 3)));
    }

    @Test
    public void
    rejects_non_positive_window_size_eagerly() {
        IllegalArgumentException zero = assertThrows(IllegalArgumentException.class,
                () -> StreamUtils.windowed(Stream.of(1, 2, 3), 0));
        assertThat(zero.getMessage(), equalTo("Positive window size expected, was: 0"));

        IllegalArgumentException negative = assertThrows(IllegalArgumentException.class,
                () -> StreamUtils.windowed(Stream.of(1, 2, 3), -1, 1));
        assertThat(negative.getMessage(), equalTo("Positive window size expected, was: -1"));

        // The check comes before the source is read, so the source can still be consumed.
        Stream<Integer> source = Stream.of(1, 2, 3);
        assertThrows(IllegalArgumentException.class, () -> StreamUtils.windowed(source, 0, 1, true));
        assertThat(source.collect(toList()), contains(1, 2, 3));
    }

    @Test
    public void
    rejects_non_positive_skip_eagerly() {
        IllegalArgumentException zero = assertThrows(IllegalArgumentException.class,
                () -> StreamUtils.windowed(Stream.of(1, 2, 3), 2, 0));
        assertThat(zero.getMessage(), equalTo("Positive skip expected, was: 0"));

        IllegalArgumentException negative = assertThrows(IllegalArgumentException.class,
                () -> StreamUtils.windowed(Stream.of(1, 2, 3), 2, -2, true));
        assertThat(negative.getMessage(), equalTo("Positive skip expected, was: -2"));
    }
}
