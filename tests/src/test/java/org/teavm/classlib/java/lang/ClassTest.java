/*
 *  Copyright 2013 Alexey Andreev.
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *       http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package org.teavm.classlib.java.lang;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import java.lang.annotation.Documented;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.teavm.classlib.support.Reflectable;
import org.teavm.junit.AsyncEnabled;
import org.teavm.junit.TeaVMTest;

@TeaVMTest
public class ClassTest {
    @Test
    public void classNameEvaluated() {
        assertEquals("java.lang.Object", Object.class.getName());
        assertEquals("[Ljava.lang.Object;", Object[].class.getName());
        assertEquals("int", int.class.getName());
        assertEquals("[I", int[].class.getName());
    }

    @Test
    public void classSimpleNameEvaluated() {
        assertEquals("Object", Object.class.getSimpleName());
        assertEquals("Object[]", Object[].class.getSimpleName());
        assertEquals("int", int.class.getSimpleName());
        assertEquals("int[]", int[].class.getSimpleName());
        assertEquals("InnerClass", InnerClass.class.getSimpleName());
        assertEquals("", new Object() { }.getClass().getSimpleName());
    }

    @Test
    public void packageNameEvaluated() {
        assertEquals("java.lang", Object.class.getPackage().getName());
    }

    @Test
    public void objectClassNameEvaluated() {
        assertEquals("java.lang.Object", new Object().getClass().getName());
    }

    @Test
    public void superClassFound() {
        assertEquals(Number.class, Integer.class.getSuperclass());
    }

    @Test
    public void superClassOfObjectIsNull() {
        assertNull(Object.class.getSuperclass());
    }

    @Test
    public void superClassOfArrayIsObject() {
        assertEquals(Object.class, Runnable[].class.getSuperclass());
    }

    @Test
    public void superClassOfPrimitiveIsNull() {
        assertNull(int.class.getSuperclass());
    }

    @Test
    public void superClassOfInterfaceIsNull() {
        assertNull(Runnable.class.getSuperclass());
    }

    @Test
    public void objectClassConsideredNotArray() {
        assertFalse(Object.class.isArray());
    }

    @Test
    public void arrayClassConsideredArray() {
        assertTrue(Object[].class.isArray());
    }

    @Test
    public void arrayComponentTypeDetected() {
        assertEquals(Object.class, Object[].class.getComponentType());
    }

    @Test
    public void arrayOfArraysComponentTypeDetected() {
        assertEquals(Object[].class, Object[][].class.getComponentType());
    }

    @Test
    public void nonArrayComponentTypeIsNull() {
        assertNull(Object.class.getComponentType());
    }

    @Test
    public void castingAppropriateObject() {
        Object obj = 23;
        assertEquals(Integer.valueOf(23), Integer.class.cast(obj));
    }

    @Test
    public void inappropriateObjectCastingFails() {
        Object obj = 23;
        assertThrows(ClassCastException.class, () -> Float.class.cast(obj));
    }

    @Test
    public void instanceCreatedThroughReflectionWithClassInstance() throws Exception {
        var instance = (Runnable) getTestClass(true).newInstance();
        instance.run();
        assertEquals(TestObject.class, instance.getClass());
        assertEquals(1, ((TestObject) instance).getCounter());
    }

    private Class<?> getTestClass(boolean isTestObject) {
        return isTestObject ? TestObject.class : Object.class;
    }

    @Test
    public void instanceCreatedThroughReflectionWithCalculatedName() throws Exception {
        Runnable instance = (Runnable) Class.forName(getClassNameToFind()).newInstance();
        instance.run();
        assertEquals(TestObject.class, instance.getClass());
        assertEquals(1, ((TestObject) instance).getCounter());
    }

    private static String getClassNameToFind() {
        return TestObject.class.getName();
    }

    @Test
    public void instanceCreatedThroughReflection() throws Exception {
        Runnable instance = (Runnable) Class.forName(TestObject.class.getName()).newInstance();
        instance.run();
        assertEquals(TestObject.class, instance.getClass());
        assertEquals(1, ((TestObject) instance).getCounter());
    }

    @Test
    public void instanceCreatedThoughReflectionWithConstantName() throws Exception {
        var cls = Class.forName("org.teavm.classlib.java.lang.ClassTest$ClassReferredByConstantName");
        assertArrayEquals(new Class<?>[] { Supplier.class }, cls.getInterfaces());
        assertEquals(Object.class, cls.getSuperclass());
    }

    @Test
    public void classReachedAfterForNameIsCreatedByName() throws Exception {
        // Class.forName is reached by dependency analysis before FoundByNameLate,
        // which is only instantiated at the end of a chain of calls
        var cls = Class.forName(foundByNameLateName());
        var instance = cls.getDeclaredConstructor().newInstance();
        assertEquals(FoundByNameLate.class, instance.getClass());
        assertEquals("late", ((Supplier<?>) instance).get());
        assertEquals("late", reachLate1().get());
    }

    private static String foundByNameLateName() {
        return new StringBuilder("org.teavm.classlib.java.lang.ClassTest$").append("FoundByNameLate").toString();
    }

    private static Supplier<String> reachLate1() {
        return reachLate2();
    }

    private static Supplier<String> reachLate2() {
        return reachLate3();
    }

    private static Supplier<String> reachLate3() {
        return new FoundByNameLate();
    }

    public static class FoundByNameLate implements Supplier<String> {
        @Reflectable
        public FoundByNameLate() {
        }

        @Override
        public String get() {
            return "late";
        }
    }

    private static class ClassReferredByConstantName implements Supplier<String> {
        @Override
        public String get() {
            return "constantNameWorks";
        }
    }

    @Test
    @AsyncEnabled
    public void instanceCreatedThroughReflectionAsync() throws Exception {
        Runnable instance = TestObjectAsync.class.newInstance();
        instance.run();
        assertEquals(TestObjectAsync.class, instance.getClass());
        assertEquals(2, ((TestObjectAsync) instance).getCounter());
    }

    @Test
    public void newInstanceOnAbstractClassFails() throws Exception {
        // The abstract class must reach the newInstance dependency node while its
        // only regular constructor caller is a subclass, so the optimizer may inline
        // and eliminate the constructor. Reflection metadata referring to it used to
        // produce an invalid script that failed before reaching any test.
        var instance = new ConcreteCaseOfAbstractClass();
        assertEquals("concrete", instance.name());
        try {
            AbstractClassWithPublicConstructor.class.newInstance();
            fail("InstantiationException expected");
        } catch (InstantiationException e) {
            // expected
        }
    }

    public abstract static class AbstractClassWithPublicConstructor {
        public AbstractClassWithPublicConstructor() {
        }

        abstract String name();
    }

    static class ConcreteCaseOfAbstractClass extends AbstractClassWithPublicConstructor {
        @Override
        String name() {
            return "concrete";
        }
    }

    @Test
    public void classProperties() {
        class B {
        }

        @SuppressWarnings("Convert2Lambda")
        Runnable r = new Runnable() {
            @Override
            public void run() {
            }
        };

        String testName = "org.teavm.classlib.java.lang.ClassTest";

        testClassProperties(getClass(), "ClassTest", testName, null, null);
        testClassProperties(new ClassTest[0].getClass(), "ClassTest[]", testName + "[]", null, null);
        testClassProperties(int.class, "int", "int", null, null);
        testClassProperties(new int[0].getClass(), "int[]", "int[]", null, null);
        testClassProperties(new A().getClass(), "A", testName + ".A", ClassTest.class, ClassTest.class);
        testClassProperties(new A[0].getClass(), "A[]", testName + ".A[]", null, null);
        testClassProperties(new B().getClass(), "B", null, null, ClassTest.class);
        testClassProperties(new B[0].getClass(), "B[]", null, null, null);
        testClassProperties(r.getClass(), "", null, null, ClassTest.class);
    }

    private void testClassProperties(Class<?> cls, String expectedSimpleName, String expectedCanonicalName,
            Class<?> expectedDeclaringClass, Class<?> expectedEnclosingClass) {
        assertEquals(expectedSimpleName, cls.getSimpleName());
        assertEquals(expectedCanonicalName, cls.getCanonicalName());
        assertEquals(expectedDeclaringClass, cls.getDeclaringClass());
        assertEquals(expectedEnclosingClass, cls.getEnclosingClass());
    }

    @Test
    public void nameOfDeclaringClass() {
        assertEquals("org.teavm.classlib.java.lang.ClassTest$DeclaringOuter",
                DeclaringOuter.Nested.class.getDeclaringClass().getName());
    }

    @Test
    public void nameOfEnclosingClass() {
        assertEquals("org.teavm.classlib.java.lang.ClassTest$EnclosingOuter",
                EnclosingOuter.Nested.class.getEnclosingClass().getName());
    }

    @Test
    public void annotationsExposed() {
        var annotations = A.class.getAnnotations();
        assertTrue(Stream.of(annotations).anyMatch(a -> a instanceof TestAnnot));
    }

    @Test
    public void annotationFieldsExposed() {
        AnnotWithDefaultField annot = B.class.getAnnotation(AnnotWithDefaultField.class);
        assertEquals(2, annot.x());
        annot = C.class.getAnnotation(AnnotWithDefaultField.class);
        assertEquals(3, annot.x());
    }

    @Test
    public void annotationFieldTypesSupported() {
        AnnotWithVariousFields annot = D.class.getAnnotation(AnnotWithVariousFields.class);
        assertEquals(true, annot.a());
        assertEquals((byte) 2, annot.b());
        assertEquals((short) 3, annot.c());
        assertEquals(4, annot.d());
        assertEquals(5L, annot.e());
        assertEquals(6.5, annot.f(), 0.01);
        assertEquals(7.2, annot.g(), 0.01);
        assertArrayEquals(new int[] { 2, 3 }, annot.h());
        assertEquals(RetentionPolicy.CLASS, annot.i());
        assertEquals(Retention.class, annot.j().annotationType());
        assertEquals(1, annot.k().length);
        assertEquals(RetentionPolicy.RUNTIME, annot.k()[0].value());
        assertEquals("foo", annot.l());
        assertArrayEquals(new String[] { "bar" }, annot.m());
        assertEquals(Integer.class, annot.n());
    }

    @Test
    public void annotationEnumFields() {
        var annot = WithEnumArrayAnnotation.class.getAnnotation(AnnotationWithEnumArray.class);
        assertArrayEquals(new EnumForAnnotation[] { EnumForAnnotation.FOO, EnumForAnnotation.BAZ }, annot.value());
    }

    @Test
    public void getInterfaces() {
        assertEquals(0, SuperclassWithoutInterfaces.class.getInterfaces().length);
        assertEquals(Set.of(TestInterface1.class, TestInterface2.class),
                Set.of(ClassWithInterfaces.class.getInterfaces()));
    }

    @Test
    public void classValueOfAnnotation() throws Exception {
        var annot = WithClassAnnotation.class.getAnnotation(AnnotationWithClasses.class);
        Object superclass = annot.value().getSuperclass();
        assertEquals("class " + ClassInAnnotationBase.class.getName(),
                select(false, new ToStringProvider(), superclass).toString());
        assertEquals("ClassInAnnotation1", ((Supplier<?>) annot.value().newInstance()).get());
        assertEquals("ClassInAnnotation2", ((Supplier<?>) annot.array()[0].newInstance()).get());
        assertEquals("ClassInAnnotationDefault", annot.defaultValue().getSimpleName());
        assertEquals(Object.class, annot.defaultValue().getSuperclass());
    }

    @Test
    public void superclassOfArray() {
        Object superclass = ClassInAnnotation1[].class.getSuperclass();
        assertEquals("class java.lang.Object", select(false, new ToStringProvider(), superclass).toString());
    }

    @Test
    public void nameOfArrayWithoutNamedComponent() {
        assertEquals("[[Lorg.teavm.classlib.java.lang.ClassTest$ArrayComponent;", ArrayComponent[][].class.getName());
    }

    private static Object select(boolean condition, Object a, Object b) {
        return condition ? a : b;
    }

    @Test
    public void inheritedAnnotation() {
        assertTrue(A.class.isAnnotationPresent(InheritedAnnot.class));
        assertTrue(A.class.isAnnotationPresent(TestAnnot.class));
        assertTrue(ASub.class.isAnnotationPresent(InheritedAnnot.class));
        assertFalse(ASub.class.isAnnotationPresent(TestAnnot.class));
        assertTrue(TestInterface1.class.isAnnotationPresent(InheritedAnnot.class));
        assertFalse(ClassWithInterfaces.class.isAnnotationPresent(InheritedAnnot.class));

        var annotationSet = Set.of(ASub.class.getAnnotations());
        assertTrue(annotationSet.stream().anyMatch(a -> a instanceof InheritedAnnot));
        assertFalse(annotationSet.stream().anyMatch(a -> a instanceof TestAnnot));

        assertEquals(0, ASub.class.getDeclaredAnnotations().length);
    }

    @Test
    public void isAnnotation() {
        assertTrue(Documented.class.isAnnotation());
        assertFalse(ClassTest.class.isAnnotation());
    }
    
    @Test
    public void innerClasses() {        
        assertArrayEquals(new Class<?>[0], InnerClass.class.getDeclaredClasses());
        assertEquals(Set.of(ClassWithInnerClasses.A.class, ClassWithInnerClasses.B.class),
                Set.of(ClassWithInnerClasses.class.getDeclaredClasses()));
        assertEquals(Set.of(SubclassWithInnerClasses.C.class, SubclassWithInnerClasses.D.class),
                Set.of(SubclassWithInnerClasses.class.getDeclaredClasses()));

        assertEquals(Set.of(ClassWithInnerClasses.A.class, ClassWithInnerClasses.B.class),
                Set.of(ClassWithInnerClasses.class.getClasses()));
        assertEquals(Set.of(ClassWithInnerClasses.A.class, ClassWithInnerClasses.B.class,
                SubclassWithInnerClasses.D.class), Set.of(SubclassWithInnerClasses.class.getClasses()));
    }

    private static class ToStringProvider {
        @Override
        public String toString() {
            return "ToStringProvider";
        }
    }

    private static class ArrayComponent {
    }

    @Retention(RetentionPolicy.RUNTIME)
    @interface AnnotationWithClasses {
        Class<?> value();

        Class<?>[] array();

        Class<?> defaultValue() default ClassInAnnotationDefault.class;
    }

    @AnnotationWithClasses(value = ClassInAnnotation1.class, array = ClassInAnnotation2.class)
    private static class WithClassAnnotation {
    }

    public static class ClassInAnnotationBase {
    }

    public static class ClassInAnnotation1 extends ClassInAnnotationBase implements Supplier<String> {
        @Override
        public String get() {
            return "ClassInAnnotation1";
        }
    }

    public static class ClassInAnnotation2 implements Supplier<String> {
        @Override
        public String get() {
            return "ClassInAnnotation2";
        }
    }

    public static class ClassInAnnotationDefault {
    }

    private static class SuperclassWithoutInterfaces {
    }

    private static class ClassWithInterfaces extends SuperclassWithoutInterfaces
            implements TestInterface1, TestInterface2 {
    }

    @InheritedAnnot
    private interface TestInterface1 {
    }

    private interface TestInterface2 {
    }

    @TestAnnot
    @InheritedAnnot
    private static class A {
    }

    private static class ASub extends A {
    }

    @AnnotWithDefaultField
    private static class B {
    }

    @AnnotWithDefaultField(x = 3)
    private static class C {
    }

    @AnnotWithVariousFields(a = true, b = 2, c = 3, d = 4, e = 5, f = 6.5f, g = 7.2, h = { 2, 3 },
            i = RetentionPolicy.CLASS, j = @Retention(RetentionPolicy.SOURCE),
            k = { @Retention(RetentionPolicy.RUNTIME) }, l = "foo", m = "bar", n = Integer.class)
    private static class D {
    }

    @AnnotationWithEnumArray({ EnumForAnnotation.FOO, EnumForAnnotation.BAZ })
    private static class WithEnumArrayAnnotation {
    }

    @Retention(RetentionPolicy.RUNTIME)
    @interface TestAnnot {
    }

    @Retention(RetentionPolicy.RUNTIME)
    @interface AnnotWithDefaultField {
        int x() default 2;
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Inherited
    @interface InheritedAnnot {
    }

    @Retention(RetentionPolicy.RUNTIME)
    @interface AnnotWithVariousFields {
        boolean a();

        byte b();

        short c();

        int d();

        long e();

        float f();

        double g();

        int[] h();

        RetentionPolicy i();

        Retention j();

        Retention[] k();

        String l();

        String[] m();

        Class<?> n();
    }

    @Retention(RetentionPolicy.RUNTIME)
    @interface AnnotationWithEnumArray {
        EnumForAnnotation[] value();
    }

    enum EnumForAnnotation {
        FOO,
        BAR,
        BAZ
    }

    static class InnerClass {
    }
    
    public static class ClassWithInnerClasses {
        public static class A {
        }
        
        public class B {
        }
    }
    
    public static class SubclassWithInnerClasses extends ClassWithInnerClasses {
        static class C {
        }
        
        public static class D {
        }
    }

    static class DeclaringOuter {
        static class Nested {
        }
    }

    static class EnclosingOuter {
        static class Nested {
        }
    }
}
