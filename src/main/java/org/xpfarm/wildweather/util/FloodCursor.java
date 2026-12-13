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

import java.util.Random;

/**
 * Walks the cells of an {@code n x n} grid in a shuffled order, a few at a time, so each flooding run
 * examines a bounded number of candidate columns and successive runs sweep the whole area instead of
 * always restarting from the same corner. Every cell is visited exactly once per cycle; a new random
 * start and stride are drawn at the start of each cycle.
 *
 * <p>Order: {@code cell(k) = (start + k * stride) mod n²} with {@code stride} coprime to {@code n²}.
 */
public final class FloodCursor {

    private final int side;
    private final int cells;
    private final Random random;
    private int start;
    private int stride;
    private int step;

    public FloodCursor(int side, Random random) {
        if (side < 1) {
            throw new IllegalArgumentException("side must be >= 1");
        }
        this.side = side;
        this.cells = side * side;
        this.random = random;
        reshuffle();
    }

    /** The next cell index in {@code [0, n²)}. */
    public int next() {
        if (step >= cells) {
            reshuffle();
        }
        int cell = (int) ((start + (long) step * stride) % cells);
        step++;
        return cell;
    }

    /** Column (x offset from the grid's west edge) of a cell. */
    public int x(int cell) {
        return cell % side;
    }

    /** Row (z offset from the grid's north edge) of a cell. */
    public int z(int cell) {
        return cell / side;
    }

    private void reshuffle() {
        step = 0;
        start = random.nextInt(cells);
        if (cells == 1) {
            stride = 1;
            return;
        }
        int candidate = 1 + random.nextInt(cells - 1);
        while (gcd(candidate, cells) != 1) {
            candidate = candidate % (cells - 1) + 1;
        }
        stride = candidate;
    }

    private static int gcd(int a, int b) {
        while (b != 0) {
            int t = a % b;
            a = b;
            b = t;
        }
        return a;
    }
}
