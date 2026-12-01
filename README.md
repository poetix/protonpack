protonpack
==========

[![Maven Central](https://img.shields.io/maven-central/v/com.codepoetics/protonpack.svg)](https://central.sonatype.com/artifact/com.codepoetics/protonpack)
[![build](https://github.com/poetix/protonpack/actions/workflows/build.yml/badge.svg)](https://github.com/poetix/protonpack/actions/workflows/build.yml)

A small collection of `Stream` utilities for Java.

This is the 1.x maintenance line, for Java 8 to 16. If you are on Java 17 or later, use protonpack 2.x.

Protonpack provides the following:

* `takeWhile` and `takeUntil`
* `skipWhile` and `skipUntil`
* `zip` and `zipWithIndex`
* `unfold`
* `windowed`, `aggregate` and `groupRuns`
* `interleaveBy`, `interleave` and `merge`
* `MapStream`
* `Streamable<T>`
* `unique` and `CompletableFuture` collectors
* stateful traversal with `StateMachine`s

For full API documentation, see <https://javadoc.io/doc/com.codepoetics/protonpack>.

## Changes in 1.17

```xml
<dependency>
    <groupId>com.codepoetics</groupId>
    <artifactId>protonpack</artifactId>
    <version>1.17</version>
</dependency>
```

* The API is annotated for nullness with [JSpecify](https://jspecify.dev). This adds a new, tiny compile-scope
  dependency, `org.jspecify:jspecify`.
* Public methods now throw `NullPointerException`, with a message naming the parameter, when given a null argument
  that is not marked `@Nullable`.
* `CompletableFutures.toFutureList()` now completes for an empty stream.
* Spliterator characteristics are corrected. For example, `windowed` and `groupRuns` now report `ORDERED` when the
  source is ordered, and no longer report `SORTED`.
* The `tryAdvance` return value of the `aggregate` spliterator is fixed: it now returns true when it emits the
  final group.
* A typo in the `NonUniqueValueException` message is fixed ("Duplicate values found").
* `Statefully.findLastMatching` (that is, `LastMatchingFinderStateMachine.apply`) now rejects a null item with a
  `NullPointerException`. Before, a null item was passed to the condition. The machine's terminal (null) state is
  now final: it outputs nothing more, rather than throwing.
* `zipWithIndex` no longer calls `close()` on its source stream twice.
* Added `ListSelector` and `StreamUtils.interleaveBy`. A selector written as a lambda for a concrete element type
  failed with `ClassCastException` in `interleave` (#43), because `interleave` passes the selector an `Object[]`.
  `interleaveBy` is the fix, and gives the selector a list. `interleave` is unchanged.

See [CHANGELOG.md](CHANGELOG.md) for the full list of changes.

## takeWhile

Takes elements from the stream while the supplied condition is met. ```takeUntil``` does the same, but with the condition negated.
```java
Stream<Integer> infiniteInts = Stream.iterate(0, i -> i + 1);
Stream<Integer> finiteInts = StreamUtils.takeWhile(infiniteInts, i -> i < 10);

assertThat(finiteInts.collect(Collectors.toList()),
           hasSize(10));
```

## skipWhile

Skips elements from the stream while the supplied condition is met. ```skipUntil``` does the same, but with the condition negated.
```java
Stream<Integer> ints = Stream.of(1,2,3,4,5,6,7,8,9,10);
Stream<Integer> skipped = StreamUtils.skipWhile(ints, i -> i < 4);

List<Integer> collected = skipped.collect(Collectors.toList());

assertThat(collected,
           contains(4, 5, 6, 7, 8, 9, 10));
```

## zip

Combines two streams using the supplied combiner function.

```java
Stream<String> streamA = Stream.of("A", "B", "C");
Stream<String> streamB  = Stream.of("Apple", "Banana", "Carrot", "Doughnut");

List<String> zipped = StreamUtils.zip(streamA,
                                      streamB,
                                      (a, b) -> a + " is for " + b)
                                 .collect(Collectors.toList());

assertThat(zipped,
           contains("A is for Apple", "B is for Banana", "C is for Carrot"));
```

## interleave

Interleaves streams, using a selector to choose which stream to take the next item from. The selector is given a
list holding the next item of each stream, with null for a stream that has run out, and returns the index of the item
to take. `Selectors` has ready-made selectors: `roundRobin`, `takeMin` and `takeMax`.

```java
List<String> roundRobin = StreamUtils.interleaveBy(Selectors.roundRobin(),
        Stream.of("a", "b", "c"), Stream.of("1", "2"), Stream.of("X"))
        .collect(Collectors.toList());  // [a, 1, X, b, 2, c]

// Take whichever next item is shorter, the first stream's on a tie.
ListSelector<String> shorterFirst = options -> {
    String first = options.get(0);
    String second = options.get(1);
    return second == null || (first != null && first.length() <= second.length()) ? 0 : 1;
};
List<String> words = StreamUtils.interleaveBy(shorterFirst,
        Stream.of("a", "ccc", "eeeee"), Stream.of("bb", "dddd"))
        .collect(Collectors.toList());  // [a, bb, ccc, dddd, eeeee]
```

`StreamUtils.interleave` does the same but gives the selector an `Object[]`. A selector written as a lambda for a
particular element type, such as `options -> options[0] == null ? 1 : 0` for a stream of strings, fails with
`ClassCastException`, so use `interleaveBy`. The `Selectors` work with both. `interleave` is unchanged.

## unfold

Generates a (potentially infinite) stream using a generator that can indicate the end of the stream at any time by returning Optional.empty().

```java
Stream<Integer> unfolded = StreamUtils.unfold(1, i ->
    (i < 10)
        ? Optional.of(i + 1)
        : Optional.empty());

assertThat(unfolded.collect(Collectors.toList()),
           contains(1, 2, 3, 4, 5, 6, 7, 8, 9, 10));
```

## stream

Transforms a source type into a stream

`stream(Optional<T> optional):`
```java
Stream<Item> items = idStream.flatMap(id -> StreamUtils.stream(fetchItem(id)));
```

On Java 9 and later, `Optional.stream()` does the same: `idStream.flatMap(id -> fetchItem(id).stream())`.

## Streamable<T>

Streamable is to Stream as Iterable is to Iterator. Useful when you will want to stream repeatedly over some source.

## unique

A collector that returns the one and only item in a stream, if present, or throws an exception if multiple items are found.

```java
assertThat(Stream.of(1, 2, 3).filter(i -> i > 3).collect(CollectorUtils.unique()),
           equalTo(Optional.empty()));

assertThat(Stream.of(1, 2, 3).filter(i -> i > 2).collect(CollectorUtils.unique()),
           equalTo(Optional.of(3)));

// Throws NonUniqueValueException
Stream.of(1, 2, 3).filter(i -> i > 1).collect(CollectorUtils.unique());
```

## toFutureList

A collector that converts a stream of `CompletableFuture<T>` into a `CompletableFuture<List<T>>`, which completes
exceptionally if (and as soon as) any of the futures in the list completes exceptionally.

```java
Function<Integer, CompletableFuture<Integer>> processAsynchronously = i -> CompletableFuture.completedFuture(i * 2);
assertThat(
        Stream.of(1, 2, 3).map(processAsynchronously)
                .collect(CompletableFutures.toFutureList())
                .get(),
        contains(2, 4, 6));
```

## Building

The build needs Maven 3.9+ and JDK 21 or later, because Error Prone (which runs NullAway) needs JDK 21. The jar
still targets Java 8.

```sh
mvn verify
```

Tests run on the JDK that runs Maven unless you say otherwise. To run them on Java 8, point them at a Java 8 JVM:

```sh
mvn verify -Dtest.jvm=/path/to/jdk8/bin/java
```

### Nullness

Every package is `@NullMarked`, and [NullAway](https://github.com/uber/NullAway) checks the main sources in JSpecify
mode as they compile: a nullness error fails the build. The conventions are:

* Anything that may be null is marked `@Nullable`. Use `T @Nullable []` for a nullable array and `@Nullable T[]`
  for an array of nullable elements.
* Type variables for stream elements, map keys and values, and state are declared `<T extends @Nullable Object>`,
  because streams can hold nulls. A type variable is left as plain `<T>` only where null cannot work, such as
  `unfold`, `groupRuns` and `interleave`.
* A public method checks each reference parameter that is not `@Nullable` with
  `Objects.requireNonNull(param, "param must not be null")` before doing anything else. Private and
  package-private methods assume their callers have already done this.

`NullContractTest` enforces the last rule by reflection. It finds every public type in the library, and for each
public method and constructor it passes a null for each non-`@Nullable` reference parameter in turn. It expects a
`NullPointerException` thrown at call time, with the message `<parameterName> must not be null`. The main classes are
compiled with `-parameters` so that it can check the parameter name.

## Releasing

Releases go to Maven Central through the [Central Portal](https://central.sonatype.com/). Build them with JDK 21 or later:

```sh
mvn -Prelease deploy
```

You need a `central` server entry holding a Portal user token in `~/.m2/settings.xml`, and a GPG key for signing.
Deployments are uploaded but not published automatically: check them and publish from the Portal.
