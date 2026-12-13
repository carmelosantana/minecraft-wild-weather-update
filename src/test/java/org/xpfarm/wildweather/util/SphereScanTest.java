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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SphereScanTest {

    private static int bruteForce(double r) {
        int bound = (int) r;
        int n = 0;
        for (int x = -bound; x <= bound; x++) {
            for (int y = -bound; y <= bound; y++) {
                for (int z = -bound; z <= bound; z++) {
                    if (x * x + y * y + z * z <= r * r) {
                        n++;
                    }
                }
            }
        }
        return n;
    }

    @Test
    void yieldsExactlyTheSphereNotTheCube() {
        double power = 16.0;
        SphereScan scan = new SphereScan(power);
        int[] o = new int[3];
        Set<String> seen = new HashSet<>();
        while (scan.next(o)) {
            assertTrue(o[0] * o[0] + o[1] * o[1] + o[2] * o[2] <= power * power);
            assertTrue(seen.add(o[0] + "," + o[1] + "," + o[2]));
        }
        assertEquals(bruteForce(power), seen.size());
        assertTrue(seen.size() < 33 * 33 * 33, "must not visit the 35,937-coordinate cube");
    }

    @Test
    void fractionalRadiusMatchesBruteForce() {
        SphereScan scan = new SphereScan(9.6);
        int[] o = new int[3];
        int n = 0;
        while (scan.next(o)) {
            n++;
        }
        assertEquals(bruteForce(9.6), n);
    }

    @Test
    void resumesAcrossSlices() {
        SphereScan scan = new SphereScan(4.0);
        int[] o = new int[3];
        int total = 0;
        while (!scan.isDone()) {
            for (int i = 0; i < 10 && scan.next(o); i++) {
                total++;
            }
        }
        assertEquals(bruteForce(4.0), total);
    }

    @Test
    void negativeRadiusIsEmpty() {
        SphereScan scan = new SphereScan(-1);
        assertFalse(scan.next(new int[3]));
        assertTrue(scan.isDone());
    }
}
