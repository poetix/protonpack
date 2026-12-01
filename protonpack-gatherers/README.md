protonpack-gatherers
====================

Protonpack's stream operations as [Stream Gatherers](https://openjdk.org/jeps/485), for Java 25 and later; `zipWith`, `mergeWith`, `mergeToListWith` and `interleaveWith` also read a second source while they run. Gatherers became final in Java 24, and this module is compiled for Java 25, so on Java 17-23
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
    <version>2.0-RC1</version> <!-- release candidate; 2.0 is not yet released -->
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
`StreamUtils.groupRuns` rejects them. `interleaveWith` gives the same output as `StreamUtils.interleaveBy`, but when
downstream stops early it has read one element fewer (see [interleaveWith](#interleavewith)). The test suite checks the rest by running every gatherer and its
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
| `mergeWith(other, unitSupplier, merger)` | `O` | At each step, folds the next element of the stream and the next element of `other`, those that are present, into a fresh unit, as `StreamUtils.merge(unitSupplier, merger, stream, other)` does. Ends when both have run out. See [mergeWith](#mergewith-and-mergetolistwith). |
| `mergeToListWith(other)` | `List<T>` | As `mergeWith`, but passes on a list of each step's elements, as `StreamUtils.mergeToList(stream, other)` does. |
| `interleaveWith(other, selector)` | `T` | Interleaves the stream (index 0) with `other` (index 1), using a `ListSelector` to choose which to take next, as `StreamUtils.interleaveBy(selector, stream, other)` does. Ends when both have run out. See [interleaveWith](#interleavewith). |

Some `StreamUtils` operations have no gatherer, because the JDK already covers them:

| `StreamUtils` | Use instead |
| --- | --- |
| `takeWhile` | `Stream.takeWhile` |
| `skipWhile` | `Stream.dropWhile` |
| `aggregate(stream, size)` (fixed-size groups) | `Gatherers.windowFixed(size)` |

`zip`, `merge`, `mergeToList` and `interleaveBy` have the gatherers `zipWith`, `mergeWith`, `mergeToListWith` and
`interleaveWith`, which combine the stream with one other source. To merge or interleave three or more sources, use
`StreamUtils.merge`, `StreamUtils.mergeToList` or `StreamUtils.interleaveBy`.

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

### mergeWith and mergeToListWith

`mergeWith` takes the next element of the stream and the next element of the other source at each step, and folds
those that are present into a fresh unit value, the stream's element first. It ends when both have run out, so once
the stream ends, the rest of the other source is merged one element per step:

```java
List<Integer> sums = Stream.of(1, 2, 3)
        .gather(StreamGatherers.mergeWith(List.of(10, 20), () -> 0, Integer::sum))
        .toList();  // [11, 22, 3]

List<List<String>> rows = Stream.of("a", "b")
        .gather(StreamGatherers.mergeToListWith(List.of("x", "y", "z")))
        .toList();  // [[a, x], [b, y], [z]]
```

* Each step reads one element of the stream, then one element of the other source, then gets the unit and folds,
  as `StreamUtils.merge` does. Neither side is read past the last step that downstream accepts, so either side may
  be infinite if something downstream, such as `limit`, ends the pipeline.
* Elements may be null. The lists from `mergeToListWith` are unmodifiable.
* The `Iterable` and `Stream` overloads can be reused, or not, as for `zipWith`.

### interleaveWith

`interleaveWith(other, selector)` takes a `ListSelector<? super T>`, as `StreamUtils.interleaveBy` does. The
selector is given a two-element list holding the next element of the stream (index 0) and of the other source
(index 1), with null for a side that has run out, and returns the index of the element to take next. It can be a
lambda for the element type:

```java
List<Integer> evensFirst = Stream.of(1, 3, 5)
        .gather(StreamGatherers.interleaveWith(List.of(2, 4), options -> options.get(1) != null ? 1 : 0))
        .toList();  // [2, 4, 1, 3, 5]
```

`Selectors`, in `com.codepoetics.protonpack.selectors`, has ready-made ones:

```java
List<Integer> sorted = Stream.of(1, 4, 9)
        .gather(StreamGatherers.interleaveWith(List.of(2, 3, 10), Selectors.takeMin()))
        .toList();  // [1, 2, 3, 4, 9, 10]

List<String> alternating = Stream.of("a", "b", "c")
        .gather(StreamGatherers.interleaveWith(List.of("x"), Selectors.roundRobin()))
        .toList();  // [a, x, b, c]
```

* The selector is called with the same lists, in the same order, as in `StreamUtils.interleaveBy`, so a stateful
  selector such as `roundRobin`, `takeMin` or `takeMax` gives the same output. Those selectors are stateful: use a
  new one for each evaluation.
* The first element of the other source is read when the first element of the stream arrives, or when the stream
  turns out to be empty. After that, each side is read only when the element it last supplied has been passed on.
  Once the stream ends, the selector keeps choosing among what is left of the other source.
* Either side may be infinite if something downstream ends the pipeline:

  ```java
  List<Integer> withSeparators = Stream.of(1, 2, 3)
          .gather(StreamGatherers.interleaveWith(Stream.generate(() -> 0), Selectors.roundRobin()))
          .limit(5)
          .toList();  // [1, 0, 2, 0, 3]
  ```

* When downstream stops taking elements, `StreamUtils.interleaveBy` has already read the next element from the
  side that supplied the last one. `interleaveWith` does not read it.
* Elements must not be null. As in `StreamUtils.interleaveBy`, a null element is taken to mean that its side has run
  out: it is not passed on, and nothing more is read from that side.
* The list given to the selector is an unmodifiable snapshot, a new one for each call, so the selector may keep it.
* If the selector returns an index other than 0 or 1, the pipeline fails with `IndexOutOfBoundsException`; if it
  returns the index of a side that has run out, it fails with `IllegalStateException`, as in
  `StreamUtils.interleaveBy`.
* The `Iterable` overload can be reused if the iterable can be traversed more than once and the selector is
  stateless. The `Stream` overload can be used for one evaluation only, and does not close the other stream.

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
* Lists emitted by `windowed`, `aggregate`, `aggregateOnListCondition`, `groupRuns` and `mergeToListWith` are
  unmodifiable.
  Each is a fresh list, so it is safe to hold on to.
* Elements may be null, except in `interleaveWith`, which takes a null as the end of its side. `windowed`, the
  grouping gatherers and `mergeToListWith` keep nulls in the lists they emit.
* `windowed` throws `IllegalArgumentException` if `size` or `skip` is zero or negative. Every gatherer throws
  `NullPointerException` if given a null argument, such as a predicate, comparator, state machine, other source,
  selector or merger.
* If `skip` is larger than `size`, `windowed` discards the elements between one window and the next.

## Building

The module is built by the parent POM's `jdk25` profile, which Maven turns on automatically when it runs on
JDK 25 or later. On an older JDK the module is skipped. From the repository root:

```bash
mvn -pl protonpack-gatherers -am verify
```
