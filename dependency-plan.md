- get rid of "attached" nodes, replace with typed value (heap object, array, literal) instead
- split in forward-propagation passes in sorted graph, to propagate as many values as possible during turn
- update customizations across compiler

- introduce context-sensitive analysis with instance type context
- defer analysis of part of a program which is not reachable with current type set (branch with instanceof operand)

# MVP plan

Fast analysis is out of scope for the MVP: `FastDependencyAnalyzer` is turned into a stub that throws.

## Agreed design

- Values: `HeapObject` (one per type; string constants produce `HeapObject(java.lang.String)`),
  `HeapArray` (per allocation site, owns item node), `ClassLiteral`. No "attached" array-item / class-value nodes.
- Arrays are not distinguished by degree starting from 4: `E[4]` means "4 or more dimensions" (`ArrayDegreeLimit`).
  Applied to all `HeapArray`s and `ClassLiteral`s on creation, otherwise `newInstance(array.getClass(), n)` can grow
  dimensions forever. Contents are still tracked per array.
  - Filters for 4+ dimensions match by base type; items of `E[4]` can be both `E[3]` and `E[4]`.
  - `getComponentType` of `E[4]` gives `E[3]` and `E[4]`: use `propagateComponentType`.
  - Casts to 4+ dimensions are never eliminated.
  - Known limitation: metaprogramming gets no permutations for classes of arrays with 5+ dimensions, even for constants.
- `Class` is always represented by `ClassLiteral`, `getHeapObjectType("java.lang.Class")` throws. The analysis does not
  know what `ClassInfo.classObject()` returns, so its result is empty: methods that return or use it must get literals from
  a dependency listener.
- No graph optimizations: one IR variable -> one node (`DataFlowGraphBuilder` removed), no domains.
- No per-transition filters. Casts set `typeFilter` on the receiver node.
- Filtering is lazy: values are stored unfiltered as pending, filter (node `typeFilter` + `ClassFilter`s)
  is applied when a node's pending values are committed in the ordered pass.
- Turn:
  1. run deferred tasks (process methods, `classReached`/`methodReached`, plugins);
  2. order nodes reachable from start nodes (reverse post-order);
  3. settle new transitions and new consumers of start nodes (feed them existing persistent values);
  4. ordered passes until nothing changes; consumers run inline.
- Start nodes: a node outside the current graph that receives pending values; a node with existing values
  that gets a new transition or consumer. Fixed point = a turn that produced no new start nodes and no deferred tasks.
- Consumers are settled by count (`settledConsumerCount`): ordered pass calls only settled consumers,
  settling feeds new ones with the persistent set, so no value is delivered twice.
- Interruptor is checked once per turn.

## Phase A: engine (`org.teavm.dependency`)

Done:
- turn loop termination, start-node scheduling, in-graph check (`orderingState == 2`), reset between turns;
- null guards for `transitions`/`transitionList`, deterministic iteration via `transitionList`;
- settling of consumers;
- lazy filtering, `ClassFilter` check restored;
- cast: guard for null receiver, removed leftover of old optimizer;
- clone: propagate cloned array into receiver, item type fixed;
- `VirtualCallConsumer` uses plain `connect` (target `this` node already has owner class filter);
- `ExactTypeFilter` matches any number of values of the same type; `SuperArrayFilter` compiles;
- interruptor revived; string initial value of fields propagated again;
- clone: local map (array type -> cloned array) per clone instruction, so cycles terminate;
- `StringLiteral` removed;
- one IR variable -> one node.

- multi-dimensional `createArray`: chain of nested `HeapArray`s;
- reflection intrinsics in `DependencyGraphBuilder` (`getComponentType`, `getSuperclass`, `getInterfaces`)
  use `ClassLiteral`; `getInterfaces` creates one `HeapArray` of `Class` per call site;
- `PreciseDependencyAnalyzer`: attached-node factories and domain optimization flag removed;
- `FastDependencyAnalyzer` is a stub that throws; `FastInstructionAnalyzer`, `FastVirtualCallConsumer` removed;
- leftovers removed: `PendingTypes`, `ConsumerWithNode`, `TypeSet.transitions/consumers/invalidate/cleanup`,
  `DependencyTypeFilter.tryExtract`;
- `DependencyAgent` write API: `getHeapObjectType`, `createHeapArrayType`, `getClassLiteralType`
  instead of `getType`;
- methods submitted from `completing` are processed (once, after all listeners).

Remaining:
- logging (`shouldLog`) of propagated values.

## Phase B: read API and compiler code that reads results

