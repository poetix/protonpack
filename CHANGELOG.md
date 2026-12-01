# Changelog

Earlier history is in git.

## 2.0 (release candidate: 2.0-RC1)

2.0 requires Java 17. It is published as two artifacts: `protonpack` (Java 17+) and the new
`protonpack-gatherers` (Java 25+). Java 8-16 users stay on the 1.x line (1.17, below).

### Breaking and behaviour changes

* Requires Java 17. `protonpack` is a named JPMS module, `com.codepoetics.protonpack`. Compiling against 2.0 with a
  `javac` older than 17 fails with `class file has wrong version 61.0`, and running it on a Java runtime older than
  17 fails with `UnsupportedClassVersionError`; pin `1.17` instead.
* `Indexed` and `TaggedValue` are records, and so are final. The `getX()` accessors remain, and the record
  accessors are added.
* `Transition` is still a final class with a private constructor, as in 1.x. It gains `newState()` and `outputs()`
  alongside `getNewState()` and `getOutputs()`, and a `toString()` that shows the new state without touching the
  outputs stream. It does not override `equals` or `hashCode`.
* `Seq` is a sealed interface, so you can no longer implement it. Its two implementations are public:
  `Seq.Empty`, a final class with a single instance (`Seq.empty()`), and the record `Seq.Cons(head, tail)`. A `Seq`
  can be taken apart with `instanceof Seq.Cons<T> cons`, or on Java 21+ with an exhaustive `switch` over
  `Seq.Empty` and `Seq.Cons(var head, var tail)`. `Seq.toString()` handles null elements.
* `Seq.of(Collection)` keeps the collection's iteration order, as `Seq.of(List)` and `Seq.of(T...)` do. In 1.x it
  gave the reverse of the iteration order. `Seq.of(Stream)` and `Streamable.toSeq()` are unchanged: they give the
  reverse of the stream's encounter order.
