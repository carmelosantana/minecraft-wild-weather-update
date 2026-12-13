/*
 * WildWeatherUpdate - dynamic weather events for Minecraft.
 * Copyright (C) 2026 Carmelo Santana
 *
 * This program is free software: you can redistribute it and/or modify it under the
 * terms of the GNU Affero General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later version.
 * See the LICENSE file at the project root for the full license text.
 */
package org.xpfarm.wildweather.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class PluginConfigTest {

    @Test
    void explosionPowerIsClampedToTheHardMaximum() {
        assertEquals(PluginConfig.MAX_EXPLOSION_POWER, PluginConfig.clampPower(100.0, 8.0));
        assertEquals(PluginConfig.MAX_EXPLOSION_POWER, PluginConfig.clampPower(Double.POSITIVE_INFINITY, 8.0));
        assertEquals(0.0, PluginConfig.clampPower(-5.0, 8.0));
        assertEquals(8.0, PluginConfig.clampPower(Double.NaN, 8.0));
        assertEquals(12.5, PluginConfig.clampPower(12.5, 8.0));
    }
}
