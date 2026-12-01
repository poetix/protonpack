protonpack-traversable: design
==============================

Status: agreed design, not yet implemented.

## Purpose

`Traversable<T>` is a lazy, reusable, pull-based sequence with protonpack's operations built in as default
methods. It is modelled on Kotlin's `Sequence`, adapted to what plain Java can express.

It differs from `java.util.stream.Stream` in three ways:

- **Reusable.** Each call to `iterator()` starts a fresh pass over the source, as with `Iterable`. A `Stream`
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
public interface Traversable<T extends @Nullable Object> extends Iterable<T> {
    @Override
    Iterator<T> iterator();

    default Stream<T> stream() { ... }  // sequential, ORDERED, size unknown
    default Cursor<T> cursor() { ... }

    // all operations, as default methods
}

public interface CloseableIterator<T extends @Nullable Object> extends Iterator<T>, AutoCloseable {
    @Override
    void close();  // no checked exception
}
```

As in Kotlin, where `Sequence` declares only `iterator()`, the single abstract method is `iterator()`. There is
no separate traversal type.

Reasons:

- Any `Iterable` becomes a `Traversable` with a method reference: `Traversable<T> t = list::iterator;`.
  `Traversable.from(Iterable)` exists for readability, but the method reference is all it does.
- `Traversable` extends `Iterable`, so it works in for-each loops. It also lets a single
  `flatMap(Function<? super T, ? extends Iterable<? extends U>>)` accept both traversables and collections.
  Separate `flatMap` overloads for `Traversable` and `Iterable` would have the same erasure and fail to compile.
- `stream()` is `StreamSupport.stream(Spliterators.spliteratorUnknownSize(iterator(), ORDERED), false)`. No
  adapter types are needed in either direction.
- `Traversable` does not extend `AutoCloseable`. It is reusable and holds nothing; any resource belongs to a
  single iterator.

Rejected alternative: a separate `Traversal<T>` cursor type with a single `boolean tryAdvance(Consumer)` method,
as in `Spliterator`. It makes operators slightly simpler to write, because an operator that may discard elements
(filter, takeWhile, windowed, aggregate) needs no lookahead, and it could extend `AutoCloseable` directly. Against
it: one more concept, adapters to and from `Iterator`, and no method-reference interop with `Iterable`. The
operator problem is internal and is solved by a base class (see [Implementation notes](#implementation-notes)),
and closing is handled below.

### Closing

`Iterator` has no `close()`, but some iterators hold resources: a generator's thread, an open file. Those
iterators also implement `AutoCloseable`, through `CloseableIterator`. Closing an iterator means: close it if it
is `AutoCloseable`, otherwise do nothing. `Traversals.close(Iterator)` does exactly that.

The contract:

- Every iterator the module creates is a `CloseableIterator`: sources, operators and cursors. Iterators supplied
  by users, such as `list::iterator`, need not be.
- `close()` declares no checked exception. Calling it more than once is safe. After `close()`, `hasNext()`
  returns false.
- An iterator closes itself when it runs out of elements: once `hasNext()` has returned false, the iterator has
  already released its resources. A resource can therefore only leak when a consumer stops early.
- An operator closes its upstream iterators when it is closed or runs out. Operators with several inputs (`zip`,
  `interleave`, `mergeWith`, `concat`) close every input, and close each input as soon as they have finished
  reading it.
- Terminal operations always close the iterator they read, in a `finally` block, whether they stop early, run to
  the end or throw.
- `stream()` registers `onClose(() -> Traversals.close(iterator))` on the stream it returns.

Users who write their own operators over an upstream iterator must close the upstream in their own `close()`.
The javadoc for `CloseableIterator` says so, and `Traversals` provides base classes for operators with one input
and with several, which do it for them.

Consumers have two ways to read a traversable:

- a for-each loop, for sources that hold no resources, or that the loop always reads to the end;
- `try (Cursor<T> cursor = traversable.cursor()) { ... }` when the source holds resources and the consumer may
  stop early. A `Cursor` is an `Iterator` and is `AutoCloseable`, and closes the iterator it wraps.

A for-each loop that leaves early with `break` or `return` cannot close its iterator: the loop does not call
`close()`, and `Iterable.iterator()` is not `AutoCloseable` anyway. For sources that hold resources (the sequence
builder and `using`), a `java.lang.ref.Cleaner` registered on each iterator closes it once the iterator is no
longer reachable. That depends on garbage collection and may happen late or never, so the javadoc for those
sources recommends terminal operations or a cursor instead of a for-each loop that may stop early.

### Single-use sources

Sources that can only be read once (`fromStream`, `fromIterator`) are wrapped by `constrainOnce()`, which
throws `IllegalStateException` if `iterator()` is called a second time. `constrainOnce()` is also public, for
callers who wrap such sources themselves.

## Cursors

Operations live on `Traversable`, so every `iterator()` starts from the beginning. That leaves no way to read
part of a source and then carry on from the same position: read a file's header, then process its body. With a
generator or an I/O source, starting again is costly or, for a single-use source, not allowed.

`Traversable.cursor()` returns a `Cursor<T>` for this:

```java
try (Cursor<String> cursor = Traversable.lines(path).cursor()) {
    Set<String> header = cursor.take(3).map(String::strip).toSet();
    cursor.skipWhile(String::isBlank);
    Map<String, List<String>> body = cursor.remaining().groupBy(line -> line.substring(0, 1));
}
```

`Cursor<T>` is a final class that implements `CloseableIterator<T>`: a peeking iterator, in the style of
Guava's `PeekingIterator`, with more reading methods. It wraps an iterator and holds at most one element of
lookahead, which `peek`, `takeWhile` and `skipWhile` need. `Cursor.over(Iterator<T>)` wraps any iterator, and
`Traversable.cursor()` is `Cursor.over(iterator())`.

| Method | Returns | Reads from the source |
|---|---|---|
| `hasNext()` | `boolean` | at most one element, into the lookahead |
| `peek()` | `T`; throws `NoSuchElementException` at the end | at most one element, into the lookahead |
| `peekOrNull()` | `@Nullable T`; null at the end | at most one element, into the lookahead |
| `next()` | `T`; throws `NoSuchElementException` at the end | one element |
| `nextOrNull()` | `@Nullable T` | one element |
| `nextIf(p)` | `boolean`: whether the next element matched `p` and was consumed | at most one element; an element that fails `p` stays in the lookahead |
| `expect(p, description)` | `T`; throws `NoSuchElementException` at the end, `IllegalStateException` if the next element fails `p` | one element; an element that fails `p` stays in the lookahead |
| `position()` | `long`: the number of elements consumed so far | nothing |
| `take(n)` | reusable `Traversable<T>` | up to `n` elements, immediately |
| `takeExactly(n)` | reusable `Traversable<T>`; throws `NoSuchElementException` if fewer than `n` remain | `n` elements, immediately |
| `takeWhile(p)` | reusable `Traversable<T>` | until an element fails `p`; that element stays in the lookahead |
| `skip(n)` | this `Cursor<T>` | up to `n` elements, immediately |
| `skipWhile(p)` | this `Cursor<T>` | until an element fails `p`; that element stays in the lookahead |
| `remaining()` | single-use `Traversable<T>` | lazily, as the result is consumed |
| `repeatedly(reader)` | `Cursor<R>` over records | one record per request, lazily |
| `close()` | | closes the underlying iterator |

`peekOrNull()` and `nextOrNull()` cannot tell the end of the source from a null element when `T` is nullable.
Use `hasNext()` with `peek()` or `next()` for such sources.

An element in the lookahead has not been consumed: `peek`, `hasNext` and a failed `nextIf` do not change
`position()`. The message of the exception thrown by `expect` gives the description, the position and the
element found, for example `expected END at element 41, found "ENDS"`. For a cursor over lines, the position
is the number of lines consumed, so the failing line is line `position() + 1`.

```java
try (Cursor<String> lines = Traversable.lines(path).cursor()) {
    lines.expect("BEGIN"::equals, "BEGIN");
    while (lines.nextIf(line -> line.startsWith("#"))) { }         // skip comment lines
    Traversable<String> body = lines.takeWhile(line -> !line.equals("END"));
    lines.expect("END"::equals, "END");
    if (lines.hasNext()) {
        throw new IllegalStateException("unexpected content after END at line " + (lines.position() + 1));
    }
}
```

### Non-goal: character-level parsing

`Cursor` is for formats whose elements are coarse: lines, records, rows. Each element goes through
`hasNext`, `next` and the lookahead buffer, and that cost is small next to reading and processing a line.
It is not small next to a single character. A lexer over `Cursor<Character>` works, but it is slower than a
`String` with an index and no clearer, so the module does not present `Cursor` as a parsing tool and has no
parsing examples. The character sources (`chars`, `codePoints`) are general-purpose sources, not a parsing
API, and character-level parsing is not a reason to add a primitive `CharCursor`.

If that changes, a JMH benchmark of a small expression parser against the `String`-and-index equivalent should
come first.

### Reading eagerly

`take` and `takeWhile` read their elements when they are called and return a `Traversable` backed by a buffer
of those elements. Because the elements are in memory, the result can be traversed any number of times,
transformed, or collected into whatever the caller needs. The cursor's position is fixed when the call returns.

A lazy view would make the position depend on the order in which results are consumed. After
`var header = cursor.take(3); var body = cursor.remaining();`, whichever is consumed first would receive the
first three elements. Preventing that would need a rule (throw while a view is still open) or automatic
buffering of the view when the cursor moves on; both are complex and surprising. The buffer holds only the
elements the caller asked for.

`takeWhile` has no bound on the number of elements it reads. For a long prefix that should not be held in
memory, use `remaining()` with lazy operations.

### remaining()

`remaining()` returns a single-use `Traversable` over the rest of the cursor, starting with the element in the
lookahead if there is one. It gives the whole operation set over the rest of the source without copying the
operations onto `Cursor`.

- Closing an iterator of the result does not close the cursor. Whoever called `cursor()` owns the cursor and
  closes it, normally with try-with-resources. This makes `cursor.remaining().limit(3).toList()` followed by
  further reading work as expected.
- A lazy operator reads one element past the last one it passes on in some cases, and cannot return that
  element to the cursor. `cursor.remaining().takeWhile(p)` loses the first element that fails `p`. The javadoc
  for `remaining()` says so and points to `cursor.takeWhile(p)` where the next element matters.
- Calling a reading method on the cursor while an iterator of `remaining()` is still in use interleaves the two:
  each element goes to whichever asks first. The javadoc says so; the cursor does not check for it.

### Records: repeatedly()

```java
<R extends @Nullable Object> Cursor<R> repeatedly(Function<? super Cursor<T>, ? extends R> reader)
```

`repeatedly` returns a cursor over records. Each time the record cursor needs an element, it checks
`hasNext()` on this cursor; if there is a next element, it calls `reader`, which reads one record from this
cursor and returns it. The reader runs on the calling thread inside `hasNext`, so the record cursor is lazy
without buffering more than its own one-record lookahead, and needs no generator thread.

Returning a `Cursor` rather than a `Traversable` gives records the same tools as their source: `peek`,
`takeWhile`, a further `repeatedly`, and `remaining()` for the whole operation set. Parsing can nest, for example
reading records until a sentinel record and then reading a trailer with a different reader.

Worked example. The input is three header lines, then zero or more blank lines, then zero or more chunks, each of
two data lines followed by zero or more blank lines:

```java
record Chunk(String first, String second) { }