- Design `ValueDependencyInfo` that reflects actual shape of values (heap objects, arrays with item info,
  class literals). `getTypes`/`hasType`/`hasMoreTypesThan` must not count the same `ValueType`
  twice (many `HeapArray`s share one).
- Implement `TypeSet.hasType(ValueType)`.
- Update readers: `ClassInference`, `ClassMetadataRequirements`, reflection generators of JS, C and Wasm GC
  backends, `TeaVM`, `JavaScriptTarget`, `CTarget`, `WasmGCDependencies`.

## Phase C: dependency plugins

Done.

Rewrite patterns:
- reading array items: `DependencyNode.readArrayItems(target)`;
- writing array items: `DependencyNode.writeArrayItems(source)`;
- `getClassValueNode().addConsumer`: `DependencyNode.addClassLiteralConsumer` / `addClassNameConsumer`;
- `getClassValueNode().propagate`: propagation of `ClassLiteral`;
- creating arrays with contents: `createHeapArrayType(itemType, items...)`, propagate the array.

Modules: core (reflection, lowlevel, wasm dependencies), classlib, jso/impl, platform, ~~html4j~~,
metaprogramming/impl, tools/junit.

## Phase D: verification

~~- fix `TransitionTest`, `SuperArrayFilterTest`, `ClassValueTest`;~~
~~- smoke test `BufferedWriterTest` on Wasm GC;~~
~~- compare `getReachableMethods()` with master on several tests; every difference must be explained;~~ nothing added;
  everything lost comes from bidirectional linking of array items in the old analysis;
~~- compare type sets of all variables, on the bootstrap compiler and on test classes;~~ two regressions found, a third one later, see below;
- fix the regressions, add a test for each;
~~- checkstyle; compiler performance via `/compiler-benchmarks`.~~ optimizations after all features complete.

### Regressions to fix

Invisible to the existing tests.

**`Class.forName` returns classes unknown to the analysis.** `TClass.fillNameMap` puts every class with name metadata into
the map, not only those allowed by `ReflectionPolicy.isClassFoundByName`, but literals are propagated only for the latter.

The inconsistency is old: the old analysis didn't know these classes either, it only added `Class` without a literal to
the result. No constructors were linked for them, so `newInstance()`, `getInterfaces()` etc. were unreliable, but virtual
calls on the result were correct. Now that `Class` without a literal is not allowed, such calls can be resolved to a wrong
method, when all of these are true:
- the name is computed (constant names are resolved at compile time);
- the class is not allowed by the policy;
- no allowed class is reachable, since any literal is enough to resolve calls on `Class`.

Reproduced in JS:

    Object c = Class.forName(computedNameOfClassNotInPolicy());
    pick(false, new Other(), c).toString(); // pick returns its 2nd or 3rd argument; wrong toString() is called

Decision: follow the policy at run time, `forName` throws `ClassNotFoundException` for classes that the policy doesn't
allow. This makes run time consistent with the analysis and with the documentation, and fixes both the regression and the
old inconsistency. Requires:
- a flag in class metadata (all backends), checked by `fillNameMap`;
- constant names must keep working without the policy, see `ClassTest.instanceCreatedThoughReflectionWithConstantName`;
- a test for the example above, and a test that `forName` throws for a class that is not allowed;
- an entry in release notes: programs that find such classes by accident (e.g. to compare them or print a name) will break.

Rejected: propagate literals of all classes that need a name. `forName(...).newInstance()` would link constructors of
almost every class, since `Object.toString()` uses the class name.

The change doesn't depend on the rest of the refactoring and can be done separately.

### Not a regression

The old analysis behaves the same: `Outer.class.getDeclaredClasses()[0].getSuperclass()` fails in JS
with `TypeError`, cause is not investigated.

## Validation of each step

Every feature or optimization after the MVP is validated by comparing the analysis before and after the step. Tests alone
are not enough: they passed with both regressions above.

Baseline is the last validated commit, not the original analysis. The first one is the MVP with both regressions fixed.
Compare one step at a time, otherwise differences can't be attributed.

### What to expect

| Step | Type sets, class literals, reachable methods |
|---|---|
| Optimization | identical |
| Context-sensitive analysis | same or smaller, after uniting contexts of each variable |
| Deferred `instanceof` branches | same or smaller, some methods disappear |
| Bug fix | larger only where the bug was |

Anything else is a bug until explained.

### Procedure

1. **Input.** Compile the same programs with both versions: the bootstrap compiler (one large program) and all test classes
   on JS, C and Wasm GC (many small ones, they cover reflection, JSO and plugins). Both are needed: the bootstrap
   compiler showed neither regression. The bytecode being compiled must be the same for both versions, only the compiler
   differs. In case of the bootstrap compiler this means taking its classes from the baseline.
