# IR structure

The main IR lives in `org.teavm.model` (`Program`, `BasicBlock`, `Phi`, `Incoming`, `TryCatchBlock`,
instructions in `org.teavm.model.instructions`). It's an SSA-based CFG IR; this article covers only
the parts that differ from what you'd expect, and why.

## Vocabulary

TeaVM's names for some things differ from the usual terms. Most of these names are legacy, not conventions to
imitate in new code. The rest of this article uses the common terms, except when it names classes or methods.

| TeaVM | Common term | Note |
|---|---|---|
| `receiver` (`getReceiver()` on most instructions and `Phi`) | result / destination | **Trap:** usually "receiver" means the object a method is called on. In TeaVM that's `instance` (`InvokeInstruction`, `GetFieldInstruction`). |
| `AssignInstruction.assignee` | copy source | **Trap:** it reads like the target, but it's the source. The target is `receiver`. |
| `Incoming` | phi operand | |
| `Sigma` / `Outgoing` | π-node of extended SSA / its operand | Named σ to avoid visual confusion between π and φ. |
| `TryCatchBlock` | exceptional edge from a block to its handler | Not a try *region*: one handler entry attached to a single block. |
| protected block (`TryCatchBlock.getProtectedBlock()`) | covered block (block whose exceptions go to the handler) | |
| `Program` | function body / CFG | |
| `ExitInstruction` / `RaiseInstruction` | return / throw | |
| `*Holder` / `*Reader` | mutable model / read-only view | Considered a mistake: more pain than benefit. |
| `PhiUpdater` | SSA construction (phi placement and renaming) | Also used to repair SSA after transformations. |
| dependency analysis (`org.teavm.dependency`) | points-to / reachability analysis | |
| `TextLocation`, location | source position (debug info) | |
| `ValueType` | type descriptor | |
| listing (`ListingBuilder`) | textual IR dump | |

## IR validator

`org.teavm.model.util.ProgramChecker` verifies IR invariants. Its javadoc and checks are the formal
definition of the constraints it covers, so read it (and `ProgramCheckerTest`) when this article is
not precise enough.

It's off by default, since it makes compilation several percent slower. Enable it with the `teavm.checkIr` system
property; in the test suite pass `-Pteavm.tests.checkIr=true`. It then runs after parsing, invokedynamic
replacement, inlining, each optimization round and backend transformations (see usages of
`ProgramChecker.ENABLED`).

It checks the usual SSA invariants (single definition, definition dominates uses, phi operands match
predecessors, no phis in the entry block) plus the exception-related ones below.

## Variables

* Variables are untyped, so passes have no types to keep in sync, and the JS backend barely needs them.
  Backends and analyses that do need types infer them (`TypeInferer`, `BaseTypeInference`).
* Variable `0` is `this` and `1..n` are parameters, **also in static methods** (variable `0` is just unused
  there). This way a parameter has the same index in every method. Many APIs take `parameterCount() + 1` as the
  count of implicitly defined variables.
* `getDebugName()` holds the source-level variable name; `getLabel()` is only for textual dumps.

### Registers (legacy)

For the JS and C backends, `RegisterAllocator` runs at the end of `TeaVM.optimizeMethodCacheMiss` and fills
`Variable.getRegister()`. After that, the function body is not in SSA form: phis are removed and replaced with
copies. Doing this inside the same IR is a legacy decision meant to be removed eventually. The Wasm GC backend
doesn't use it (its `variableCategoryProvider()` returns `null`), so don't build new code on top of registers.

## Deleting blocks and variables

`Program.deleteBasicBlock`/`deleteVariable` leave `null` holes, so `basicBlockAt(i)` can return `null`
until `Program.pack()` is called. Some operations (`rearrangeBasicBlocks`) require a packed `Program`.

## Exception handling

There are no "invoke with landing pad" instructions. Instead, a whole `BasicBlock` is covered by its
list of exceptional edges (`TryCatchBlock`s). Any instruction in the block may throw, and the handler then
gets control.

This is deliberate. In Java nearly every instruction can throw (calls, field and array access, division,
casts, class initialization), so ending a block at each throwing instruction would give tiny blocks.
Also, all backends (JS, Wasm GC, C) and the decompiler to the AST IR need structured `try`/`catch` regions,
and large covered blocks map onto them naturally. The price is the handler phi rules below.

* The list order matters: the first handler whose `exceptionType` matches wins. A `null` type means
  catch-all.
* The handler block defines the caught exception via `BasicBlock.getExceptionVariable()`, at block start.
* A handler block can't also be the target of a normal jump (`NORMAL_EDGE_TO_HANDLER`). This is cheap to
  maintain and simplifies many passes: every edge into a handler is exceptional. `ExceptionHandlerNormalizer`
  establishes it for non-SSA code by adding a separate entry block.

