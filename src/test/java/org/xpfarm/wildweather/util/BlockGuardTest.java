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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

class BlockGuardTest {

    @Test
    void unbreakableBlocksAreProtected() {
        for (Material m : new Material[] {Material.BEDROCK, Material.BARRIER, Material.END_PORTAL_FRAME,
                Material.COMMAND_BLOCK, Material.STRUCTURE_BLOCK, Material.REINFORCED_DEEPSLATE}) {
            assertTrue(BlockGuard.isUnbreakable(m), m.name());
        }
        assertFalse(BlockGuard.isUnbreakable(Material.DIRT));
        assertFalse(BlockGuard.isUnbreakable(null));
    }

    @Test
    void protectedWorldsMatchByName() {
        assertTrue(BlockGuard.isProtectedWorld("spawn", List.of("spawn")));
        assertFalse(BlockGuard.isProtectedWorld("world", List.of("spawn")));
        assertFalse(BlockGuard.isProtectedWorld("world", List.of()));
    }
}
