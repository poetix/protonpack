# Changelog

## 1.17 (unreleased)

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
* `Seq.of(Stream)` and `Streamable.toSeq()` now consume the stream sequentially, so a parallel stream gives the same
  sequence as a sequential one (the reverse of the encounter order). Before, a parallel stream gave the items in an
  order that depended on how the stream was split.
* `Seq.equals` and `Seq.hashCode` now walk the sequence in a loop. Before, they recursed once per item, and a
  sequence of a few thousand items could fail with `StackOverflowError`.
* Added `ListSelector` and `StreamUtils.interleaveBy`.
* Fixed: selectors written as lambdas for a concrete element type failed with `ClassCastException` in `interleave`
  (#43). `interleaveBy` is the fix, and `interleave` is unchanged.

2.x (Java 17+) is developed separately. Earlier history is in git.