2. **Determinism.** Run the new version twice, dumps must be identical.
3. **Dump** from `DependencyListener.complete()`, since `cleanup()` drops the graph before code generation. For each
   parameter, result, thrown value, field and IR variable: type set and class literals. Also graph edges, array item
   nodes, receivers of virtual calls, dereferenced variables. Match by method and variable index, not by node, so that
   merging of nodes doesn't matter. Exclude methods whose programs differ; pair generated proxies by their bodies, since
   their numbers are not stable.
4. **Reachable methods and fields** first: cheap, and differences are easy to read.
5. **Type sets.** For an optimization, stop here if everything is identical.
6. **Explain each lost value** by walking edges of the baseline graph back to the first place where it is lost:
   the source lost it too; the call edge is gone because the receiver lost the type; the source is not reachable anymore;
   or the step removes this flow by design. An edge that is gone without such a reason is a bug. Values that come from
   consumers (`getClass()`, exceptions, plugins) have no edges and need separate rules.
7. **Emptied sets.** List variables that became empty and are dereferenced in a reachable method. This is the best
   indicator of unsoundness, look at each group.
8. **Don't stop at "lost by design".** `Array.newInstance` regression was first attributed to array item linking, which was
   true, but the old linking compensated for a missing value. Check that the value can't exist at run time.
9. **Reproduce** each suspicion with a small program on JVM, baseline and new version. The type set should affect which
   method is called: mix the value with an unrelated class that overrides the same method.

### Checks that don't need a baseline

- Fixed point: for each transition, all values of the source that pass filters are in the destination; nothing is pending.
- Virtual calls: for each value of a receiver, the target is linked, `this`, arguments and result flow through.

They catch errors in the engine (ordering, settling, filters, merging), but not values that were never created, like in
both regressions. They must be adjusted when edges change shape (exceptions as edges, merged nodes, contexts). Consider
making them a debug option, like `teavm.tests.checkIr`.

### Tools

Everything is in `build/pta/compare`, which is not tracked by git and is removed by `clean`:
- `baseline`, `old.cp`, `new.cp`: sources of the old version and classpaths of both; `classes.txt`: test classes;
- `tool/run.sh`, `tool/report.py`: reachable methods;
- `deep/run.sh`, `deep/roots.py`: type sets of the bootstrap compiler;
- `deep/tests.sh`, `deep/tests_analyze.py`, `deep/tests_seeds.py`, `deep/tests_show.py`: type sets of test classes;
- `repro`: reproducers.

Version-specific part of the dumper is the class `Extra`: `old` reads attached nodes, `new` reads the current graph. Next
comparisons need the `new` variant for both sides. Results of the MVP comparison: `build/pta/reachable-methods-report.md`.
Time: about 2 minutes for all test classes, less than a minute for the bootstrap compiler, plus analysis.

## Later

Validate each item as described above.

- ~~context-sensitive analysis, deferred analysis of unreachable `instanceof` branches (see above);~~
  - it was decided to implement context-sensitive analysis later.
- everything from "Optimizations" below.

## Optimizations

Start after all features are complete. All of these must be exact: type sets, class literals and
`getReachableMethods()` must not change (see "Validation of each step").

### Baseline

Bootstrap compiler, Wasm GC, `ADVANCED`; old analysis (`fc0abd2ce`) vs MVP (`862115adb`, regressions not fixed yet).
Both compile the same bytecode.

JMH, 1 fork, 5 iterations:

| ms/op | old | MVP | change |
|---|---|---|---|
| Total | 7465 ± 164 | 7964 ± 201 | +6.7% |
| Dependency phase | 3385 | 3811 | +12.6% |

CPU time within the dependency phase, sampled in a separate run, without GC:

| ms/op | old | MVP | change |
|---|---|---|---|
| Parsing, transformation, plugins, cleanup | 2089 | 2084 | none |
| PTA | 1140 | 1448 | +27% |
| – propagation | 873 | 1214 | +39% |
| – linking of methods, fields, classes | 209 | 193 | -8% |
| – graph construction | 58 | 41 | -29% |

There was one fork per version, and the phase slowed down by 305 ms in the profiling run, but by 426 ms in JMH.
So the loss within PTA is roughly 25-40%.

Counters of the MVP: 70 turns, 267 ordered passes, 241K nodes, 7950 values. Ordering puts 1.8M nodes in order over all
turns. Passes visit 7.8M nodes: 94% of visits have nothing pending (fast path), in 2% all pending values are filtered
out, 4% (323K) find new values.

Only one turn starts without new edges, so skipping `orderNodes` when the graph didn't change gives nothing. However,
turns 39-70 add about 2.5K edges in total, but take 41% of ordering work. Early turns add up to 28K edges each.

