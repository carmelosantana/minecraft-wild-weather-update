/*
 * WildWeatherUpdate - dynamic weather events for Minecraft.
 * Copyright (C) 2026 Carmelo Santana
 *
 * This program is free software: you can redistribute it and/or modify it under the
 * terms of the GNU Affero General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 * See the LICENSE file at the project root for the full license text.
 */
package org.xpfarm.wildweather.manager;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

class EventRegistryTest {

    /** Stand-in for a stateful event holding a task handle. */
    private static final class FakeEvent {
        Object taskHandle;
    }

    @Test
    void everyTriggerGetsAFreshInstance() {
        EventRegistry<FakeEvent> registry = new EventRegistry<>();
        FakeEvent prototype = new FakeEvent();
        registry.register("Monsoon", FakeEvent::new, prototype);

        FakeEvent first = registry.create("monsoon");
        first.taskHandle = "running";
        FakeEvent second = registry.create("MONSOON");

        assertNotSame(first, second);
        assertNotSame(prototype, first);
        assertEquals("running", first.taskHandle, "a retrigger must not touch the running instance");
        assertNull(second.taskHandle);
        assertSame(prototype, registry.prototype("monsoon"));
    }

    @Test
    void namesAndRemoval() {
        EventRegistry<FakeEvent> registry = new EventRegistry<>();
        registry.register("Obsidian Storm", FakeEvent::new, new FakeEvent());
        assertEquals(Set.of("obsidian storm"), registry.names());
        assertTrue(registry.remove("obsidian storm") != null);
        assertNull(registry.create("obsidian storm"));
        assertEquals(0, registry.size());
    }
}
