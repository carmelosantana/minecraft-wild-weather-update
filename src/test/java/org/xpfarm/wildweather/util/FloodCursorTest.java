/*
 * WildWeatherUpdate - dynamic weather events for Minecraft.
 * Copyright (C) 2026 Carmelo Santana
 *
 * This program is free software: you can redistribute it and/or modify it under the
 * terms of the GNU Affero General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 * See the LICENSE file at the project root for the full license text.
 */
package org.xpfarm.wildweather.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class FloodCursorTest {

    @Test
    void everyCellVisitedExactlyOncePerCycle() {
        int side = 129; // the monsoon's 64-block radius
        FloodCursor cursor = new FloodCursor(side, new Random(42));
        Set<Integer> seen = new HashSet<>();
        for (int i = 0; i < side * side; i++) {
            int cell = cursor.next();
            assertTrue(cell >= 0 && cell < side * side);
            assertTrue(seen.add(cell), "cell repeated within a cycle: " + cell);
        }
        assertEquals(side * side, seen.size());
    }

    @Test
    void successiveRunsResumeInsteadOfRestartingAtTheCorner() {
        FloodCursor cursor = new FloodCursor(129, new Random(7));
        Set<Integer> firstRun = new HashSet<>();
        Set<Integer> secondRun = new HashSet<>();
        for (int i = 0; i < 64; i++) {
            firstRun.add(cursor.next());
        }
        for (int i = 0; i < 64; i++) {
            secondRun.add(cursor.next());
        }
        secondRun.retainAll(firstRun);
        assertTrue(secondRun.isEmpty(), "second run re-examined first-run cells");
        assertNotEquals(0, new FloodCursor(129, new Random(7)).next() + new FloodCursor(129, new Random(8)).next(),
                "start is randomised, not pinned to the corner");
    }

    @Test
    void coordinatesMapBackIntoTheGrid() {
        FloodCursor cursor = new FloodCursor(5, new Random(1));
        assertEquals(3, cursor.x(13));
        assertEquals(2, cursor.z(13));
    }

    @Test
    void singleCellGridWorks() {
        FloodCursor cursor = new FloodCursor(1, new Random(1));
        assertEquals(0, cursor.next());
        assertEquals(0, cursor.next());
    }
}
