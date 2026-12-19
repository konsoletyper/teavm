# Test recipes

## Testing bytecode that javac does not produce

Generate the class with ASM and route the call depending on the platform:

```java
private static String someShape(int n) {
    return PlatformDetector.isTeaVM() ? someShapeMeta(n) : runOnJvm(someShapeBytecode(), n);
}

@Meta
private static native String someShapeMeta(int n);
private static void someShapeMeta(Value<Integer> n) {
    var cls = environment().createClass(someShapeBytecode());
    var caller = caller(cls.method("run", environment().findClass(int.class)));
    exit(() -> (String) caller.call(null, n.get()));
}
```

On TeaVM, the class goes through the regular bytecode parser. On JVM, `runOnJvm` defines it with
`MethodHandles.lookup().defineClass` and calls it via reflection, so expected results are checked against the
real JVM. `PlatformDetector.isTeaVM()` is folded before dependency analysis, so the JVM branch is never compiled
by TeaVM.

Emit `V1_6` classes with `COMPUTE_MAXS` to avoid stack map frames.

Example: `tests/src/test/java/org/teavm/vm/IrregularExceptionHandlersTest.java`.
