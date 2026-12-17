package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.InputStream;

public class ReflectTest {
    private static class Parent {
        private final String label = "parent";
        private boolean available() { return true; }
        private int fail() { throw new IllegalStateException(); }
        private int onlyWithArg(int number) { return number; }
    }

    private static class Child extends Parent { }

    public static class Model {
        public final String label = "example";
        public String value() { return label; }
    }

    @Test public void cachesInheritedMembersAndSkipsMissingOrThrowingAccessors() {
        Child item = new Child();
        assertEquals("parent", Reflect.get(item, "label"));
        assertTrue(Reflect.callBoolean(item, "available"));
        assertSame(Reflect.field(Child.class, "label"), Reflect.field(Child.class, "label"));
        assertSame(Reflect.method(Child.class, "available"), Reflect.method(Child.class, "available"));
        assertNull(Reflect.call(item, "onlyWithArg"));
        assertNull(Reflect.call(item, "fail"));
        assertNull(Reflect.call(null, "unavailable"));
        for (int i = 0; i < 10; i++) {
            assertNull(Reflect.get(item, "missing"));
            assertNull(Reflect.call(item, "missing"));
        }
    }

    @Test public void identicalNamesFromTwoClassLoadersHaveSeparateCacheEntries() throws Exception {
        String name = Model.class.getName();
        byte[] bytes;
        try (InputStream input = Model.class.getResourceAsStream("/" + name.replace('.', '/') + ".class")) {
            assertNotNull(input);
            bytes = input.readAllBytes();
        }
        class Isolated extends ClassLoader {
            Class<?> loadModel() { return defineClass(name, bytes, 0, bytes.length); }
        }
        Class<?> a = new Isolated().loadModel(), b = new Isolated().loadModel();
        assertNotSame(a, b);
        assertSame(a, Reflect.field(a, "label").getDeclaringClass());
        assertSame(b, Reflect.field(b, "label").getDeclaringClass());
        assertSame(a, Reflect.method(a, "value").getDeclaringClass());
        assertSame(b, Reflect.method(b, "value").getDeclaringClass());
        assertEquals("example", Reflect.call(a.getConstructor().newInstance(), "value"));
        assertEquals("example", Reflect.get(b.getConstructor().newInstance(), "label"));
    }
}