Most expensive parts of propagation:
- visiting nodes: `orderNodes` 268 ms, `propagateInOrder` itself 170 ms (partly useful work). Together it's more than the
  whole loss (308 ms);
- copying sets value by value: `TypeSet.hasType`, `getTypes` and `addType`, 564 ms.

Still to measure: values delivered through exception consumers, SCC sizes and filters inside SCCs, delta sizes, how often
an edge carries the whole delta.

Tools are in `build/pta/bench` (not tracked by git, removed by `clean`): `run.sh` runs JMH, `profile.sh` splits
the dependency phase into categories, `count` has patched copies of analysis classes with counters
(`src2` prints them for each turn). Input bytecode and the old
version are taken from `build/pta/compare`.

### First: easy wins

- One shared `HeapArray` per primitive item type, since such arrays have no items to track: `createHeapArrayType`
  returns a cached value for primitive items. Every array value remains `HeapArray`, so call sites don't change.
  Independent of other steps, can be done any time.
- Remove `knownTypes` from `VirtualCallConsumer`: each value is delivered once, so it duplicates the set of the node.
  Node merging must preserve this guarantee.

### Main steps

- Visit only nodes with pending values. `BitSet` over `orderingIndex`: `pendingTypesAdded` sets the bit of a node in
  the current graph, a pass iterates with `nextSetBit` and clears the bit before processing the node; passes repeat until
  the set is empty. Bits of start nodes are set right after `orderNodes`, since they get values before they get an index.
  Nodes are processed in the same order as now; `currentPropagationIndex` and `hasChangedDuringOrderedPropagation`
  are not needed anymore. No priority queue, so no `log N`. The gain by itself is modest (less than 170 ms, since idle visits
  are cheap), but it makes a stale order cheap: a badly ordered edge causes revisits of affected nodes, not a scan of
  the whole graph.
- Don't reorder the whole reachable graph each turn (`orderNodes`, 268 ms). Requires the previous step. The order affects
  only the number of visits, not the result, so it doesn't have to be exact.
  - Measure first: how many new edges point backward in the existing order. Call results are likely to, when nodes of
    a newly reached method are appended to the end.
  - Start with a stale order: it persists between turns and covers all ordered nodes, new nodes are appended, full
    `orderNodes` runs only when enough backward edges are accumulated. Reordering only in early turns would save about
    110 ms, assuming that cost is proportional to the number of nodes.
  - If it's not enough: online topological ordering (Pearce-Kelly, or its forward-only variant, which doesn't need
    predecessor lists). For a backward edge `u -> v`, only nodes between `v` and `u` are reordered. An edge that closes
    a cycle is left as is, so the order may degrade over time.
- Filters as bit masks: commit is `pending & mask & ~existing` on whole words. Results of `ClassFilter` are cached
  in a mask as well. Filters are still applied on commit, not only in consumers, otherwise values leak through
  filtered nodes (`x[Object] -> s[String] -> y[Object]`). Replaces most of copying value by value.
- Exceptions as edges instead of consumers. Consumers are invisible to ordering, so an exception may need one turn per
  call level; also, `addConsumer` looks for duplicates linearly. Without handlers: `callee.thrown -> caller.thrown`.
  With handlers: intermediate nodes with filters like "`T2` but not `T1`" (needs masks).
- SCC-local iteration: reach fixed point in each SCC before moving downstream (Tarjan, set of dirty nodes).
- ~~`TypeSet` decoupled from nodes: immutable sets with shared chunks. Operations return an operand when the result
  equals it, recent operations are cached by identity. Nodes that receive everything from one predecessor share its set,
  which replaces domains without merging and splitting nodes. Pending values refer to the incoming set, union is
  created only when a second set arrives.~~ DONE
- Consumers receive sets instead of single values, so a virtual call resolves each class once rather than once per array
  or class literal.
- Filter normalization, once per method, from static bounds only (declared types, casts, phis). Conjuncts that can't be
  expressed may be dropped, since values are already filtered upstream. At the same time: alias variables that have
  the only predecessor and can't get another one, share repeated casts and array reads of the same source.
- Loop merging: merge nodes that have the same filter `F` and reach each other through nodes whose filters accept
  everything `F` accepts. Never has to be undone, since edges are only added. After merging, each consumer must
  receive exactly the values its node has not seen yet. If there are many small loops with mixed filters, consider
  a hub node for values accepted by all filters of the loop.

### To revisit

- Share virtual calls with the same receiver node and method: they have the same targets, so arguments and results can
  go through shared nodes. Exception handling stays separate per call site. Loop merging creates more such pairs.
