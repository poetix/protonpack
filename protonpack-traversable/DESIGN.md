protonpack-traversable: design
==============================

Status: agreed design, not yet implemented.

## Purpose

`Traversable<T>` is a lazy, reusable, pull-based sequence with protonpack's operations built in as default
methods. It is modelled on Kotlin's `Sequence`, adapted to what plain Java can express.

It differs from `java.util.stream.Stream` in three ways:

- **Reusable.** Each call to `traverse()` starts a fresh pass over the source, as with `Iterable`. A `Stream`
  can be consumed only once.
- **Pull-based.** A consumer asks for one element at a time. This makes operations over several sequences
  (`zip`, `interleave`, `mergeWith`, `zipWithNext`) simple to write, where on streams protonpack needs a
  hand-written spliterator for each.
- **Sequential only.** There is no parallel mode. Use `stream().parallel()` when you need one.

## Module

| | |
|---|---|
| Artifact | `com.codepoetics:protonpack-traversable` |
| JPMS module | `com.codepoetics.protonpack.traversable` |
| Package | `com.codepoetics.protonpack.traversable` |
| Bytecode | Java 21 (`maven.compiler.release` 21) |
| Depends on | `protonpack` (`requires transitive`), for `Indexed`, `StateMachine` and `Streamable` |

Java 21 is the baseline because the sequence builder (below) runs on virtual threads, which are final from
Java 21. The build already requires JDK 21+, so the module goes in the default reactor, not in a profile.

There is no Java 8 or Java 17 flavour: this is a new API with no existing callers.

## Core types

```java
@FunctionalInterface
public interface Traversal<T extends @Nullable Object> extends AutoCloseable {
    boolean tryAdvance(Consumer<? super T> action);

    default void forEachRemaining(Consumer<? super T> action) {
        while (tryAdvance(action)) { }
    }

    @Override
    default void close() { }
}

@FunctionalInterface
public interface Traversable<T extends @Nullable Object> extends Iterable<T> {
    Traversal<T> traverse();

    default Iterator<T> iterator()       { ... }
    default Spliterator<T> spliterator() { ... }  // ORDERED, size unknown
    default Stream<T> stream()           { ... }
    default void forEach(Consumer<? super T> action) { traverse().forEachRemaining(action); }

    // all operations, as default methods
}
```

Reasons:

- `tryAdvance` is used instead of `hasNext`/`next`. With `hasNext`, every operator that may discard elements
  (filter, takeWhile, windowed, aggregate) has to look ahead and buffer one element. With `tryAdvance`, each
  operator is a small state machine with no lookahead. The lookahead buffer exists in one place only: the
  `Iterator` adapter.
- `Traversal` is a single-method interface, so a lambda can implement it. It is `Spliterator` without
  splitting, size estimates or characteristics, and adapts to one cheaply.
- `Traversable` extends `Iterable`, so it works in for-each loops. It also lets a single
  `flatMap(Function<? super T, ? extends Iterable<? extends U>>)` accept both traversables and collections.
  Separate `flatMap` overloads for `Traversable` and `Iterable` would have the same erasure and fail to compile.