try (Cursor<String> lines = Traversable.lines(path).cursor()) {
    Traversable<String> header = lines.takeExactly(3);
    lines.skipWhile(String::isBlank);

    Cursor<Chunk> chunks = lines.repeatedly(c -> {
        Chunk chunk = new Chunk(c.next(), c.next());  // second next() throws if the input is truncated
        c.skipWhile(String::isBlank);
        return chunk;
    });

    Map<String, List<Chunk>> byFirst = chunks.remaining().groupBy(Chunk::first);
}
```

The reader consumes the separators that follow its record, so the record cursor's `hasNext()` is true exactly
when another record starts. Readers that consume leading separators instead would be called at the end of input
with only separators left, and would have no record to return.

Rules:

- **Shared position.** The record cursor and its source share one position. When the record cursor holds a
  record in its lookahead (after `hasNext`, `peek`, `takeWhile` or `skipWhile`), the source has already read
  past that record. Reading the source directly at that point throws `IllegalStateException`; the source cursor
  knows that a derived cursor holds its lookahead. Once the record cursor's lookahead is empty again, reading
  the source directly is allowed.
- **Progress.** If a call to `reader` returns without consuming any element of the source, the record cursor
  throws `IllegalStateException` rather than loop forever. The source cursor counts the elements it has read,
  which makes this check cheap.
- **Ownership.** Closing the record cursor does not close the source cursor, as for `remaining()`. Whoever owns
  the source cursor closes it.
- **Exceptions** thrown by `reader` reach the caller of the record cursor's reading method. The source cursor is
  left wherever the reader stopped.

### Closing a cursor

A `Cursor` closes its underlying iterator when it is closed. Running out of elements closes the underlying
iterator, as for any iterator the module creates, but the cursor stays usable: its reading methods report the
end. The `Cleaner` backstop applies to cursors over generator and resource-backed sources, as it does to their
iterators.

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

- Each `iterator()` runs the body again from the start, on its own virtual thread. The thread starts on the
  first `hasNext` or `next`, not when `iterator()` is called.
- Strictly lazy, as in Kotlin: the body runs only until it emits the element the consumer asked for, then blocks
  until the next request. It never runs ahead.
- An exception thrown by the body is rethrown to the consumer from `hasNext` or `next`.
- The body runs on a different thread from the consumer. Thread-locals, scoped values and locks held by the
  consumer are not visible in the body. The javadoc must say so.
- Each element costs a thread handoff. The builder suits complex control flow; a hand-written iterator or
  `generate(seed, next)` suits tight loops. Benchmark before release and put the figures in the javadoc.

Stopping early: a consumer that stops early (`limit`, `firstOrNull`, `takeWhile`) leaves the body's thread
blocked in `emit`. Closing the iterator interrupts that thread; the blocked `emit` throws an unchecked exception
that ends the body, and the body's `finally` blocks run. `close()` waits for the body to finish, so that any
resource the body holds has been released when `close()` returns. If the thread never started, `close()` only
marks the iterator closed.

Closing reaches the body through the rules in [Closing](#closing): terminal operations close what they read, and
operators close their upstream. The `Cleaner` covers for-each loops that stop early.

## Operations

Sources (static on `Traversable`):

- `of(T...)`, `empty()`, `from(Iterable)`;
- `fromStream(Stream)` and `fromIterator(Iterator)`, which are single-use;
- `iterate(seed, next)`, `iterate(seed, hasNext, next)`, `unfold(seed, Function<T, Optional<T>>)`;
- `range(int, int)`, `rangeClosed(int, int)` and their `long` forms (boxed);
- `chars(CharSequence)` and `codePoints(CharSequence)` (boxed);
- `repeat(T)`, `cycle(T...)`;
- `generate(Consumer<Emitter<T>>)`;
- `using(open, read)` and `lines(Path)`, `lines(Path, Charset)`, described below.

### Sources that hold resources

```java
static <R extends AutoCloseable, T extends @Nullable Object> Traversable<T> using(
        Callable<? extends R> open,
        Function<? super R, ? extends Traversable<T>> read)
