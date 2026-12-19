/*
 *  Copyright 2025 Alexey Andreev.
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
package org.teavm.classlib.java.lang.reflect;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.reflect.GenericArrayType;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.lang.reflect.TypeVariable;
import java.lang.reflect.WildcardType;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.teavm.classlib.support.Reflectable;
import org.teavm.junit.EachTestCompiledSeparately;
import org.teavm.junit.TeaVMTest;

@TeaVMTest
@EachTestCompiledSeparately
public class TypeTest {
    @Test
    public void classTypeParameters() {
        var s = Arrays.stream(A.class.getTypeParameters())
                .map(TypeVariable::getName)
                .collect(Collectors.joining(", "));
        assertEquals("T", s);
        
        s = Arrays.stream(B.class.getTypeParameters())
                .map(TypeVariable::getName)
                .collect(Collectors.joining(", "));
        assertEquals("Q, W", s);

        s = Arrays.stream(C.class.getTypeParameters())
                .map(TypeVariable::getName)
                .collect(Collectors.joining(", "));
        assertEquals("", s);
        
        assertEquals("T", A.class.getTypeParameters()[0].toString());
    }
    
    @Test
    public void classTypeParametersAndOtherMetadata() {
        var s = Arrays.stream(A.class.getTypeParameters())
                .map(TypeVariable::getName)
                .collect(Collectors.joining(", "));
        assertEquals("T", s);
        assertEquals(0, A.class.getAnnotations().length);
        
        assertEquals(0, C.class.getTypeParameters().length);
        assertEquals(1, C.class.getAnnotations().length);
    }
    
    @Test
    public void methodTypeParameters() throws Exception {
        var cls = A.class;
        var foo = cls.getMethod("foo");
        assertArrayEquals(new TypeVariable<?>[0], foo.getTypeParameters());
        
        var bar = cls.getMethod("bar", Object.class);
        assertEquals(1, bar.getTypeParameters().length);
        assertEquals("S", bar.getTypeParameters()[0].getName());
    }
    
    @Test
    public void classTypeVariableBounds() {
        TypeVariable<?>[] params = A.class.getTypeParameters();
        assertEquals(1, params[0].getBounds().length);
        assertEquals(Object.class, params[0].getBounds()[0]);
        
        params = B.class.getTypeParameters();
        assertArrayEquals(new Type[] { params[0] }, params[1].getBounds());
        
        params = D.class.getTypeParameters();
        var bounds = params[0].getBounds();
        assertEquals(1, bounds.length);
        assertTrue(bounds[0] instanceof ParameterizedType);
        var pt = (ParameterizedType) bounds[0];
        assertEquals(D.class, pt.getRawType());
        assertEquals(params[0], pt.getActualTypeArguments()[0]);
        assertEquals("org.teavm.classlib.java.lang.reflect.TypeTest$D<T>", bounds[0].getTypeName());
        
        params = E.class.getTypeParameters();
        bounds = params[0].getBounds();
        assertTrue(bounds[0] instanceof ParameterizedType);
        pt = (ParameterizedType) bounds[0];
        assertEquals(A.class, pt.getRawType());
        assertEquals(Integer.class, pt.getActualTypeArguments()[0]);
        assertEquals("org.teavm.classlib.java.lang.reflect.TypeTest$A<java.lang.Integer>", bounds[0].getTypeName());
        
        bounds = params[1].getBounds();
        assertTrue(bounds[0] instanceof ParameterizedType);
        pt = (ParameterizedType) bounds[0];
        assertEquals(A.class, pt.getRawType());
        assertTrue(pt.getActualTypeArguments()[0] instanceof WildcardType);
        var wildcard = (WildcardType) pt.getActualTypeArguments()[0];
        assertEquals(1, wildcard.getUpperBounds().length);
        assertEquals(Long.class, wildcard.getUpperBounds()[0]);
        assertEquals(0, wildcard.getLowerBounds().length);
        assertEquals("org.teavm.classlib.java.lang.reflect.TypeTest$A<? extends java.lang.Long>",
                bounds[0].getTypeName());
        
        bounds = params[2].getBounds();
        assertTrue(bounds[0] instanceof ParameterizedType);
        pt = (ParameterizedType) bounds[0];
        assertEquals(A.class, pt.getRawType());
        assertTrue(pt.getActualTypeArguments()[0] instanceof WildcardType);
        wildcard = (WildcardType) pt.getActualTypeArguments()[0];
        assertEquals(1, wildcard.getUpperBounds().length);
        assertEquals(Object.class, wildcard.getUpperBounds()[0]);
        assertEquals(1, wildcard.getLowerBounds().length);
        assertEquals(Number.class, wildcard.getLowerBounds()[0]);
        assertEquals("org.teavm.classlib.java.lang.reflect.TypeTest$A<? super java.lang.Number>",
                bounds[0].getTypeName());

        bounds = params[3].getBounds();
        assertTrue(bounds[0] instanceof ParameterizedType);
        pt = (ParameterizedType) bounds[0];
        assertEquals(A.class, pt.getRawType());
        assertTrue(pt.getActualTypeArguments()[0] instanceof WildcardType);
        wildcard = (WildcardType) pt.getActualTypeArguments()[0];
        assertEquals(1, wildcard.getUpperBounds().length);
        assertEquals(Object.class, wildcard.getUpperBounds()[0]);
        assertEquals(0, wildcard.getLowerBounds().length);
        assertEquals("org.teavm.classlib.java.lang.reflect.TypeTest$A<?>", bounds[0].getTypeName());
        
        params = F.class.getTypeParameters();
        bounds = params[1].getBounds();
        assertTrue(bounds[0] instanceof ParameterizedType);
        pt = (ParameterizedType) bounds[0];
        assertTrue(pt.getActualTypeArguments()[0] instanceof GenericArrayType);
        var arrayType = (GenericArrayType) pt.getActualTypeArguments()[0];
        assertEquals(params[0], arrayType.getGenericComponentType());
        assertEquals("org.teavm.classlib.java.lang.reflect.TypeTest$A<T[]>", bounds[0].getTypeName());
        
        bounds = params[2].getBounds();
        assertTrue(bounds[0] instanceof ParameterizedType);
        pt = (ParameterizedType) bounds[0];
        assertEquals(int[].class, pt.getActualTypeArguments()[0]);
        assertEquals("org.teavm.classlib.java.lang.reflect.TypeTest$A<int[]>", bounds[0].getTypeName());
    }

    @Test
    public void methodTypeVariableBounds() throws Exception {
        var method = A.class.getMethod("a");
        var params = method.getTypeParameters();
        var bound = params[0].getBounds()[0];
        assertEquals(A.class.getTypeParameters()[0], bound);

        method = A.class.getMethod("b");
        params = method.getTypeParameters();
        bound = params[0].getBounds()[0];
        assertEquals(Integer.class, bound);

        method = A.class.getMethod("c");
        params = method.getTypeParameters();
        bound = params[1].getBounds()[0];
        assertEquals(params[0], bound);
    }

    @Test
    public void genericFieldType() throws Exception {
        var type = B.class.getDeclaredField("a").getGenericType();
        assertEquals(B.class.getTypeParameters()[0], type);

        type = B.class.getDeclaredField("b").getGenericType();
        assertTrue(type instanceof ParameterizedType);
        var pt = (ParameterizedType) type;
        assertEquals(List.class, pt.getRawType());
        assertEquals(B.class.getTypeParameters()[1], pt.getActualTypeArguments()[0]);
        
        type = B.class.getDeclaredField("c").getGenericType();
        assertEquals(Number.class, type);
    }
    
    @Test
    public void annotatedNonGenericField() throws Exception {
        var field = G.class.getDeclaredField("flag");
        assertEquals(boolean.class, field.getGenericType());
        assertTrue(field.isAnnotationPresent(SomeAnnot.class));
    }

    @Test
    public void genericMethodType() throws Exception {
        var method = A.class.getMethod("bar", Object.class);
        assertEquals(void.class, method.getGenericReturnType());
        assertArrayEquals(new Type[] { method.getTypeParameters()[0] }, method.getGenericParameterTypes());
        
        method = A.class.getMethod("a");
        assertEquals(method.getTypeParameters()[0], method.getGenericReturnType());
        
        method = A.class.getMethod("d", List.class);
        assertEquals(A.class.getTypeParameters()[0], method.getGenericReturnType());
        var type = method.getGenericParameterTypes()[0];
        assertTrue(type instanceof ParameterizedType);
        var pt = (ParameterizedType) type;
        assertEquals(List.class, pt.getRawType());
        assertEquals(A.class.getTypeParameters()[0], pt.getActualTypeArguments()[0]);
    }
    
    @Test
    public void innerClass() throws Exception {
        var param = Outer.Inner.class.getTypeParameters()[0];
        assertEquals(Outer.class.getTypeParameters()[0], param.getBounds()[0]);
        
        var method = A.class.getMethod("e");
        var type = method.getGenericReturnType();
        assertEquals(
                "org.teavm.classlib.java.lang.reflect.TypeTest$Outer<java.lang.Number>$Inner<java.lang.Integer>",
                type.getTypeName());
        assertTrue(type instanceof ParameterizedType);
        var pt = (ParameterizedType) type;
        assertEquals(Outer.Inner.class, pt.getRawType());
        assertEquals(Integer.class, pt.getActualTypeArguments()[0]);
        assertTrue(pt.getOwnerType() instanceof ParameterizedType);
        pt = (ParameterizedType) pt.getOwnerType();
        assertEquals(Outer.class, pt.getRawType());
        assertEquals(Number.class, pt.getActualTypeArguments()[0]);
    }
    
    @Test
    public void innerTypeReference() throws Exception {
        var type = TypeTest.class.getDeclaredMethod("reflectTest1").getGenericReturnType();
        assertEquals("org.teavm.classlib.java.lang.reflect.TypeTest$Outer<T1>$Inner<T2>", type.getTypeName());

        type = TypeTest.class.getDeclaredMethod("reflectTest2").getGenericReturnType();
        assertEquals("org.teavm.classlib.java.lang.reflect.TypeTest$Outer<T1>$InnerWithoutArgs", type.getTypeName());
        
        type = TypeTest.class.getDeclaredMethod("reflectTest3").getGenericReturnType();
        assertEquals("org.teavm.classlib.java.lang.reflect.TypeTest$C", type.getTypeName());
    }
    
    interface A<T> {
        @Reflectable
        void foo();

        @Reflectable
        <S> void bar(S param); 
        
        @Reflectable
        <S extends T> S a();

        @Reflectable
        <S extends Integer> S b();

        @Reflectable
        <Q extends Number, W extends Q> W c();

        @Reflectable
        T d(List<T> param);

        @Reflectable
        Outer<Number>.Inner<Integer> e();
    }

    static class B<Q, W extends Q> {
        @Reflectable
        Q a;

        @Reflectable
        List<W> b;

        @Reflectable
        Number c;
    }
    
    static class G {
        @Reflectable
        @SomeAnnot
        boolean flag;
    }

    @SomeAnnot
    static class C {
    }
    
    static class D<T extends D<T>> {
    }
    
    static class E<T extends A<Integer>, S extends A<? extends Long>, W extends A<? super Number>, Z extends A<?>> {
    } 
    
    static class F<T, S extends A<T[]>, W extends A<int[]>> {
    }
    
    static class Outer<T> {
        class Inner<S extends T> {
        }
        class InnerWithoutArgs {
        }
    }
    
    @Reflectable
    native <T1, T2 extends T1> Outer<T1>.Inner<T2> reflectTest1();

    @Reflectable
    native <T1> Outer<T1>.InnerWithoutArgs reflectTest2();

    @Reflectable
    native C reflectTest3();
    
    @Reflectable
    native <T1, T2 extends T1> Consumer<Outer<T1>.Inner<T2>> reflectTest4();

    @Reflectable
    native <T1> Consumer<Outer<T1>.InnerWithoutArgs> reflectTest5();

    @Reflectable
    native Consumer<C> reflectTest6();

    @Retention(RetentionPolicy.RUNTIME)
    public @interface SomeAnnot {
    }
}
