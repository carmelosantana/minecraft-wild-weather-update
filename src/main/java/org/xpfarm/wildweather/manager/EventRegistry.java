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

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Registered weather event types, keyed by lower-cased name. Each type keeps a <em>factory</em> that
 * builds a fresh instance per trigger, plus one never-started <em>prototype</em> used only for
 * read-only questions (can it trigger here, what is its chance). Starting a fresh instance every time
 * is what keeps two runs of the same type from sharing — and overwriting — task handles.
 *
 * @param <E> the event type
 */
public final class EventRegistry<E> {

    private record Entry<E>(Supplier<? extends E> factory, E prototype) {}

    private final Map<String, Entry<E>> entries = new HashMap<>();

    /** Registers (or replaces) a type under {@code name}. */
    public void register(String name, Supplier<? extends E> factory, E prototype) {
        entries.put(key(name), new Entry<>(factory, prototype));
    }

    /** Removes a type; returns its prototype, or null when unknown. */
    public E remove(String name) {
        Entry<E> removed = entries.remove(key(name));
        return removed == null ? null : removed.prototype();
    }

    /** The read-only prototype for {@code name}, or null when unknown. */
    public E prototype(String name) {
        Entry<E> entry = entries.get(key(name));
        return entry == null ? null : entry.prototype();
    }

    /** A new instance from the type's factory, or null when unknown. */
    public E create(String name) {
        Entry<E> entry = entries.get(key(name));
        return entry == null ? null : entry.factory().get();
    }

    /** Every registered (lower-cased) name. */
    public Set<String> names() {
        return new HashSet<>(entries.keySet());
    }

    /** Every prototype, for natural-trigger scans. */
    public Iterable<E> prototypes() {
        return entries.values().stream().map(Entry::prototype).toList();
    }

    public int size() {
        return entries.size();
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }
}