```

Each `iterator()` calls `open`, then iterates over `read.apply(resource)`. Closing the iterator, or reaching its
end, closes the inner iterator and then the resource. The resource is opened on the first `hasNext` or `next`,
not by `iterator()`, so an iterator that is never advanced opens nothing.

Exceptions thrown by `open` or by the resource's `close()` reach the consumer unchecked: `IOException` as
`UncheckedIOException`, other checked exceptions wrapped in `IllegalStateException`. If closing the inner
iterator and closing the resource both throw, the second exception is added to the first as suppressed.

`lines(path)` is `using(() -> Files.newBufferedReader(path), reader -> fromIterator(...))`: unlike
`Files.lines`, every iteration opens the file and closes it again.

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

- `stream()` returns a sequential `Stream`, which reads a fresh iterator. Closing the stream closes the
  iterator.
- `transformStream(Function<Stream<T>, Stream<U>>)` returns a traversable that runs the function on a fresh
  stream each time it is traversed, so it stays reusable. On JDK 25 this gives access to gatherers:
  `t.transformStream(s -> s.gather(StreamGatherers.groupRuns()))`.

## Implementation notes

### Pipeline nodes

Built-in operations return nodes: instances of package-private final classes in a sealed hierarchy that
implements `Traversable`, one class per operation. A node holds its upstream and its arguments, so
`t.map(f).filter(p)` is the tree `Filter(Map(t, f), p)`. `iterator()` on a node builds that node's iterator over
its upstream's iterator, so execution is a chain of composed iterators. `Traversable` holds the API and its
documentation; the node and iterator classes hold the logic. Traversables supplied by users are leaves that
the module cannot inspect.

The pipeline is not interpreted. A loop that dispatches on node type for each element and each operator does
more work per element than composed iterators, and puts an `interpret` frame in every stack trace where
composition names the operator.

There is also no separate optimiser that rewrites a whole tree. In a lazy pull pipeline, the cheap rewrites
happen without one: `map(f).limit(n)` only calls `f` on elements that are requested. Rewrites that would skip
calls to user functions, such as dropping a `map` before `count()`, change behaviour, as when `Stream.count()`
stopped running `peek` actions in Java 9. Every rewrite worth having looks only at a node and its immediate
upstream, or at a property that flows down the pipeline, so it can be done locally.

#### Rewrites when a node is built

A node class overrides the operations it can do better, and the override returns a different node. The rewrite
happens once, when the pipeline is built, not on each `iterator()` call.

| Pipeline | Becomes | Gain |
|---|---|---|
| `sorted(c).limit(k)` | top-k with a bounded heap | O(n log k) time and O(k) memory instead of sorting everything |
| `sorted(c).first()`, `sorted(c).firstOrNull()` | a minimum scan | O(n), no buffering |
| `sorted(c).distinct()` | adjacent duplicate removal | no hash set (`SortedTraversable.distinct()`) |
| `skip(n)`, `limit(n)` on a `List` source | a source over a sublist view | no elements read and discarded |
| `elementAt(n)`, `last()` on a `List` source | direct index | O(1) |
| `count()` with a known size | the size | O(1); only when no user function would be skipped |

`sorted` is stable, so its rewrites must be too: the top-k heap breaks ties by encounter order, and the minimum
scan keeps the first of equal elements. A rewrite may call the comparator a different number of times than
the plain pipeline. The javadoc for `sorted` says that comparators must have no side effects; the JDK already
assumes this.

#### Properties that flow down the pipeline

Each node reports, from its upstream's properties:

- `knownSize()`, an `OptionalLong`: a `List` or array source has one; `map`, `zipWithIndex` and `onEach` keep
  it; `limit(n)` and `skip(n)` adjust it; `filter`, `flatMap` and `takeWhile` lose it. `toList()` and
  `toArray()` use it to pre-size, and `count()` uses it as above.
- random access: whether the node is a `List` source, possibly behind `skip` and `limit`.
- sortedness, which is a type rather than a flag: `SortedTraversable`.

These are package-private. `knownSize()` may become public later if users need it.

#### Describing a pipeline

`toString()` on a node describes the pipeline, for example `List[1000].map(…).filter(…).limit(10)`, using the
source's size where it is known. This is for debugging and is not a stable format.

#### Push-based terminal operations (later)

Terminal operations such as `toList()` and `forEach` could push elements through `map`, `filter` and `flatMap`
instead of pulling them with `hasNext` and `next`. That avoids the second virtual call per element and the
filter's lookahead buffer, and is how `java.util.stream` runs internally. A node would override a package-private
push method, which by default reads its own iterator, so only the operators that matter need a push version.
This is not in the first version; add it if JMH shows that the duplication pays.

### Other notes

- Operators extend an `AbstractIterator`-style base class, as in Guava. An operator implements one method,
  `computeNext()`, which returns the next element or calls `endOfData()`. The base class implements `hasNext` and
  `next` with a one-element buffer and a state flag, and closes the operator when it reaches the end. This keeps
  operators that may discard elements (filter, takeWhile, windowed, aggregate) as simple as a `tryAdvance`
  implementation would be. The public `Traversals` base classes for user-written operators are built on it.
- Null checks on arguments with `Objects.requireNonNull` and a message naming the parameter, as in `Streamable`.
- JSpecify annotations throughout, checked by NullAway, as in the rest of the project.
- Tests: for each operation that `StreamUtils` also has, run both over the same inputs and compare the results,
  as `protonpack-gatherers` does. Test reuse explicitly: traverse every operator's result twice and expect the
  same elements.
- Test closing explicitly: for every operator, wrap the source in an iterator that records `close()`, and check
  that it is closed exactly once when the consumer runs to the end, stops early, throws, or closes a stream.
- Test each construction-time rewrite against the same pipeline without the rewrite, including ties for the
  stability of `sorted`, and check that `knownSize()` matches the number of elements actually produced.
- Test cursors for position: after each reading method, check which element `next()` returns, including after
  `takeWhile` and `skipWhile` leave an element in the lookahead, and that `remaining()` starts with it.
- PIT mutation testing through the existing `pitest` profile.

## Changes to protonpack

`Streamable` is deprecated in favour of `Traversable`. `protonpack` cannot depend on this module, so the
deprecation notice names `Traversable` in text, not with a `@link`. The adapters
`Traversables.from(Streamable)` and `Traversable.toStreamable()` live in this module.

## Delivery

1. `Traversable`, `CloseableIterator`, sources, the operations above except those on the subtypes, projection-based
   terminals, `to` and `Traversables`, the stream bridge, the sequence builder, `Cursor` with `repeatedly`, and the `Streamable`
   deprecation.
2. `SortedTraversable` and `PairTraversable`.
3. Primitive traversables, if there is demand.