* `MapStream.takeWhile` and `MapStream.dropWhile` return a `MapStream`.
* `StreamUtils.unfold` no longer calls the generator one step ahead of consumption.
* Every package is `@NullMarked` ([JSpecify](https://jspecify.dev)), and there is a new compile-scope dependency,
  `org.jspecify:jspecify` (1.x had no dependencies). Kotlin and nullness checkers now see precise nullability, which
  can produce new compile errors or warnings in calling code.
* Public methods throw `NullPointerException` with the message `<param> must not be null`, when called, for a null
  argument that is not marked `@Nullable`.
* New argument validation, throwing `IllegalArgumentException` when the method is called:
  * `StreamUtils.windowed` with a non-positive `windowSize` or `skip`. Before, `skip <= 0` repeated the first window
    forever and `windowSize <= 0` gave an empty stream.
  * `StreamUtils.cycle()` with no items. Before, it threw `ArrayIndexOutOfBoundsException` when the stream was consumed.
  * `StateMachines.windowingStateMachine` and `Statefully.window` with a non-positive size.
* `StreamUtils.groupRuns` rejects null elements with a clear message.
* `Statefully.findLastMatching` and `LastMatchingFinderStateMachine.apply` reject null items with
  `NullPointerException`. Before, a null item was passed to the condition.
* The `NonUniqueValueException` message reads "Duplicate values found: ..." (the typo is fixed).

### Wider parameter types

Public methods in `protonpack` take their function, comparator, collection and (where the implementation allows)
stream parameters with `? super` and `? extends` wildcards, as the JDK and `protonpack-gatherers` do. For example
`StreamUtils.zip` takes a `BiFunction<? super L, ? super R, ? extends O>`, `StreamUtils.takeWhileInclusive` a
`Predicate<? super T>`, and `Statefully.transform` a `Stream<? extends I>` and a
`StateMachine<S, ? super I, ? extends O>`. `StreamGatherers.stateful` takes a `StateMachine<S, ? super I, ? extends O>`.

Wildcards do not change erased signatures, so this is binary compatible: code compiled against 1.x runs against
2.0 without recompiling. Calls that compiled against 1.16 still compile. The one exception is a class that implements
`Streamable` and overrides one of the default methods `forEach`, `forEachOrdered`, `collect`, `concat`, `transform`,
`flatMap` or the three-argument `reduce`: its override no longer matches the wider parameter type, and must be
changed to match (for example `forEach(Consumer<? super T>)`).

### Deprecated

These duplicate JDK methods, or in the case of `Statefully.index` another protonpack method:

| Deprecated | Use instead |
| --- | --- |
| `StreamUtils.takeWhile` | `Stream.takeWhile` |
| `StreamUtils.skipWhile` | `Stream.dropWhile` |
| `StreamUtils.ofSingleNullable`, `StreamUtils.streamNullable` | `Stream.ofNullable` |
| `StreamUtils.stream(Optional)` | `Optional.stream()` |
| `CollectorUtils.maxBy(projection)`, `CollectorUtils.minBy(projection)` | `Collectors.maxBy(Comparator.comparing(projection))`, `Collectors.minBy(...)` |
| `CollectorUtils.maxBy(projection, comparator)`, `CollectorUtils.minBy(projection, comparator)` | `Collectors.maxBy(Comparator.comparing(projection, comparator))`, `Collectors.minBy(...)` |
| `Statefully.index` | `StreamUtils.zipWithIndex` |

The `StreamUtils` take and skip methods always return a sequential stream, even from a parallel source (as in 1.x).
The JDK methods keep a parallel stream parallel.

### Added

* `protonpack-gatherers` (Java 25+, module `com.codepoetics.protonpack.gatherers`, depends on `protonpack`), with
  `StreamGatherers`: `takeWhileInclusive`, `takeUntil`, `takeUntilInclusive`, `skipWhileInclusive`, `skipUntil`,
  `skipUntilInclusive`, `windowed`, `aggregate`, `aggregateOnListCondition`, `groupRuns`, `zipWithIndex`, `stateful`,
  and, each taking a `Stream` or an `Iterable` as a second source, `zipWith`, `mergeWith`, `mergeToListWith` and
  `interleaveWith` (the gatherer forms of `zip`, `merge`, `mergeToList` and `interleaveBy`). `interleaveWith` takes
  a `ListSelector`.
* `ListSelector`, a selector for interleaving that is given a list of the next item of each stream (null for a
  stream that has run out) and returns the index of the item to take. It can be written as a lambda for a particular
  element type. `Selector` extends it, so the selectors made by `Selectors` are `ListSelector`s too.
* `StreamUtils.interleaveBy`, which interleaves streams using a `ListSelector`. It fails with
  `IndexOutOfBoundsException` if the selector returns an index out of range, and with `IllegalStateException` if it
  returns the index of a stream that has run out.
* `MapStream.filterKeys` and `MapStream.filterValues`, which keep the entries whose key or value matches a
  predicate ([#49](https://github.com/poetix/protonpack/pull/49), from Marco Shimomoto).
* Javadoc on the whole public API.

### Fixed

* `CompletableFutures.toFutureList()` on an empty stream completes with an empty list. Before, the future never
  completed.
* The spliterator behind `aggregate` and `aggregateOnListCondition` returns `true` from `tryAdvance` when it emits
  the final group.
* A selector written as a lambda or class for a particular element type, such as
  `StreamUtils.interleave(options -> options[0] == null ? 1 : 0, streamOfStrings, otherStreamOfStrings)`, failed with
  `ClassCastException` in `StreamUtils.interleave`, because the selector is given an `Object[]`
  ([#43](https://github.com/poetix/protonpack/issues/43)). Use `StreamUtils.interleaveBy`, whose selector is given a
  list. `interleave` is unchanged, and still works with the selectors made by `Selectors`.
* `Seq.of(Stream)` and `Streamable.toSeq()` consume the stream sequentially, so a parallel stream gives the same
  sequence as a sequential one (the reverse of the encounter order). Before, a parallel stream gave the items in an
  order that depended on how the stream was split.
* `Seq.equals` and `Seq.hashCode` walk the sequence in a loop. Before, they recursed once per item, and a sequence
  of a few thousand items could fail with `StackOverflowError`.
* Spliterator characteristics are corrected. `windowed`, `aggregate` and `groupRuns` report `ORDERED` when the source
  is ordered and never `SORTED`; zipped streams are `SIZED` when all their sources are; `interleave` and `merge` no
  longer report wrong characteristics.

### Build

* The build needs Maven 3.9+ and JDK 21 or later (Error Prone, which runs NullAway, needs 21). With JDK 25 or later
  it also builds `protonpack-gatherers`.
* NullAway checks the main sources in JSpecify mode and a nullness error fails the build.
* A reflective `NullContractTest` in each module checks that public methods reject null arguments.
* `-Dprotonpack.test.jvm=/path/to/jdk17/bin/java` runs the `protonpack` tests on another JVM. CI builds on JDK 21 and
  25 and runs the `protonpack` tests on 17.
* Releases go to Maven Central through the Central Portal (`mvn -Prelease deploy`).

## 1.17

For Java 8-16. Maintained on the [`1.x` branch](https://github.com/poetix/protonpack/tree/1.x), with the same
coordinates as 2.0: `com.codepoetics:protonpack:1.17`. It is the 1.16 code plus:

* Nullness annotations and null-argument checks.
* The `toFutureList` fix for empty streams.
* The spliterator characteristics fixes.
* The `aggregate` `tryAdvance` fix.
* The `NonUniqueValueException` message typo fix.
* The `Seq.of(Stream)` fix for parallel streams.
* The `Seq.equals` and `Seq.hashCode` stack overflow fix.
* The `Statefully.findLastMatching` null-item check.
* `zipWithIndex` no longer closes its source stream twice.
* `ListSelector` and `StreamUtils.interleaveBy`, the fix for [#43](https://github.com/poetix/protonpack/issues/43).

The full list is in the [1.x changelog](https://github.com/poetix/protonpack/blob/1.x/CHANGELOG.md).
