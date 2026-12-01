protonpack
==========

[![Maven Central](https://img.shields.io/maven-central/v/com.codepoetics/protonpack.svg)](https://central.sonatype.com/artifact/com.codepoetics/protonpack)
[![build](https://github.com/poetix/protonpack/actions/workflows/build.yml/badge.svg)](https://github.com/poetix/protonpack/actions/workflows/build.yml)

A small collection of `Stream` utilities for Java. Protonpack provides the following:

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

For API documentation, see [javadoc.io](https://javadoc.io/doc/com.codepoetics/protonpack)
(and [protonpack-gatherers](https://javadoc.io/doc/com.codepoetics/protonpack-gatherers)).

## Which artifact?

| Artifact | Runs on | What it is |
| --- | --- | --- |
| `com.codepoetics:protonpack:2.0` | Java 17+ | Main artifact. Written in modern Java (records, sealed types) and delegates to JDK stream operations where they exist. A named JPMS module, `com.codepoetics.protonpack`. |
| `com.codepoetics:protonpack-gatherers:2.0` | Java 25+ | Protonpack's stream operations as [Stream Gatherers](https://openjdk.org/jeps/485), so they can go in the middle of a pipeline; `zipWith`, `mergeWith`, `mergeToListWith` and `interleaveWith` also read a second source while they run. Depends on `protonpack`. A named module, `com.codepoetics.protonpack.gatherers`. |
| `com.codepoetics:protonpack:1.17` | Java 8-16 | The 1.x line, maintained on the [`1.x` branch](https://github.com/poetix/protonpack/tree/1.x). Same coordinates as 2.0. |

Gatherers became final in Java 24, so on Java 17-23 (including the Java 21 LTS) use `protonpack` alone.

2.0 is at the release candidate stage. Until 2.0 itself is released, the version to depend on is `2.0-RC1`:

```xml
<dependency>
    <groupId>com.codepoetics</groupId>
    <artifactId>protonpack</artifactId>       <!-- or protonpack-gatherers -->
    <version>2.0-RC1</version>
</dependency>
```

### Upgrading from 1.x

* **On Java 8-16, stay on 1.x**: depend on `com.codepoetics:protonpack:1.17`. It is the 1.16 code plus bug fixes,
  nullness annotations and null-argument checks. 2.0 is compiled for Java 17 (class file version 61): compiling
  against it with an older `javac` fails with `class file has wrong version 61.0`, and running it on an older Java
  runtime fails with `UnsupportedClassVersionError`. Pin 1.17 if you see either.
* **On Java 17+, bump `protonpack` to 2.0.** The main differences:
  * `Indexed` and `TaggedValue` are now records, and so are final. The `getX()` accessors are still there, and the
    record accessors (`index()`, `value()`, ...) have been added. `Transition` is still a final class; it gains
    `newState()` and `outputs()` alongside `getNewState()` and `getOutputs()`.
  * `Seq` is a sealed interface, so you can no longer implement it. Its implementations are public, `Seq.Empty`
    and the record `Seq.Cons(head, tail)`, so you can pattern-match on a `Seq` (with an exhaustive `switch` on
    Java 21+).
  * `Seq.of(Collection)` keeps the collection's iteration order; in 1.x it reversed it. `Seq.of(Stream)` and
    `Streamable.toSeq()` still give the reverse of the stream's order.
  * Parameters are declared with `? super`/`? extends` wildcards (for example `Predicate<? super T>`). This is
    binary compatible, and calling code compiles as before, unless it implements `Streamable` and overrides one of
    its default methods: see [CHANGELOG.md](CHANGELOG.md).
  * `MapStream.takeWhile` and `MapStream.dropWhile` return a `MapStream`.
  * `StreamUtils.unfold` no longer calls the generator one step ahead of the element being consumed.
  * `StreamUtils.windowed` throws `IllegalArgumentException` for a non-positive `windowSize` or `skip`;
    `StreamUtils.cycle()` with no items and `StateMachines.windowingStateMachine`/`Statefully.window` with a
    non-positive size do the same. Before, these gave an infinite stream, an empty stream or a later exception.
  * `StreamUtils` methods that only forward to a JDK method are deprecated:

    | Deprecated | Use instead |
    | --- | --- |
    | `StreamUtils.takeWhile(stream, p)` | `stream.takeWhile(p)` |
    | `StreamUtils.skipWhile(stream, p)` | `stream.dropWhile(p)` |
    | `StreamUtils.ofSingleNullable(x)`, `StreamUtils.streamNullable(x)` | `Stream.ofNullable(x)` |
    | `StreamUtils.stream(optional)` | `optional.stream()` |

    All eight `StreamUtils` take and skip methods (`takeWhile`, `takeWhileInclusive`, `takeUntil`,
    `takeUntilInclusive` and their `skip` counterparts), deprecated or not, always return a sequential stream, even
    from a parallel source, as in 1.x. The JDK methods keep a parallel stream parallel.
  * The API is annotated for nullness with [JSpecify](https://jspecify.dev): every package is `@NullMarked`, and
    parameters, return values and type variables that may be null are marked `@Nullable`. This adds a compile-scope
    dependency, `org.jspecify:jspecify` (1.x had none). Kotlin and nullness checkers such as NullAway read the
    annotations, so they can report new errors or warnings in code that calls protonpack. Public methods now reject a
    `null` argument that is not marked `@Nullable`: they throw `NullPointerException` with a message naming the
    parameter (for example `source must not be null`) when called, not later when the stream is consumed. Stream
    elements can still be null wherever 1.x allowed them.

See [CHANGELOG.md](CHANGELOG.md) for the full list, including bug fixes.

## Gatherers (Java 25+)

`protonpack-gatherers` provides `StreamGatherers`, which you use with `Stream.gather`:

```java
List<List<Integer>> runs = Stream.of(1, 1, 2, 3, 3)
        .map(i -> i * 10)
        .gather(StreamGatherers.groupRuns())
        .toList();  // [[10, 10], [20], [30, 30]]

List<Indexed<String>> indexed = names.stream()
        .filter(name -> !name.isBlank())
        .gather(StreamGatherers.zipWithIndex())
        .toList();
```

Available: `takeWhileInclusive`, `takeUntil`, `takeUntilInclusive`, `skipWhileInclusive`, `skipUntil`,
`skipUntilInclusive`, `windowed`, `aggregate`, `aggregateOnListCondition`, `groupRuns`, `zipWithIndex`, `stateful`
(runs a `StateMachine`), and four that combine the stream with a second `Stream` or `Iterable`: `zipWith`,
`mergeWith`, `mergeToListWith` and `interleaveWith`. For example, `zipWith` zips the stream with another source:

```java
List<String> labelled = Stream.of("a", "b", "c")
        .gather(StreamGatherers.zipWith(List.of(1, 2), (letter, n) -> letter + n))
        .toList();  // [a1, b2]
```

Each gatherer behaves like the `StreamUtils` method of the same name, with one difference:
`StreamGatherers.groupRuns(comparator)` accepts null elements if the comparator does, where
`StreamUtils.groupRuns` rejects them. `interleaveWith` takes a `ListSelector`, as `StreamUtils.interleaveBy` does,
and gives the same output, but reads one element fewer when downstream stops early. For plain `takeWhile`/`skipWhile` use
`Stream.takeWhile`/`Stream.dropWhile`, and for fixed-size `aggregate` use `Gatherers.windowFixed`. The gatherers
combine the stream with one other source; `StreamUtils.zip`, `merge`, `mergeToList` and `interleaveBy` remain for
combining streams outside a pipeline, and `merge`, `mergeToList` and `interleaveBy` for three or more sources. See the
[protonpack-gatherers README](protonpack-gatherers/README.md) for details.

## takeWhile

Takes elements from the stream while the supplied condition is met. ```takeUntil``` does the same, but with the condition negated.
Use `Stream.takeWhile` instead of `StreamUtils.takeWhile`, which is deprecated.

```java
Stream<Integer> infiniteInts = Stream.iterate(0, i -> i + 1);
Stream<Integer> finiteInts = StreamUtils.takeWhile(infiniteInts, i -> i < 10);

assertThat(finiteInts.collect(Collectors.toList()),
           hasSize(10));
```

## skipWhile

Skips elements from the stream while the supplied condition is met. ```skipUntil``` does the same, but with the condition negated.
Use `Stream.dropWhile` instead of `StreamUtils.skipWhile`, which is deprecated.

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
        .toList();  // [a, 1, X, b, 2, c]

// Take whichever next item is shorter, the first stream's on a tie.
ListSelector<String> shorterFirst = options -> {
    String first = options.get(0);
    String second = options.get(1);
    return second == null || (first != null && first.length() <= second.length()) ? 0 : 1;
};
List<String> words = StreamUtils.interleaveBy(shorterFirst,
        Stream.of("a", "ccc", "eeeee"), Stream.of("bb", "dddd"))
        .toList();  // [a, bb, ccc, dddd, eeeee]
```

`StreamUtils.interleave`, from 1.x, does the same but gives the selector an `Object[]`. A selector written as a
lambda for a particular element type, such as `options -> options[0] == null ? 1 : 0` for a stream of strings, fails
with `ClassCastException`, so use `interleaveBy`. The `Selectors` work with both.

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

Use `Optional.stream()` instead: `idStream.flatMap(id -> fetchItem(id).stream())`.
`StreamUtils.stream(Optional)` is deprecated.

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

The build needs Maven 3.9+ and JDK 21 or later, because Error Prone (which runs NullAway) needs JDK 21. `protonpack`
targets Java 17. With JDK 25 or later the build also includes `protonpack-gatherers`, which targets Java 25.

```sh
mvn verify
```

The tests run on the JDK that runs Maven unless you say otherwise. To run the `protonpack` tests on the oldest
Java it supports, point them at a JDK 17:

```sh
mvn verify -Dprotonpack.test.jvm=/path/to/jdk17/bin/java
```

CI builds on JDK 21 and 25 and runs the `protonpack` tests on 17. The `protonpack-gatherers` tests always run on
the JDK that runs Maven (25 or later).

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

`NullContractTest`, in each module, enforces the last rule: it uses reflection to call every public method with
each non-`@Nullable` reference parameter set to null, and fails if the call does not throw
`NullPointerException` with the message `<param> must not be null`.

## Releasing

Releases go to Maven Central through the [Central Portal](https://central.sonatype.com/). Build them with JDK 25+,
so that both `protonpack` and `protonpack-gatherers` are included:

```sh
mvn -Prelease deploy
```

You need a `central` server entry holding a Portal user token in `~/.m2/settings.xml`, and a GPG key for signing.
Deployments are uploaded but not published automatically: check them and publish from the Portal.