### Handler phis

A covered block has several exceptional edges to its handler: one for each point where it can throw.
So a handler phi may have **several operands from the same covered block**, one for each value
that the variable takes inside it:

```
$start
    @a_1 := 0
    invokeStatic `foo.Bar.baz()I`
    @a_2 := 1
    invokeStatic `foo.Bar.baz()I`
    @a_3 := 2
    return @a_3
    catch java.lang.Exception goto $handler
$handler
    @a_h := phi @a_1 from $start, @a_2 from $start, @a_3 from $start
    @e := exception
```

Throw points inside a block aren't represented by edges, so the IR encodes them in the order of these operands
(`HANDLER_PHI_ORDER`, `HANDLER_PHI_ENTRY_VALUE`): at most one *entry value* (not defined in the block, i.e. the
value on block entry) comes first, followed by values defined by the block's instructions, in instruction order.
Phis and the exception variable of the covered block itself count as defined before anything can throw. So they
act as entry values.

Treat this rule as strict. Before it existed, the order was ambiguous, which caused recurring bugs that had to be
patched with workarounds.

Things that rely on this shape: `PhiUpdater` (see `startExceptionEdges`/`finishExceptionEdges`; it also
creates handler phis for parameters redefined inside a covered block), `BasicBlockSplitter`
(`fixIncomingsInExceptionHandler`), and `RegisterAllocator` (`insertPhiArgumentsCopies`), which can't put
copies on exceptional edges and so handles these operands differently.

Known looseness: duplicate operands with the same value from the same block are tolerated (see the
TODO in `ProgramChecker.checkExceptionIncomings`).

### Copies that must stay

In a pure SSA form, copies (`AssignInstruction`) wouldn't exist. In TeaVM, copy propagation (part of
`GlobalValueNumbering`) usually removes them early. But a copy whose result is a handler phi operand can't
always be removed. Its position in the covered block marks *where* the variable changes: before the copy an
exception delivers the previous value, after it the new one. Propagating the copy's source into the phi would
lose that point. The source would either be defined outside the block, which makes a second entry value, or
earlier in the block, which breaks the order.

So passes that would move or merge such a definition keep a copy in its original place on purpose, and may even
add one:

* `GlobalValueNumbering`: when a handler phi operand is equal to an earlier value, the instruction is replaced
  with a copy of that value, not deleted. Existing copies of this kind are kept.
* `LoopInvariantMotion`: when a handler phi operand is hoisted, the computation moves to the preheader under a
  new variable, and a copy into the original variable stays in the loop.

See the `exceptionPhiInput*` cases in `GlobalValueNumberingTest` and `LoopInvariantMotionTest`. For example,
GVN turns this:

```
$body
    @v_1 := @a + @b as int
    invokeStatic `Foo.bar()V`
    @v_2 := @a * @b as int
    invokeStatic `Foo.baz()V`
    @v_3 := @a + @b as int
    ...
    catch java.lang.RuntimeException goto $catch
$catch
    @w := phi @v from $body, @v_1 from $body, @v_2 from $body, @v_3 from $body
```

into `@v_3 := @v_1`, not into replacing `@v_3` with `@v_1` in the phi.

A new pass that removes copies or moves definitions has to respect this.

## Null and bound checks

Implicit null checks and array bound checks are not in the IR by default. Backends handle these failures
differently, and every instruction costs memory. When a backend needs explicit checks, `NullCheckInsertion` and
`BoundCheckInsertion` (`org.teavm.model.transformation`) add `NullCheckInstruction`/`BoundCheckInstruction` late.
They estimate up front where checks are needed, so most checks that optimizations would remove are never
inserted. The estimate is meant to be fast and is sometimes too conservative.

A check *defines a new variable* (the result is the checked value) that later uses refer to, as in extended
SSA: "non-null" becomes part of the variable's identity, so code after the check sees it without any
flow-sensitive analysis. `NullCheckInsertion` treats variable `0` as non-null (see the comment in
`DependencyGraphBuilder`).

Full extended SSA exists only temporarily, inside nullness analysis: `NullnessInformationBuilder` inserts
temporary null checks and σ-nodes (`Sigma`, the only place they appear) and renames variables.
`NullnessInformation.dispose()` must be called to remove them again.

## Text format

`ListingBuilder` prints a function body as text (used in error messages, including validator failures).
`ListingParser` reads the same format, which is handy for optimizer tests; see
`core/src/test/resources/model/text` and users of `ListingParseUtils`.
