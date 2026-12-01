protonpack-gatherers
====================

Protonpack's stream operations as [Stream Gatherers](https://openjdk.org/jeps/485), for Java 25 and later; `zipWith` also reads a second source while it runs. Gatherers became final in Java 24, and this module is compiled for Java 25, so on Java 17-23
(including the Java 21 LTS) you cannot use it: use `StreamUtils` from `protonpack` alone.

`StreamUtils` in the main `protonpack` artifact takes a whole stream and returns a new one, so you have to
wrap the pipeline around it:

```java
List<List<Integer>> runs = StreamUtils.<Integer>groupRuns(  // javac cannot infer Integer through the nested map
        Stream.of(1, 1, 2, 3, 3).map(i -> i * 10))
    .toList();  // [[10, 10], [20], [30, 30]]
```

`StreamGatherers` provides the same operations as `Gatherer`s, which you pass to `Stream.gather` at any point
in the pipeline:

```java
List<List<Integer>> runs = Stream.of(1, 1, 2, 3, 3)
        .map(i -> i * 10)
        .gather(StreamGatherers.groupRuns())
        .toList();  // [[10, 10], [20], [30, 30]]
```

## Installation

```xml
<dependency>
    <groupId>com.codepoetics</groupId>
    <artifactId>protonpack-gatherers</artifactId>
    <version>2.0</version>
</dependency>
```

This depends on `protonpack`, which supplies `Indexed` and `StateMachine`. If you use JPMS, the module is
`com.codepoetics.protonpack.gatherers`; it `requires transitive com.codepoetics.protonpack`, so you only need
to require the gatherers module.

```java
import com.codepoetics.protonpack.gatherers.StreamGatherers;
```

## Operations

Each gatherer behaves the same as the `StreamUtils` method of the same name, with one difference:
`StreamGatherers.groupRuns(comparator)` accepts null elements if the comparator does, where
`StreamUtils.groupRuns` rejects them. The test suite checks the rest by running every gatherer and its
`StreamUtils` counterpart over the same inputs and comparing the results.

