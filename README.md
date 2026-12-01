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
* `interleave` and `merge`
* `MapStream`
* `Streamable<T>`
* `unique` and `CompletableFuture` collectors
* stateful traversal with `StateMachine`s

For full API documentation, see (http://poetix.github.io/protonpack).

## Which artifact?

Protonpack 2.0 is published as three artifacts. The first two have the same packages and API, so you can switch
between them without changing code.

| Artifact | Runs on | What it is |
|---|---|---|
| `protonpack` | Java 17+ | Main artifact. Written in modern Java (records, sealed types) and delegates to JDK stream operations where they exist. A named JPMS module, `com.codepoetics.protonpack`. |
| `protonpack-jdk8` | Java 8+ | The same API, compiled for Java 8. Use this if you still need to support Java 8–16. |
| `protonpack-gatherers` | Java 25+ | Protonpack's operations as [Stream Gatherers](https://openjdk.org/jeps/485), so they can go in the middle of a pipeline. Depends on `protonpack`. |

```xml
<dependency>
    <groupId>com.codepoetics</groupId>
    <artifactId>protonpack</artifactId>       <!-- or protonpack-jdk8, or protonpack-gatherers -->
    <version>2.0</version>
</dependency>
```

### Upgrading from 1.x

* On Java 8–16: depend on `protonpack-jdk8` instead of `protonpack`. Apart from the null handling described
  below, nothing else changes.
* On Java 17+: bump `protonpack` to 2.0. Code that compiled against 1.x should compile and run unchanged
  (the 1.x test suite runs against both artifacts). The differences:
  * `Indexed`, `TaggedValue` and `Transition` are now records. The `getX()` accessors are still there, and
    the record accessors (`index()`, `value()`, ...) have been added.
  * `Seq` is a sealed interface, so you can no longer implement it yourself.
  * `MapStream.takeWhile` and `MapStream.dropWhile` return a `MapStream`.
  * `StreamUtils.unfold` no longer calls the generator one extra time ahead of the element being consumed.
  * `StreamUtils` methods that only forward to a JDK method are deprecated in `protonpack` (they are not
    deprecated in `protonpack-jdk8`, where Java 8 has no equivalent):

    | Deprecated | Use instead |
    |---|---|
    | `StreamUtils.takeWhile(stream, p)` | `stream.takeWhile(p)` |
    | `StreamUtils.skipWhile(stream, p)` | `stream.dropWhile(p)` |
    | `StreamUtils.ofSingleNullable(x)`, `StreamUtils.streamNullable(x)` | `Stream.ofNullable(x)` |
    | `StreamUtils.stream(optional)` | `optional.stream()` |
* In both artifacts, the API is annotated for nullness with [JSpecify](https://jspecify.dev): every package is
  `@NullMarked`, and parameters, return values and type variables that may be null are marked `@Nullable`.
  Kotlin and nullness checkers such as NullAway read these annotations. Public methods now reject a `null`
  argument that is not marked `@Nullable`: they throw `NullPointerException` with a message naming the parameter
  (for example `source must not be null`) when called, not later when the stream is consumed. Stream elements
  can still be null wherever 1.x allowed them.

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
`skipUntilInclusive`, `windowed`, `aggregate`, `aggregateOnListCondition`, `groupRuns`, `zipWithIndex` and
`stateful` (runs a `StateMachine`). Each behaves like the `StreamUtils` method of the same name. For plain
`takeWhile`/`skipWhile` use `Stream.takeWhile`/`Stream.dropWhile`, and for fixed-size `aggregate` use
`Gatherers.windowFixed`. Operations that combine several streams (`zip`, `interleave`, `merge`) can't be
gatherers and stay in `StreamUtils`.

## takeWhile

Takes elements from the stream while the supplied condition is met. ```takeUntil``` does the same, but with the condition negated.
On Java 9 and later, use `Stream.takeWhile` instead of `StreamUtils.takeWhile`, which is deprecated in the `protonpack` artifact.

```java
Stream<Integer> infiniteInts = Stream.iterate(0, i -> i + 1);
Stream<Integer> finiteInts = StreamUtils.takeWhile(infiniteInts, i -> i < 10);

assertThat(finiteInts.collect(Collectors.toList()),
           hasSize(10));
```

## skipWhile

Skips elements from the stream while the supplied condition is met. ```skipUntil``` does the same, but with the condition negated.
On Java 9 and later, use `Stream.dropWhile` instead of `StreamUtils.skipWhile`, which is deprecated in the `protonpack` artifact.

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

On Java 9 and later, use `Optional.stream()` instead: `idStream.flatMap(id -> fetchItem(id).stream())`.
`StreamUtils.stream(Optional)` is deprecated in the `protonpack` artifact.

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

The build needs Maven 3.9+ and JDK 21 or later, because Error Prone (which runs NullAway) needs JDK 21. The artifacts
still target Java 8 and Java 17. With JDK 25 or later the build also includes `protonpack-gatherers`.

```sh
mvn verify
```

Each module's tests run on the JDK that runs Maven unless you say otherwise. To test each artifact on the
oldest Java it supports, point the tests at those JVMs:

```sh
mvn verify -Dprotonpack-jdk8.test.jvm=/path/to/jdk8/bin/java -Dprotonpack.test.jvm=/path/to/jdk17/bin/java
```

`protonpack-jdk8` holds the shared test suite (Java 8 source). The `protonpack` module runs that suite against its own
classes, so the two artifacts stay API- and binary-compatible. Tests for the newer API live in each module.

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

## Releasing

Releases go to Maven Central through the [Central Portal](https://central.sonatype.com/). Build them with JDK 25+,
so that every module is included:

```sh
mvn -Prelease deploy
```

You need a `central` server entry holding a Portal user token in `~/.m2/settings.xml`, and a GPG key for signing.
Deployments are uploaded but not published automatically: check them and publish from the Portal.
