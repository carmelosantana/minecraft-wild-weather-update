package org.xpfarm.wildweather.events;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.block.Biome;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.FallingBlock;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.xpfarm.wildweather.WildWeatherPlugin;
import org.xpfarm.wildweather.config.PluginConfig;
import org.xpfarm.wildweather.util.BlockGuard;
import org.xpfarm.wildweather.util.SphereScan;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Obsidian Storm - Catastrophic celestial bombardment event
 * Massive obsidian blocks fall from the sky, creating devastating explosions
 */
public class ObsidianStormEvent extends WeatherEvent implements Listener {
    
    private final Set<UUID> fallingBlocks;
    private final Map<Location, Long> craterLocations;
    private BukkitRunnable bombardmentTask;
    private BukkitRunnable effectsTask;
    private BukkitRunnable coolingTask;
    private double currentIntensity;
    private int blocksSpawned;
    private boolean registered = false;
    private final Deque<CraterJob> craterJobs = new ArrayDeque<>();
    private BukkitTask craterTask;

    public ObsidianStormEvent(WildWeatherPlugin plugin) {
        super(plugin, "Obsidian Storm", plugin.getPluginConfig().getObsidianStormDuration());
        this.fallingBlocks = new HashSet<>();
        this.craterLocations = new HashMap<>();
        this.currentIntensity = plugin.getPluginConfig().getObsidianStormMinIntensity();
        this.blocksSpawned = 0;
    }

    @Override
    protected void onStart() {
        // Register event listener for falling block impacts
        if (!registered) {
            Bukkit.getPluginManager().registerEvents(this, plugin);
            registered = true;
        }
        
        // Set dramatic weather
        world.setStorm(true);
        world.setThundering(true);
        world.setWeatherDuration((int) duration);
        world.setThunderDuration((int) duration);
        
        // Start the bombardment
        startBombardmentTask();
        
        // Start visual and sound effects
        startEffectsTask();
        
        // Start crater cooling effects
        if (plugin.getPluginConfig().isObsidianStormCraterCoolingEnabled()) {
            startCoolingTask();
        }
        
        // Notify nearby players with dramatic title
        notifyNearbyPlayersStart();
    }

    @Override
    protected void onTick() {
        // Update intensity over time
        updateIntensity();
        
        // Clean up finished falling blocks
        fallingBlocks.removeIf(uuid -> {
            Entity entity = Bukkit.getEntity(uuid);
            return entity == null || !entity.isValid();
        });
    }

    @Override
    protected void onEnd() {
        // Cancel all tasks
        if (bombardmentTask != null && !bombardmentTask.isCancelled()) {
            bombardmentTask.cancel();
        }
        if (effectsTask != null && !effectsTask.isCancelled()) {
            effectsTask.cancel();
        }
        if (coolingTask != null && !coolingTask.isCancelled()) {
            coolingTask.cancel();
        }
        
        // Unregister event listener
        if (registered) {
            HandlerList.unregisterAll(this);
            registered = false;
        }
        
        // Clean up any remaining falling blocks
        for (UUID uuid : fallingBlocks) {
            Entity entity = Bukkit.getEntity(uuid);
            if (entity != null && entity.isValid()) {
                entity.remove();
            }
        }
        fallingBlocks.clear();
        
        // Gradually restore weather
        world.setStorm(false);
        world.setThundering(false);
        
        // Notify nearby players
        notifyNearbyPlayersEnd();
        
        plugin.getLogger().info("Obsidian Storm ended. Total blocks spawned: " + blocksSpawned);
    }

    /**
     * Trigger precondition: a valid impact site under a clear sky. The storm brings its own weather
     * (it sets the world stormy on start), so it never piggybacks on an existing storm; the natural
     * trigger loop applies this same rule rather than a separate "must already be raining" check.
     */
    @Override
    public boolean canTriggerAt(Location location) {
        World w = location.getWorld();
        return w != null && !w.hasStorm() && isImpactSite(location);
    }

    /**
     * Whether a surface location may receive an impact: allowed biome and altitude, chunk already
     * loaded. Unlike {@link #canTriggerAt} it ignores the weather — once running, the storm itself
     * has made the world stormy, and requiring a clear sky here meant no block could ever spawn.
     */
    private boolean isImpactSite(Location location) {
        World w = location.getWorld();
        if (w == null || !w.isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) {
            return false;
        }
        Biome biome = location.getBlock().getBiome();
        return getAllowedBiomes().contains(biome) &&
               location.getY() >= plugin.getPluginConfig().getObsidianStormMinAltitude() &&
               location.getY() <= plugin.getPluginConfig().getObsidianStormMaxAltitude();
    }