| Gatherer | Output | What it does |
| --- | --- | --- |
| `takeWhileInclusive(p)` | `T` | Passes elements on while `p` holds, then passes on the first element that fails `p`, and stops. |
| `takeUntil(p)` | `T` | Passes elements on until one matches `p`, then stops without passing that one on. |
| `takeUntilInclusive(p)` | `T` | As `takeUntil`, but also passes on the element that matched. |
| `skipWhileInclusive(p)` | `T` | Discards elements while `p` holds, discards the first element that fails `p` as well, then passes on the rest. |
| `skipUntil(p)` | `T` | Discards elements until one matches `p`, then passes on that element and the rest. |
| `skipUntilInclusive(p)` | `T` | As `skipUntil`, but also discards the element that matched. |
| `windowed(size)` | `List<T>` | Sliding windows of `size` elements, moving one element at a time. |
| `windowed(size, skip)` | `List<T>` | Windows of `size` elements, each starting `skip` elements after the previous one. |
| `windowed(size, skip, allowLesserSize)` | `List<T>` | As above; if `allowLesserSize` is true, keeps emitting shorter windows at the end of the stream until no elements remain. |
| `aggregate(sameGroup)` | `List<T>` | Groups consecutive elements, starting a new group when `sameGroup.test(previous, current)` is false. |
| `aggregateOnListCondition(sameGroup)` | `List<T>` | Groups consecutive elements, starting a new group when `sameGroup.test(groupSoFar, current)` is false. |
| `groupRuns()` / `groupRuns(comparator)` | `List<T>` | Groups runs of consecutive equal elements, by natural order or by the comparator. |
| `zipWithIndex()` | `Indexed<T>` | Pairs each element with its position, counting from zero. |
| `stateful(stateMachine)` | `O` | Feeds each element to a `StateMachine` and passes on its outputs. |
| `zipWith(other, combiner)` | `R` | Pairs each element with the next element of `other` (a `Stream` or an `Iterable`) and passes on `combiner.apply(element, otherElement)`. See [zipWith](#zipwith). |

Some `StreamUtils` operations have no gatherer, because the JDK already covers them:

| `StreamUtils` | Use instead |
| --- | --- |
| `takeWhile` | `Stream.takeWhile` |
| `skipWhile` | `Stream.dropWhile` |
| `aggregate(stream, size)` (fixed-size groups) | `Gatherers.windowFixed(size)` |

`zip` has the gatherer `zipWith`. `interleave` and `merge` have no gatherer yet and remain in `StreamUtils`.

`windowed(n)` is not the same as the JDK's `Gatherers.windowSliding(n)` for a stream shorter than `n`:
`windowed` emits no window, and `windowSliding` emits one partial window.

## Examples

### Windows over an infinite stream

Gatherers pull only as many elements as they need, so they work on infinite streams when something
downstream, such as `limit`, ends the pipeline:

```java
List<List<Integer>> windows = Stream.iterate(0, i -> i + 1)
        .gather(StreamGatherers.windowed(3, 2))
        .limit(2)
        .toList();  // [[0, 1, 2], [2, 3, 4]]
```

This pulls five elements from the source and no more.

### Combining with JDK gatherers

`StreamGatherers` and `java.util.stream.Gatherers` can be chained in either order:

```java
List<List<Integer>> pairs = Stream.of(5, 6, 7, 8, 1, 2)
        .gather(StreamGatherers.skipUntil(i -> i == 7))
        .gather(Gatherers.windowFixed(2))
        .toList();  // [[7, 8], [1, 2]]
```

### Indexing after a filter

`zipWithIndex` counts the elements that reach it, so indexes are positions in the filtered stream:

```java
List<Indexed<String>> indexed = Stream.of("a", "", "b")
        .filter(s -> !s.isBlank())
        .gather(StreamGatherers.zipWithIndex())
        .toList();  // [Indexed { index: 0, value: a }, Indexed { index: 1, value: b }]
```

`Indexed` is a record, so you can deconstruct it with a record pattern:

```java
if (indexed.getLast() instanceof Indexed<String>(long index, String value)) {
    System.out.println(index + ": " + value);  // 1: b
}
```

### zipWith

`zipWith` pairs each element of the stream with the next element of another source, and ends when either
runs out, so either side may be infinite:

```java
List<String> labelled = Stream.of("a", "b", "c")
        .gather(StreamGatherers.zipWith(List.of(1, 2), (letter, n) -> letter + n))
        .toList();  // [a1, b2]
```

* An element of the other source is read only when an element of the stream has arrived to pair it with. If the
  other source runs out first, the one stream element that found no partner has already been consumed, and is
  discarded.
* The `Iterable` overload calls `spliterator()` on the iterable at the start of each evaluation, so the gatherer
  is reusable as long as the iterable can be traversed more than once, as a collection can. An iterable that can
  only be traversed once supports one evaluation only.
* The `Stream` overload can be used for one evaluation only. A second use throws `IllegalStateException`. The
  gatherer does not close the other stream, so if it holds resources (a file, for example), close it yourself.

### Running a state machine

`stateful` takes a protonpack `StateMachine`. It stops pulling input as soon as the machine reaches a
terminal state. If the stream ends before that, it passes on whatever the machine's `finish` function
returns.

```java
// Emits a running total; stops once the total exceeds 10; emits the negated total if input runs out first.
StateMachine<Integer, Integer, Integer> runningTotal = StateMachine.create(
        () -> 0,
        (total, i) -> Transition.to(total + i, total + i),
        total -> total > 10,
        total -> Stream.of(-total));

Stream.of(3, 4, 5, 6).gather(StreamGatherers.stateful(runningTotal)).toList();  // [3, 7, 12]
Stream.of(1, 2, 3).gather(StreamGatherers.stateful(runningTotal)).toList();     // [1, 3, 6, -6]
```

## Behaviour notes

* All the gatherers are sequential (`Gatherer.ofSequential`). They still work in a parallel stream, but the
  gatherer stage itself runs on one thread.
* Lists emitted by `windowed`, `aggregate`, `aggregateOnListCondition` and `groupRuns` are unmodifiable.
  Each is a fresh list, so it is safe to hold on to.
* Elements may be null. `windowed` and the grouping gatherers keep nulls in the lists they emit.
* `windowed` throws `IllegalArgumentException` if `size` or `skip` is zero or negative. Every gatherer throws
  `NullPointerException` if given a null predicate, comparator or state machine.
* If `skip` is larger than `size`, `windowed` discards the elements between one window and the next.

## Building

The module is built by the parent POM's `jdk25` profile, which Maven turns on automatically when it runs on
JDK 25 or later. On an older JDK the module is skipped. From the repository root:

```bash
mvn -pl protonpack-gatherers -am verify
```
