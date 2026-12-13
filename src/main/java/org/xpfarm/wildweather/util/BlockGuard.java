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

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.TileState;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/**
 * The structural protection gate every destructive weather write passes through. Weather is
 * unattributed (no player caused it), so the checks are: never a block in a protected world, never
 * an unbreakable block (bedrock, barriers, portal frames, command blocks...), and — unless
 * {@code protection.protect_tile_entities} is turned off — never a tile entity (chests, furnaces,
 * hoppers, signs, spawners...), whose contents a plain block write would wipe.
 *
 * <p>Region/claim plugins get their say separately: crater writes are announced as a cancellable
 * {@link org.bukkit.event.block.BlockExplodeEvent} first (see {@code ObsidianStormEvent}).
 */
public final class BlockGuard {

    /** Blocks no survival player can break; weather never touches them either. */
    static final Set<Material> UNBREAKABLE = EnumSet.of(
            Material.BEDROCK,
            Material.BARRIER,
            Material.LIGHT,
            Material.STRUCTURE_VOID,
            Material.STRUCTURE_BLOCK,
            Material.JIGSAW,
            Material.COMMAND_BLOCK,
            Material.CHAIN_COMMAND_BLOCK,
            Material.REPEATING_COMMAND_BLOCK,
            Material.END_PORTAL,
            Material.END_PORTAL_FRAME,
            Material.END_GATEWAY,
            Material.NETHER_PORTAL,
            Material.REINFORCED_DEEPSLATE,
            Material.MOVING_PISTON,
            Material.TEST_BLOCK,
            Material.TEST_INSTANCE_BLOCK);

    private BlockGuard() {
    }

    /** Whether {@code type} is on the fixed unbreakable list (pure; no server needed). */
    public static boolean isUnbreakable(Material type) {
        return type != null && UNBREAKABLE.contains(type);
    }

    /** Whether {@code worldName} is listed in {@code protection.protected_worlds}. */
    public static boolean isProtectedWorld(String worldName, Collection<String> protectedWorlds) {
        return !protectedWorlds.isEmpty() && protectedWorlds.contains(worldName);
    }

    /**
     * Whether weather must leave {@code block} alone: unbreakable (fixed list or negative hardness),
     * or a tile entity when {@code protectTileEntities} is set. Protected worlds are checked once per
     * operation by the caller via {@link #isProtectedWorld}.
     */
    public static boolean isProtected(Block block, boolean protectTileEntities) {
        Material type = block.getType();
        if (isUnbreakable(type) || type.getHardness() < 0.0f) {
            return true;
        }
        // getState(false) avoids copying the block entity just to test its type.
        return protectTileEntities && block.getState(false) instanceof TileState;
    }
}
