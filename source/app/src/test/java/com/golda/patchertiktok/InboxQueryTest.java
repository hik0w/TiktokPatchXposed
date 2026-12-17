package com.golda.patchertiktok;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;

public class InboxQueryTest {
    private enum Scope { UNREAD, ALL }
    private enum WrongScope { UNKNOWN }
    private static class Example {
        Object current(int limit, Scope scope, Object options, boolean pinned) {
            return Arrays.asList(limit, scope, options, pinned);
        }
        Object older(int offset, int limit, Scope scope, Object options, boolean pinned) {
            return Arrays.asList(offset, limit, scope, options, pinned);
        }
        Object badEnum(int limit, WrongScope scope, Object options, boolean pinned) { return null; }
        Object badOptions(int limit, Scope scope, long options, boolean pinned) { return null; }
        Object badFlag(int limit, Scope scope, Object options, int pinned) { return null; }
        Object badPrefix(int offset, long limit, Scope scope, Object options, boolean pinned) { return null; }
        static Object unrelated(int limit, Scope scope, Object options, boolean pinned) { return null; }
        void action(int limit, Scope scope, Object options, boolean pinned) { fail("unexpected call"); }
        Object overloaded(int limit, Scope scope, String options, boolean pinned) { return null; }
        Object overloaded(int limit, Scope scope, Object options, boolean pinned) { return null; }
    }

    private static InboxQuery resolve(String... names) {
        String[] hits = new String[names.length];
        for (int i = 0; i < names.length; i++) hits[i] = Example.class.getName() + "#" + names[i];
        return InboxQuery.resolve(Example.class.getClassLoader(), Arrays.asList(hits));
    }

    @Test public void accepts48AndSuppliesTheRightArguments() throws Exception {
        assertEquals(Arrays.asList(-1, Scope.ALL, null, false), resolve("current").invoke(new Example()));
    }

    @Test public void stillAcceptsTheOlderTwoIntSignature() throws Exception {
        assertEquals(Arrays.asList(-1, -1, Scope.ALL, null, false), resolve("older").invoke(new Example()));
    }

    @Test public void missingOrInvalidQueryFailsClosed() {
        for (String name : Arrays.asList("missing", "badEnum", "badOptions", "badFlag", "badPrefix", "unrelated", "action")) {
            assertNull(name, resolve(name));
        }
        assertNull(resolve());
        assertNull(InboxQuery.resolve(Example.class.getClassLoader(), Arrays.asList("invalid", "no.such.Class#query")));
    }

    @Test public void neverChoosesBetweenDistinctCandidates() {
        assertNull(resolve("older", "current"));
        assertNull(resolve("overloaded"));
        assertNotNull(resolve("current", "current"));
    }
}
