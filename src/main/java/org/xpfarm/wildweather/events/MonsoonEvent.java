package org.xpfarm.wildweather.events;

import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.xpfarm.wildweather.WildWeatherPlugin;
import org.xpfarm.wildweather.config.PluginConfig;
import org.xpfarm.wildweather.util.BlockGuard;
import org.xpfarm.wildweather.util.FloodCursor;
import org.xpfarm.wildweather.util.FloodingUtils;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Monsoon weather event - Heavy rain with flooding effects
 */
public class MonsoonEvent extends WeatherEvent {
    
    private final Set<Location> floodedBlocks;
    private final Map<Location, Integer> originalWaterLevels;
    private BukkitRunnable drainageTask;
    private BukkitRunnable floodingTask;
    private BukkitRunnable effectsTask;

    /** Half-width (blocks) of the square around the centre that a monsoon floods. */
    private static final int FLOOD_RADIUS = 64;

    /** Shuffled, resumable walk over the flood area's columns; created on the first run. */
    private FloodCursor floodCursor;
    
    public MonsoonEvent(WildWeatherPlugin plugin) {
        super(plugin, "Monsoon", plugin.getPluginConfig().getMonsoonDuration());
        this.floodedBlocks = new HashSet<>();
        this.originalWaterLevels = new HashMap<>();
    }

    @Override
    protected void onStart() {
        // Set weather to rain with thunder
        world.setStorm(true);
        world.setThundering(true);
        world.setWeatherDuration((int) duration);
        world.setThunderDuration((int) duration);
        
        // Start flooding effects
        startFloodingTask();
        
        // Start drainage task
        startDrainageTask();
        
        // Start visual and sound effects
        startEffectsTask();
        
        // Notify nearby players
        notifyNearbyPlayers();
    }

    @Override
    protected void onTick() {
        // Main tick logic is handled by the scheduled tasks
        // This method can be used for additional per-tick operations if needed
    }

    @Override
    protected void onEnd() {
        // Stop all tasks
        if (floodingTask != null && !floodingTask.isCancelled()) {
            floodingTask.cancel();
        }
        if (drainageTask != null && !drainageTask.isCancelled()) {
            drainageTask.cancel();
        }
        if (effectsTask != null && !effectsTask.isCancelled()) {
            effectsTask.cancel();
        }
        
        // Gradually restore weather
        world.setStorm(false);
        world.setThundering(false);
        
        // Begin accelerated drainage
        if (plugin.getPluginConfig().isNaturalDrainageEnabled()) {
            startAcceleratedDrainage();
        }
        
        // Notify nearby players
        notifyEventEnd();
    }

    @Override
    public boolean canTriggerAt(Location location) {
        if (location.getWorld().hasStorm()) {
            Biome biome = location.getBlock().getBiome();
            return getAllowedBiomes().contains(biome) && 
                   location.getY() >= plugin.getPluginConfig().getMonsoonMinBiomeAltitude();
        }
        return false;
    }

    @Override
    public List<Biome> getAllowedBiomes() {
        List<Biome> biomes = new ArrayList<>();
        List<String> configBiomes = plugin.getPluginConfig().getMonsoonEnabledBiomes();
        
        // Check if "all" is specified
        if (configBiomes.contains("all") || configBiomes.contains("ALL")) {
            // Return all available biomes
            for (Biome biome : Biome.values()) {
                biomes.add(biome);
            }
            return biomes;
        }
        
        // Parse specific biomes
        for (String biomeName : configBiomes) {
            try {
                biomes.add(Biome.valueOf(biomeName.toUpperCase()));
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Invalid biome name in config: " + biomeName);
            }
        }
        return biomes;
    }

    @Override
    public double getTriggerChance() {
        return plugin.getPluginConfig().getMonsoonChance();
    }

    /**
     * Start the flooding task that creates water accumulation
     */
    private void startFloodingTask() {
        if (!plugin.getPluginConfig().isMonsoonFloodingEnabled()) return;
        
        floodingTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!active) {
                    cancel();
                    return;
                }
                