    @Override
    public List<Biome> getAllowedBiomes() {
        List<Biome> biomes = new ArrayList<>();
        List<String> configBiomes = plugin.getPluginConfig().getObsidianStormEnabledBiomes();
        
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
                plugin.getLogger().warning("Invalid biome name in obsidian_storm config: " + biomeName);
            }
        }
        return biomes;
    }

    @Override
    public double getTriggerChance() {
        return plugin.getPluginConfig().getObsidianStormChance();
    }

    /**
     * Start the main bombardment task that spawns falling obsidian blocks
     */
    private void startBombardmentTask() {
        bombardmentTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!active) {
                    cancel();
                    return;
                }
                
                spawnObsidianBlock();
            }
        };
        
        // Start immediately and repeat based on current intensity
        long intervalTicks = calculateBombardmentInterval();
        bombardmentTask.runTaskTimer(plugin, 0L, intervalTicks);
    }

    /**
     * Start the effects task for environmental effects
     */
    private void startEffectsTask() {
        effectsTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!active) {
                    cancel();
                    return;
                }
                
                createEnvironmentalEffects();
            }
        };
        
        effectsTask.runTaskTimer(plugin, 20L, 20L); // Run every second
    }

    /**
     * Start the crater cooling effects task
     */
    private void startCoolingTask() {
        coolingTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!active) {
                    cancel();
                    return;
                }
                
                createCoolingEffects();
            }
        };
        
        coolingTask.runTaskTimer(plugin, 60L, 60L); // Run every 3 seconds
    }

    /**
     * Spawn a falling obsidian block at a random location
     */
    private void spawnObsidianBlock() {
        // Find random location within radius
        int radius = (int) (64 + (currentIntensity * 32)); // Radius increases with intensity
        Location spawnLoc = findRandomSpawnLocation(radius);
        
        if (spawnLoc == null) return;
        
        // Calculate spawn height
        int spawnHeight = spawnLoc.getBlockY() + plugin.getPluginConfig().getObsidianBlockSpawnHeightOffset();
        spawnLoc.setY(Math.min(spawnHeight, world.getMaxHeight() - 10));
        
        // Create falling block
        FallingBlock fallingBlock = world.spawnFallingBlock(spawnLoc, Material.OBSIDIAN.createBlockData());
        
        // Set properties
        fallingBlock.setDropItem(false); // Don't drop items when landing
        fallingBlock.setHurtEntities(true); // Damage entities
        // Note: setFallDamage is not available in 1.21, entities take damage based on fall distance
        
        // Set velocity for faster fall
        double fallSpeed = plugin.getPluginConfig().getObsidianBlockFallSpeed();
        fallingBlock.setVelocity(new Vector(0, -fallSpeed, 0));
        
        // Track the falling block
        fallingBlocks.add(fallingBlock.getUniqueId());
        blocksSpawned++;
        
        // Play dramatic sound effect
        if (plugin.getPluginConfig().isObsidianStormThunderSoundsEnabled()) {
            world.playSound(spawnLoc, Sound.ENTITY_ENDER_DRAGON_GROWL, 2.0f, 0.5f);
            world.playSound(spawnLoc, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.5f, 0.8f);
        }
        
        // Visual effects at spawn
        createSpawnEffects(spawnLoc);
    }

    /**
     * Handle falling block impact and create explosion
     */
    @EventHandler
    public void onBlockLand(EntityChangeBlockEvent event) {
        if (!(event.getEntity() instanceof FallingBlock)) return;
        if (!fallingBlocks.contains(event.getEntity().getUniqueId())) return;
        
        FallingBlock fallingBlock = (FallingBlock) event.getEntity();
        Location impactLoc = fallingBlock.getLocation();
        
        // Remove from tracking
        fallingBlocks.remove(fallingBlock.getUniqueId());
        
        // Cancel the block placement
        event.setCancelled(true);
        
        // Create massive explosion
        createExplosion(impactLoc);
        
        // Track crater location
        craterLocations.put(impactLoc.clone(), System.currentTimeMillis());
    }

    /**
     * Create a devastating explosion at the impact location. Power is clamped to
     * {@link PluginConfig#MAX_EXPLOSION_POWER} (and NaN-safe, e.g. a zero max intensity). Block
     * changes respect {@code protection.*}: nothing is changed in a protected world, and craters are
     * carved by a {@link CraterJob} in bounded per-tick slices that spare unbreakable blocks and tile
     * entities and let region plugins veto each slice.
     */
    private void createExplosion(Location location) {
        PluginConfig config = plugin.getPluginConfig();
        double basePower = config.getObsidianStormBasePower();
        double maxPower = config.getObsidianStormMaxPower();
        double fraction = currentIntensity / config.getObsidianStormMaxIntensity();
        double power = PluginConfig.clampPower(basePower + ((maxPower - basePower) * fraction), basePower);
        boolean fire = config.isObsidianStormFireEffectsEnabled();
        boolean protectedWorld = BlockGuard.isProtectedWorld(world.getName(), config.getProtectedWorlds());

        if (protectedWorld) {
            // Visual and knockback only; no block damage, no crater.
            world.createExplosion(location, (float) power, false, false);
        } else if (config.getObsidianStormDestroyAllBlocks()) {
            enqueueCrater(new CraterJob(location, power, (int) (power / 2), true));
            world.spawnParticle(Particle.EXPLOSION_EMITTER, location, 1);
            world.spawnParticle(Particle.LARGE_SMOKE, location, 50, power / 2.0, power / 2.0, power / 2.0, 0.1);
        } else {
            // Vanilla explosion: the server fires its own explode events for protection plugins.
            world.createExplosion(location, (float) power, fire);
            enqueueCrater(new CraterJob(location, power, (int) (power / 2), false));
        }
        
        // Screen shake effect for nearby players
        if (config.isObsidianStormScreenShakeEnabled()) {
            createScreenShakeEffect(location, power);
        }
        
        // Dramatic sound effects
        world.playSound(location, Sound.ENTITY_ENDER_DRAGON_DEATH, 3.0f, 0.3f);
        world.playSound(location, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 5.0f, 0.1f);
        world.playSound(location, Sound.BLOCK_ANVIL_LAND, 2.0f, 0.1f);
    }

    private void enqueueCrater(CraterJob job) {
        craterJobs.add(job);
        if (craterTask == null) {
            craterTask = Bukkit.getScheduler().runTaskTimer(plugin, this::processCraters, 1L, 1L);
        }
    }

    /** Spends this tick's block budget on queued craters; the task stops itself when none remain. */
    private void processCraters() {
        int budget = plugin.getPluginConfig().getObsidianStormCraterBlocksPerTick();
        while (budget > 0 && !craterJobs.isEmpty()) {
            CraterJob job = craterJobs.peek();
            budget -= job.process(budget);
            if (job.isDone()) {
                craterJobs.poll();
            }
        }
        if (craterJobs.isEmpty() && craterTask != null) {
            craterTask.cancel();
            craterTask = null;
        }
    }

    /**
     * One impact's block changes, carved across ticks: first (for {@code destroy_all_blocks}) the
     * sphere of radius {@code power} — only the offsets inside it, never the bounding cube — then the
     * obsidian lining one block below the impact. Each slice skips unloaded chunks, unbreakable
     * blocks and (by default) tile entities, then is announced as a cancellable
     * {@link BlockExplodeEvent} so region/claim plugins can veto or trim it before anything changes.
     */
    private final class CraterJob {
        private final World craterWorld;
        private final int cx;
        private final int cy;
        private final int cz;
        private final SphereScan sphere;
        private final int liningRadius;
        private final double fireChance;
        private final double obsidianChance;
        private int liningX;
        private int liningZ;
        private boolean liningDone;
        private final int[] offset = new int[3];

        CraterJob(Location center, double power, int liningRadius, boolean carve) {
            PluginConfig config = plugin.getPluginConfig();
            this.craterWorld = center.getWorld();
            this.cx = center.getBlockX();
            this.cy = center.getBlockY();
            this.cz = center.getBlockZ();
            this.sphere = carve ? new SphereScan(power) : new SphereScan(-1);
            this.liningRadius = Math.max(0, liningRadius);
            this.fireChance = config.isObsidianStormFireEffectsEnabled() ? config.getObsidianStormFireSpreadChance() : 0.0;
            this.obsidianChance = config.getObsidianStormCraterObsidianChance();
            this.liningX = -this.liningRadius;
            this.liningZ = -this.liningRadius;
        }

        boolean isDone() {
            return liningDone;
        }

        /** Examines up to {@code budget} positions; returns how many were examined. */
        int process(int budget) {
            PluginConfig config = plugin.getPluginConfig();
            boolean protectTiles = config.isProtectTileEntities();
            List<Block> carve = new ArrayList<>();
            List<Block> line = new ArrayList<>();
            int examined = 0;
            while (examined < budget && sphere.next(offset)) {
                examined++;
                Block block = loadedBlock(cx + offset[0], cy + offset[1], cz + offset[2]);
                if (block != null && !block.getType().isAir() && !BlockGuard.isProtected(block, protectTiles)) {
                    carve.add(block);
                }
            }
            while (examined < budget && sphere.isDone() && !liningDone) {
                examined++;
                int x = liningX;
                int z = liningZ;
                if (++liningZ > liningRadius) {
                    liningZ = -liningRadius;
                    if (++liningX > liningRadius) {
                        liningDone = true;
                    }
                }
                double distance = Math.sqrt(x * x + z * z);
                if (distance > liningRadius) {
                    continue;
                }
                // Higher chance for obsidian at crater edges; the centre always gets obsidian.
                double chance = distance > liningRadius * 0.7 ? obsidianChance : obsidianChance * 0.5;
                if ((x == 0 && z == 0) || ThreadLocalRandom.current().nextDouble() < chance) {
                    Block block = loadedBlock(cx + x, cy - 1, cz + z);
                    if (block != null && !BlockGuard.isProtected(block, protectTiles)) {
                        line.add(block);
                    }
                }
            }
            apply(carve, false);
            apply(line, true);
            return examined;
        }

        private Block loadedBlock(int x, int y, int z) {
            if (!craterWorld.isChunkLoaded(x >> 4, z >> 4)) {
                return null;
            }
            return craterWorld.getBlockAt(x, y, z);
        }

        private void apply(List<Block> blocks, boolean lining) {
            if (blocks.isEmpty()) {
                return;
            }
            Block origin = craterWorld.getBlockAt(cx, cy, cz);
            BlockExplodeEvent event = new BlockExplodeEvent(origin, origin.getState(), blocks, 0.0f,
                    ExplosionResult.DESTROY);
            Bukkit.getPluginManager().callEvent(event);
            if (event.isCancelled()) {
                return;
            }
            for (Block block : event.blockList()) {
                if (lining) {
                    block.setType(Material.OBSIDIAN);
                } else if (fireChance > 0.0 && ThreadLocalRandom.current().nextDouble() < fireChance) {
                    block.setType(Material.FIRE);
                } else {
                    block.setType(Material.AIR);
                }
            }
        }
    }

    /**
     * Create screen shake effect for nearby players
     */
    private void createScreenShakeEffect(Location location, double power) {
        double maxDistance = power * 8; // Shake effect radius
        
        for (Player player : world.getPlayers()) {
            double distance = player.getLocation().distance(location);
            if (distance <= maxDistance) {
                // Create shake effect by rapidly changing player's view
                Vector randomOffset = new Vector(
                    (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.5,
                    (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.5,
                    (ThreadLocalRandom.current().nextDouble() - 0.5) * 0.5
                );
                
                // Apply temporary velocity for shake effect
                player.setVelocity(randomOffset);
                
                // Play screen flash effect
                player.showTitle(Title.title(
                    Component.empty(),
                    Component.empty(),
                    Title.Times.times(Duration.ZERO, Duration.ofMillis(100), Duration.ZERO)
                ));
            }
        }
    }

    /**
     * Find a random spawn location within the given radius
     */
    private Location findRandomSpawnLocation(int radius) {
        for (int attempts = 0; attempts < 10; attempts++) {
            int x = centerLocation.getBlockX() + ThreadLocalRandom.current().nextInt(-radius, radius + 1);
            int z = centerLocation.getBlockZ() + ThreadLocalRandom.current().nextInt(-radius, radius + 1);
            if (!world.isChunkLoaded(x >> 4, z >> 4)) {
                continue; // never load a chunk to pick an impact site
            }
            
            // Find surface level
            Location testLoc = new Location(world, x, world.getHighestBlockYAt(x, z), z);
            
            if (isImpactSite(testLoc)) {
                return testLoc;
            }
        }
        
        return null; // Couldn't find suitable location
    }

    /**
     * Update the storm intensity over time
     */
    private void updateIntensity() {
        double escalationRate = plugin.getPluginConfig().getObsidianStormEscalationRate();
        double maxIntensity = plugin.getPluginConfig().getObsidianStormMaxIntensity();
        
        // Increase intensity over time
        long elapsedTicks = (System.currentTimeMillis() - startTime) / 50; // Convert to ticks
        double timeProgress = (double) elapsedTicks / duration;
        
        currentIntensity = Math.min(maxIntensity, 
            plugin.getPluginConfig().getObsidianStormMinIntensity() + (timeProgress * escalationRate * maxIntensity));
    }

    /**
     * Calculate bombardment interval based on current intensity
     */
    private long calculateBombardmentInterval() {
        int baseFreq = plugin.getPluginConfig().getObsidianBlockBaseFrequency();
        int maxFreq = plugin.getPluginConfig().getObsidianBlockMaxFrequency();
        
        // Calculate blocks per minute based on intensity
        double blocksPerMinute = baseFreq + ((maxFreq - baseFreq) * (currentIntensity / plugin.getPluginConfig().getObsidianStormMaxIntensity()));
        
        // Convert to ticks between spawns
        return Math.max(1L, (long) (1200 / blocksPerMinute)); // 1200 ticks = 1 minute
    }

    /**
     * Create environmental effects during the storm
     */
    private void createEnvironmentalEffects() {
        // Smoke particles around center
        if (plugin.getPluginConfig().isObsidianStormSmokeParticlesEnabled()) {
            world.spawnParticle(Particle.LARGE_SMOKE, centerLocation, 20, 32, 8, 32, 0.1);
            world.spawnParticle(Particle.ASH, centerLocation, 50, 64, 16, 64, 0.05);
        }
        
        // Ambient thunder sounds
        if (plugin.getPluginConfig().isObsidianStormThunderSoundsEnabled() && 
            ThreadLocalRandom.current().nextDouble() < 0.3) {
            world.playSound(centerLocation, Sound.ENTITY_LIGHTNING_BOLT_THUNDER, 1.0f, 
                           0.5f + ThreadLocalRandom.current().nextFloat() * 0.5f);
        }
    }

    /**
     * Create cooling effects at crater locations
     */
    private void createCoolingEffects() {
        Iterator<Map.Entry<Location, Long>> iterator = craterLocations.entrySet().iterator();
        
        while (iterator.hasNext()) {
            Map.Entry<Location, Long> entry = iterator.next();
            Location craterLoc = entry.getKey();
            long creationTime = entry.getValue();
            
            // Remove old craters (after 5 minutes)
            if (System.currentTimeMillis() - creationTime > 300000) {
                iterator.remove();
                continue;
            }
            
            // Create smoke and steam effects
            world.spawnParticle(Particle.SMOKE, craterLoc, 5, 2, 1, 2, 0.02);
            world.spawnParticle(Particle.WHITE_ASH, craterLoc, 3, 1, 1, 1, 0.01);
        }
    }

    /**
     * Create visual effects at spawn location
     */
    private void createSpawnEffects(Location location) {
        world.spawnParticle(Particle.PORTAL, location, 30, 2, 2, 2, 0.1);
        world.spawnParticle(Particle.FLAME, location, 10, 1, 1, 1, 0.05);
    }

    /**
     * Notify nearby players when the storm starts
     */
    private void notifyNearbyPlayersStart() {
        Component title = Component.text("🛢️ OBSIDIAN STORM", NamedTextColor.DARK_RED);
        Component subtitle = Component.text("Seek immediate shelter!", NamedTextColor.RED);
        
        for (Player player : world.getPlayers()) {
            if (player.getLocation().distance(centerLocation) <= 200) {
                player.showTitle(Title.title(title, subtitle, 
                    Title.Times.times(Duration.ofSeconds(1), Duration.ofSeconds(4), Duration.ofSeconds(1))));
                
                player.sendMessage(Component.text("⚠️ ", NamedTextColor.RED)
                    .append(Component.text("A catastrophic Obsidian Storm has begun! Find shelter immediately!", NamedTextColor.YELLOW)));
            }
        }
    }

    /**
     * Notify nearby players when the storm ends
     */
    private void notifyNearbyPlayersEnd() {
        Component message = Component.text("🌤️ ", NamedTextColor.GOLD)
            .append(Component.text("The Obsidian Storm has passed. Beware of the scorched craters.", NamedTextColor.GRAY));
        
        for (Player player : world.getPlayers()) {
            if (player.getLocation().distance(centerLocation) <= 200) {
                player.sendMessage(message);
            }
        }
    }
}
