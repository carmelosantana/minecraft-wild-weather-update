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

/**
 * Resumable iteration over the integer offsets inside a sphere ({@code dx² + dy² + dz² <= r²}),
 * column by column. Only the offsets inside the sphere are produced — never the full bounding cube —
 * and the scan can be paused after any number of offsets and resumed on a later tick, which is what
 * lets a crater be carved in bounded per-tick slices.
 */
public final class SphereScan {

    private final double radiusSquared;
    private final int bound;
    private int dx;
    private int dz;
    private int dy;
    private int dyMax;
    private boolean columnOpen;
    private boolean done;

    public SphereScan(double radius) {
        double r = Math.max(0.0, radius);
        this.radiusSquared = r * r;
        this.bound = (int) Math.floor(r);
        this.dx = -bound;
        this.dz = -bound - 1; // advanced to -bound on the first column
        this.done = radius < 0.0 || Double.isNaN(radius); // negative radius: an empty scan
    }

    /**
     * Writes the next offset into {@code out} as {@code {dx, dy, dz}}.
     *
     * @return false once the sphere is exhausted
     */
    public boolean next(int[] out) {
        while (!done) {
            if (columnOpen && dy <= dyMax) {
                out[0] = dx;
                out[1] = dy;
                out[2] = dz;
                dy++;
                return true;
            }
            advanceColumn();
        }
        return false;
    }

    public boolean isDone() {
        return done;
    }

    private void advanceColumn() {
        columnOpen = false;
        while (true) {
            dz++;
            if (dz > bound) {
                dz = -bound;
                dx++;
                if (dx > bound) {
                    done = true;
                    return;
                }
            }
            double rest = radiusSquared - (double) dx * dx - (double) dz * dz;
            if (rest >= 0.0) {
                dyMax = (int) Math.floor(Math.sqrt(rest));
                dy = -dyMax;
                columnOpen = true;
                return;
            }
        }
    }
}