                runFloodingPass();
            }
        };
        
        floodingTask.runTaskTimer(plugin, 20L, 40L); // Run every 2 seconds
    }

    /**
     * One flooding run. Every examined column counts against
     * {@code performance.flood_candidates_per_run} (placements are separately capped by
     * {@code performance.max_blocks_per_tick}), and the {@link FloodCursor} resumes where the last
     * run stopped in a shuffled order, so a run never sweeps all 16,641 columns from the same corner.
     * Columns in unloaded chunks are skipped without loading them.
     */
    private void runFloodingPass() {
        PluginConfig config = plugin.getPluginConfig();
        if (BlockGuard.isProtectedWorld(world.getName(), config.getProtectedWorlds())) {
            return;
        }
        if (floodCursor == null) {
            floodCursor = new FloodCursor(FLOOD_RADIUS * 2 + 1, new Random());
        }
        int candidates = config.getFloodCandidatesPerRun();
        int maxPlacements = config.getMaxBlocksPerTick();
        double spreadChance = config.getWaterSpreadChance();
        int originX = centerLocation.getBlockX() - FLOOD_RADIUS;
        int originZ = centerLocation.getBlockZ() - FLOOD_RADIUS;
        int placed = 0;
        for (int i = 0; i < candidates && placed < maxPlacements; i++) {
            int cell = floodCursor.next();
            int x = originX + floodCursor.x(cell);
            int z = originZ + floodCursor.z(cell);
            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                continue;
            }
            // Roll the spread chance before the height probe, so rejected columns cost nothing.
            if (ThreadLocalRandom.current().nextDouble() >= spreadChance) {
                continue;
            }
            Location loc = new Location(world, x, centerLocation.getY(), z);
            if (FloodingUtils.canFloodLocation(loc, config) && createFloodWater(loc)) {
                placed++;
            }
        }
    }

    /**
     * Start the drainage task that removes flood water over time
     */
    private void startDrainageTask() {
        if (!plugin.getPluginConfig().isNaturalDrainageEnabled()) return;
        
        drainageTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!active) {
                    cancel();
                    return;
                }
                
                drainFloodWater();
            }
        };
        
        drainageTask.runTaskTimer(plugin, plugin.getPluginConfig().getDrainCheckInterval(), 
                                 plugin.getPluginConfig().getDrainCheckInterval());
    }

    /**
     * Start effects task for visual and sound effects
     */
    private void startEffectsTask() {
        effectsTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!active) {
                    cancel();
                    return;
                }
                
                // Play thunder sounds and lightning effects
                if (plugin.getPluginConfig().isMonsoonSoundEffectsEnabled()) {
                    playThunderEffects();
                }
                
                // Create visual effects
                if (plugin.getPluginConfig().isMonsoonVisualEffectsEnabled()) {
                    createVisualEffects();
                }
            }
        };
        
        effectsTask.runTaskTimer(plugin, 60L, 100L + ThreadLocalRandom.current().nextLong(40)); // Irregular intervals
    }

    /**
     * Create flood water at the specified location
     */
    private boolean createFloodWater(Location location) {
        Block block = FloodingUtils.findSuitableFloodBlock(location);
        if (block == null) return false;
        
        Location floodLoc = block.getLocation();
        Integer original = null;
        if (!originalWaterLevels.containsKey(floodLoc)) {
            original = block.getType() == Material.WATER
                    ? ((Levelled) block.getBlockData()).getLevel()
                    : -1; // Indicates no water originally
        }
        
        // Add or increase water level (refused for protected blocks and worlds)
        if (!FloodingUtils.addFloodWater(block, plugin.getPluginConfig())) {
            return false;
        }
        if (original != null) {
            originalWaterLevels.put(floodLoc, original);
        }
        floodedBlocks.add(floodLoc);
        return true;
    }

    /**
     * Drain flood water according to the configured rate
     */
    private void drainFloodWater() {
        double drainRate = plugin.getPluginConfig().getDrainRateBlocksPerMinute();
        int blocksToDrain = Math.max(1, (int) Math.ceil(drainRate));
        
        Iterator<Location> iterator = floodedBlocks.iterator();
        int drained = 0;
        
        while (iterator.hasNext() && drained < blocksToDrain) {
            Location floodLoc = iterator.next();
            if (!world.isChunkLoaded(floodLoc.getBlockX() >> 4, floodLoc.getBlockZ() >> 4)) {
                continue; // drain it once its chunk is loaded again; never force a load
            }
            Block block = floodLoc.getBlock();
            
            if (FloodingUtils.drainFloodWater(block, originalWaterLevels.get(floodLoc))) {
                iterator.remove();
                originalWaterLevels.remove(floodLoc);
                drained++;
            }
        }
    }

    /**
     * Start accelerated drainage when the event ends
     */
    private void startAcceleratedDrainage() {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (floodedBlocks.isEmpty()) {
                    cancel();
                    return;
                }
                
                // Drain faster when event ends
                drainFloodWater();
                drainFloodWater(); // Drain twice as fast
            }
        }.runTaskTimer(plugin, 20L, 200L); // Every 10 seconds
    }

    /**
     * Play thunder effects for nearby players
     */
    private void playThunderEffects() {
        for (Player player : world.getPlayers()) {
            if (player.getLocation().distance(centerLocation) <= 128) {
                if (ThreadLocalRandom.current().nextDouble() < 0.3) {
                    world.strikeLightningEffect(player.getLocation().add(
                        ThreadLocalRandom.current().nextInt(-32, 33),
                        0,
                        ThreadLocalRandom.current().nextInt(-32, 33)
                    ));
                }
                
                if (ThreadLocalRandom.current().nextDouble() < 0.1) {
                    player.playSound(player.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 
                                   SoundCategory.WEATHER, 0.8f, 
                                   0.8f + ThreadLocalRandom.current().nextFloat() * 0.4f);
                }
            }
        }
    }

    /**
     * Create visual effects like particles
     */
    private void createVisualEffects() {
        for (Player player : world.getPlayers()) {
            if (player.getLocation().distance(centerLocation) <= 64) {
                // Spawn rain particles
                Location particleLoc = player.getLocation().add(
                    ThreadLocalRandom.current().nextInt(-16, 17),
                    ThreadLocalRandom.current().nextInt(5, 15),
                    ThreadLocalRandom.current().nextInt(-16, 17)
                );
                
                world.spawnParticle(Particle.FALLING_WATER, particleLoc, 
                                  5 + ThreadLocalRandom.current().nextInt(10), 
                                  2.0, 0.5, 2.0, 0.1);
            }
        }
    }

    /**
     * Notify nearby players when the monsoon starts
     */
    private void notifyNearbyPlayers() {
        for (Player player : world.getPlayers()) {
            if (player.getLocation().distance(centerLocation) <= 128) {
                player.sendMessage(ChatColor.DARK_BLUE + "⛈ A heavy monsoon is approaching...");
                player.playSound(player.getLocation(), Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 
                               SoundCategory.WEATHER, 1.0f, 0.7f);
            }
        }
    }

    /**
     * Notify nearby players when the monsoon ends
     */
    private void notifyEventEnd() {
        for (Player player : world.getPlayers()) {
            if (player.getLocation().distance(centerLocation) <= 128) {
                player.sendMessage(ChatColor.AQUA + "☀ The monsoon is clearing up...");
            }
        }
    }

    /**
     * Get information about the current flooding state
     * @return Map of flood information
     */
    public Map<String, Object> getFloodingInfo() {
        Map<String, Object> info = new HashMap<>();
        info.put("floodedBlocks", floodedBlocks.size());
        info.put("drainRate", plugin.getPluginConfig().getDrainRateBlocksPerMinute());
        info.put("maxWaterLevel", plugin.getPluginConfig().getMaxWaterLevel());
        info.put("active", active);
        return info;
    }
}