- `Traversal` extends `AutoCloseable`, so that a traversal holding a resource (a generator's thread, an open
  file) can be released when its consumer stops early. See [Closing](#closing).
- `Traversable` does not extend `AutoCloseable`. It is reusable and holds nothing; any resource belongs to a
  single traversal.

### Closing

The contract for `close()`:

- `close()` does nothing by default and declares no checked exception, so a lambda can still implement
  `Traversal`.
- Calling `close()` more than once is safe. After `close()`, `tryAdvance` returns false.
- A traversal closes itself when it runs out of elements: once `tryAdvance` has returned false, the traversal
  has already released its resources. A resource can therefore only leak when a consumer stops early.
- An operator closes its upstream traversals when it is closed or runs out. Operators with several inputs
  (`zip`, `interleave`, `mergeWith`, `concat`) close every input, and close each input as soon as they have
  finished reading it.
- Terminal operations always close the traversal they read, in a `finally` block, whether they stop early, run
  to the end or throw.
- `stream()` registers `onClose(traversal::close)` on the stream it returns.

Users who write their own operators over an upstream `Traversal` must close the upstream in their own
`close()`. The javadoc for `Traversal` says so, and `Traversals` provides small base classes for operators with
one input and with several, which do it for them.

One case `close()` cannot reach: a for-each loop that leaves early with `break` or `return`.
`Iterable.iterator()` returns an `Iterator`, which has no `close()`, and the loop would not call it anyway. For
sources that hold resources (the sequence builder and `using`), a `java.lang.ref.Cleaner` registered on each
traversal closes it once the traversal is no longer reachable. That depends on garbage collection and may
happen late or never, so the javadoc for those sources recommends terminal operations or
`try (var t = traversable.traverse()) { ... }` instead of a for-each loop that may stop early.

### Single-use sources

Sources that can only be read once (`fromStream`, `fromIterator`) are wrapped by `constrainOnce()`, which
throws `IllegalStateException` if `traverse()` is called a second time. `constrainOnce()` is also public, for
callers who wrap such sources themselves.

## Naming

Where protonpack or the JDK already has a name for an operation, use it:

| Use | Not (Kotlin) |
|---|---|
| `limit(n)` | `take(n)` |
| `skip(n)` | `drop(n)` |
| `skipWhile`, `skipWhileInclusive` | `dropWhile` |
| `skipUntil`, `skipUntilInclusive` | |
| `takeWhile`, `takeWhileInclusive`, `takeUntil`, `takeUntilInclusive` | |
| `reject(p)` | `filterNot(p)` |
| `zipWithIndex()` | `withIndex()` |

Operations that only Kotlin has keep their Kotlin names: `mapNotNull`, `mapIndexed`, `filterIndexed`,
`chunked`, `windowed`, `zipWithNext`, `scan`, `fold`, `partition`, `groupBy`, `associate`, `associateBy`,
`associateWith`, `distinctBy`, `onEach`, `ifEmpty`, `joinToString`, `firstOrNull`, `lastOrNull`,
`singleOrNull`, `elementAt`, `none`.

## Operations that need a bound on T

Kotlin defines some operations as extension functions on a constrained receiver: `Sequence<Comparable>.sorted()`,
`Sequence<Sequence<T>>.flatten()`, `Sequence<Pair<K, V>>.toMap()`, `Sequence<Int>.sum()`. A Java instance method
cannot narrow the type of `this`, so these would need unchecked casts. We do not use unchecked casts. We use
three alternatives, in this order of preference.

### 1. Take a projection instead of bounding the receiver

The bounded operation becomes an instance method that takes a function into the bounded type. Passing
`x -> x` recovers the bounded form, and it compiles only if `T` meets the bound:

```java
t.sortedBy(x -> x)              // T must be Comparable
t.flatMap(x -> x)               // T must be Iterable
t.sumOfInt(Integer::intValue)
t.toMap(Pair::first, Pair::second)
```

Most of Kotlin's API already takes this form (`sortedBy`, `maxBy`, `sumOf`, `associateBy`), so it stays
recognisable.

### 2. Static functions, chained with `to`

`Traversables` holds the bounded forms as static methods:

```java
public final class Traversables {
    public static <T extends Comparable<? super T>> SortedTraversable<T> sorted(Traversable<T> t);
    public static <T extends Comparable<? super T>> @Nullable T max(Traversable<T> t);
    public static <T> Traversable<T> flatten(Traversable<? extends Iterable<? extends T>> t);
    public static int sumInts(Traversable<Integer> t);
    public static <K, V> PairTraversable<K, V> pairs(Traversable<? extends Map.Entry<K, V>> t);
    // ...
}
```

`to` applies any function to the traversable, so static functions, including ones users write, can be
chained:

```java
default <R extends @Nullable Object> R to(Function<? super Traversable<T>, R> f) {
    return f.apply(this);
}

int total = words.map(String::length).to(Traversables::sumInts);
```

### 3. Specialised subtypes

A subtype is used only where an operation produces information that later operations can use: see
`SortedTraversable` and `PairTraversable` below.

### Mapping from Kotlin

| Kotlin | Here |
|---|---|
| `sorted()`, `max()`, `min()` | `sortedBy(f)`, `maxBy(f)`, `minBy(f)`, `sorted(cmp)`; `Traversables.sorted`, `max`, `min` |
| `flatten()` | `flatMap(x -> x)`; `Traversables.flatten` |
| `sum()`, `average()` | `sumOfInt(f)`, `sumOfLong(f)`, `sumOfDouble(f)`, `averageOf(f)`; `Traversables.sumInts` etc. |
| `toMap()`, `unzip()` on pairs | `PairTraversable.toMap()`, `unzip()`; `toMap(kf, vf)` on any traversable |
| `filterNotNull()` | `Traversable<@NonNull T> filterNotNull()` |
| `filterIsInstance<R>()` | `filterIsInstance(Class<R>)` |
| `firstOrNull()` | `@Nullable T firstOrNull()`; also `first()`, which throws, and `firstOrElse(T)` |

Rejected alternatives:

- Self-typed generics (`Traversable<T, S extends Traversable<T, S>>`), so that subtypes keep their type through
  `filter` and similar. Every use site would carry the second type parameter. Subtypes override with covariant
  return types instead.
- A `sorted()` that throws `ClassCastException` at runtime if `T` is not `Comparable`, as `Stream.sorted()` does.
  It is not type-safe.
- `Optional`-returning finders. `Optional` cannot hold null, so `Optional<T>` is ambiguous when `T` is nullable.
  `firstOrNull()` with NullAway checking is safe and matches Kotlin.

`filterNotNull()` relies on `@NonNull` applied to a type variable, which JSpecify allows. NullAway's support for
it needs checking before implementation; if it falls short, use a static `Traversables.filterNotNull`.

## Primitives

Kotlin's `Sequence<Int>` boxes; there is no `IntSequence`. This module follows Kotlin and has no primitive
traversables in its first version. It provides:

- terminal operations that return primitives: `sumOfInt`, `sumOfLong`, `sumOfDouble`, `averageOf`, `minOfInt`
  and the like, `toIntArray(ToIntFunction)` and the like, `summaryStatistics(ToIntFunction)` and the like;
- `mapToInt`, `mapToLong` and `mapToDouble`, which return the JDK's `IntStream`, `LongStream` and
  `DoubleStream` for work where boxing matters.

Copying the whole API for `int`, `long` and `double` would triple the maintenance, as it did for the JDK's
streams, and Valhalla may make boxing cheap. If there is demand later, add a reduced `IntTraversable` (ranges,
`map`, `filter`, `limit`, `skip`, arithmetic terminals, `boxed()`), generated from one template.

## SortedTraversable

`SortedTraversable<T>` is a traversable known to be in order. It carries that order as `comparator()`, as
`SortedSet` does.

Produced by:

- `sorted(Comparator)` and `sortedBy(Function)`;
- `assumeSorted(Comparator)`, which does not sort. It compares each element with the previous one as it goes
  and throws `IllegalStateException` on the first element out of order.

Operations that keep the order override with a covariant return type: `filter`, `reject`, `limit`, `skip`, the
`take*` and `skip*` family, `distinct`, `onEach`. `map` and other operations that may change the order return a
plain `Traversable`.

Operations that rely on the order:

| Operation | Cost |
|---|---|
| `mergeWith(SortedTraversable<T>)` | sorted merge of two sequences |
| `union`, `intersect`, `subtract` | streaming, constant memory |
| `distinct()` | constant memory, no hash set |
| `groupRuns()` | no comparator argument needed |
| `min()` | first element |

Operations on two sorted traversables require them to use the same comparator, compared with `equals`, and
throw `IllegalArgumentException` otherwise.

## PairTraversable

```java
public record Pair<A extends @Nullable Object, B extends @Nullable Object>(A first, B second)
        implements Map.Entry<A, B> { ... }  // setValue throws UnsupportedOperationException

public interface PairTraversable<K extends @Nullable Object, V extends @Nullable Object>
        extends Traversable<Pair<K, V>> { ... }
```

`Pair` is a record, not `Map.entry`, because `Map.entry` rejects null keys and values.

Produced by `zip`, `associateWith`, `keyBy`, `Traversables.pairs(Map)` and `Traversables.pairs(Traversable)`.

Operations: `keys()`, `values()`, `mapKeys`, `mapValues`, `filterKeys`, `filterValues`, `swap`, `toMap()`,
`toMap(BinaryOperator)`, `groupByKey()`, `unzip()`. These follow `MapStream`. `filter` and the other
operations that keep pairs as pairs override with a covariant return type.

`zipWithIndex()` returns `Traversable<Indexed<T>>`, reusing protonpack's `Indexed`.

## Sequence builder

A generator in the style of Kotlin's `sequence { yield(x) }`:

```java
Traversable<Integer> fibonacci = Traversable.generate(out -> {
    int a = 0, b = 1;
    while (true) {
        out.emit(a);
        int next = a + b;
        a = b;
        b = next;
    }
});
```

```java
public interface Emitter<T extends @Nullable Object> {
    void emit(T item);
    void emitAll(Iterable<? extends T> items);
}
```

The method is `emit`, not `yield`. Since Java 14 `yield` is a restricted identifier, and an unqualified call to
a method named `yield` does not compile.

Behaviour:

- Each `traverse()` runs the body again from the start, on its own virtual thread. The thread starts on the
  first `tryAdvance`, not when `traverse()` is called.
- Strictly lazy, as in Kotlin: the body runs only until it emits the element the consumer asked for, then blocks
  until the next request. It never runs ahead.
- An exception thrown by the body is rethrown to the consumer from `tryAdvance`.
- The body runs on a different thread from the consumer. Thread-locals, scoped values and locks held by the
  consumer are not visible in the body. The javadoc must say so.
- Each element costs a thread handoff. The builder suits complex control flow; a hand-written `Traversal` or
  `generate(seed, next)` suits tight loops. Benchmark before release and put the figures in the javadoc.

Stopping early: a consumer that stops early (`limit`, `firstOrNull`, `takeWhile`) leaves the body's thread
blocked in `emit`. Closing the traversal interrupts that thread; the blocked `emit` throws an unchecked exception
that ends the body, and the body's `finally` blocks run. `close()` waits for the body to finish, so that any
resource the body holds has been released when `close()` returns. If the thread never started, `close()` only
marks the traversal closed.

Closing reaches the body through the rules in [Closing](#closing): terminal operations close what they read, and
operators close their upstream. The `Cleaner` covers for-each loops that stop early.

## Operations

Sources (static on `Traversable`):

- `of(T...)`, `empty()`, `from(Iterable)`;
- `fromStream(Stream)` and `fromIterator(Iterator)`, which are single-use;
- `iterate(seed, next)`, `iterate(seed, hasNext, next)`, `unfold(seed, Function<T, Optional<T>>)`;
- `range(int, int)`, `rangeClosed(int, int)` and their `long` forms (boxed);
- `repeat(T)`, `cycle(T...)`;
- `generate(Consumer<Emitter<T>>)`;
- `using(open, read)` and `lines(Path)`, `lines(Path, Charset)`, described below.

### Sources that hold resources

```java
static <R extends AutoCloseable, T extends @Nullable Object> Traversable<T> using(
        Callable<? extends R> open,
        Function<? super R, ? extends Traversable<T>> read)
```

Each `traverse()` calls `open`, then traverses `read.apply(resource)`. Closing the traversal, or reaching its
end, closes the inner traversal and then the resource. The resource is opened on the first `tryAdvance`, not by
`traverse()`, so a traversal that is never advanced opens nothing.

Exceptions thrown by `open` or by the resource's `close()` reach the consumer unchecked: `IOException` as
`UncheckedIOException`, other checked exceptions wrapped in `IllegalStateException`. If closing the inner
traversal and closing the resource both throw, the second exception is added to the first as suppressed.

`lines(path)` is `using(() -> Files.newBufferedReader(path), reader -> fromIterator(...))`: unlike
`Files.lines`, every traversal opens the file and closes it again.

Intermediate operations:

- transforming: `map`, `mapNotNull`, `mapIndexed`, `flatMap`, `flatMapStream`;
- filtering: `filter`, `reject`, `filterIndexed`, `filterIsInstance`, `filterNotNull`, `distinct`, `distinctBy`;
- slicing: `limit`, `skip`, `takeWhile`, `takeWhileInclusive`, `takeUntil`, `takeUntilInclusive`, `skipWhile`,
  `skipWhileInclusive`, `skipUntil`, `skipUntilInclusive`;
- grouping: `chunked`, `windowed(size, step, allowLesserSize)`, `aggregate(BiPredicate)`,
  `aggregateOnListCondition`, `groupRuns(Comparator)`;
- combining: `zip` (two and three inputs), `zipWithIndex`, `zipWithNext`, `interleave(selector, ...)`,
  `concat`, `plus`;
- stateful: `scan`, `statefully(StateMachine)`;
- other: `onEach`, `ifEmpty`, `sorted(Comparator)`, `sortedBy`, `constrainOnce`.

Terminal operations:

- `forEach`, `toList`, `toSet`, `toMap`, `toArray`, `collect(Collector)`, `toSeq`;
- `fold`, `reduce`, `count`, `anyMatch`, `allMatch`, `none`;
- `first`, `firstOrNull`, `firstOrElse`, `last`, `lastOrNull`, `single`, `singleOrNull`, `elementAt`;
- `groupBy`, `partition`, `associate`, `associateBy`, `associateWith`, `joinToString`;
- `minBy`, `maxBy`, `sumOfInt`, `sumOfLong`, `sumOfDouble`, `averageOf`, `toIntArray` and the like;
- `to(Function)`.

Streams:

- `stream()` returns a sequential `Stream`, which reads a fresh traversal. Closing the stream closes the
  traversal.
- `transformStream(Function<Stream<T>, Stream<U>>)` returns a traversable that runs the function on a fresh
  stream each time it is traversed, so it stays reusable. On JDK 25 this gives access to gatherers:
  `t.transformStream(s -> s.gather(StreamGatherers.groupRuns()))`.

## Implementation notes

- Each default method is a short call into a package-private final class that implements the operator as a
  `Traversal`. `Traversable` holds the API and its documentation; the operator classes hold the logic.
- Null checks on arguments with `Objects.requireNonNull` and a message naming the parameter, as in `Streamable`.
- JSpecify annotations throughout, checked by NullAway, as in the rest of the project.
- Tests: for each operation that `StreamUtils` also has, run both over the same inputs and compare the results,
  as `protonpack-gatherers` does. Test reuse explicitly: traverse every operator's result twice and expect the
  same elements.
- Test closing explicitly: for every operator, wrap the source in a traversal that records `close()`, and check
  that it is closed exactly once when the consumer runs to the end, stops early, throws, or closes a stream.
- PIT mutation testing through the existing `pitest` profile.

## Changes to protonpack

`Streamable` is deprecated in favour of `Traversable`. `protonpack` cannot depend on this module, so the
deprecation notice names `Traversable` in text, not with a `@link`. The adapters
`Traversables.from(Streamable)` and `Traversable.toStreamable()` live in this module.

## Delivery

1. `Traversal`, `Traversable`, sources, the operations above except those on the subtypes, projection-based
   terminals, `to` and `Traversables`, the stream bridge, the sequence builder, and the `Streamable` deprecation.
2. `SortedTraversable` and `PairTraversable`.
3. Primitive traversables, if there is demand.
