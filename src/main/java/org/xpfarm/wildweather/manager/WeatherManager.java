package org.xpfarm.wildweather.manager;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.xpfarm.wildweather.WildWeatherPlugin;
import org.xpfarm.wildweather.events.WeatherEvent;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;

/**
 * Manages all weather events and their lifecycle
 */
public class WeatherManager {
    
    private final WildWeatherPlugin plugin;
    private final EventRegistry<WeatherEvent> registeredEvents;
    private final Set<WeatherEvent> activeEvents;
    private final Map<String, Long> lastTriggerTimes;

    public WeatherManager(WildWeatherPlugin plugin) {
        this.plugin = plugin;
        this.registeredEvents = new EventRegistry<>();
        this.activeEvents = new HashSet<>();
        this.lastTriggerTimes = new HashMap<>();
        
        startEventTicker();
    }

    /**
     * Register a weather event type by factory. Every trigger builds a fresh instance, so two runs of
     * the same type never share (and overwrite) task handles. One extra instance is built now as the
     * never-started prototype used for read-only checks (name, trigger chance, location rules).
     * @param factory Builds a new, not-yet-started event
     */
    public void registerEvent(Supplier<? extends WeatherEvent> factory) {
        WeatherEvent prototype = factory.get();
        registeredEvents.register(prototype.getName(), factory, prototype);
        plugin.getLogger().info("Registered weather event: " + prototype.getName());
    }

    /**
     * Register a single event instance (kept for API compatibility). The instance is reused, so it
     * can only run once at a time: a trigger while it is still active is refused. Prefer
     * {@link #registerEvent(Supplier)}.
     * @param event The weather event to register
     */
    public void registerEvent(WeatherEvent event) {
        registeredEvents.register(event.getName(), () -> event, event);
        plugin.getLogger().info("Registered weather event: " + event.getName());
    }

    /**
     * Unregister a weather event
     * @param eventName The name of the event to unregister
     */
    public void unregisterEvent(String eventName) {
        registeredEvents.remove(eventName);
        for (WeatherEvent event : new ArrayList<>(activeEvents)) {
            if (event.getName().equalsIgnoreCase(eventName)) {
                event.end();
                activeEvents.remove(event);
            }
        }
    }

    /**
     * Trigger a weather event manually
     * @param eventName The name of the event to trigger
     * @param location The location where to trigger the event
     * @return true if the event was triggered successfully
     */
    public boolean triggerEvent(String eventName, Location location) {
        WeatherEvent prototype = registeredEvents.prototype(eventName);
        if (prototype == null) {
            return false;
        }

        // Check if we've reached max concurrent events
        if (activeEvents.size() >= plugin.getPluginConfig().getMaxConcurrentEvents()) {
            plugin.getLogger().info("Cannot trigger " + eventName + ": max concurrent events reached");
            return false;
        }

        // Check if the event can trigger at this location
        if (!prototype.canTriggerAt(location)) {
            plugin.getLogger().info("Cannot trigger " + eventName + " at location: conditions not met");
            return false;
        }

        // Create a new instance of the event (clone the prototype)
        WeatherEvent newEvent = createEventInstance(eventName);
        if (newEvent == null) {
            return false;
        }

        // Start the event
        newEvent.start(location.getWorld(), location);
        activeEvents.add(newEvent);
        
        // Update last trigger time
        lastTriggerTimes.put(eventName.toLowerCase(), System.currentTimeMillis());
        
        plugin.getLogger().info("Triggered weather event: " + eventName + " at " + 
                               location.getBlockX() + ", " + location.getBlockZ());
        
        return true;
    }

    /**
     * Force trigger a weather event (bypasses condition checks)
     * @param eventName The name of the event to trigger
     * @param location The location where to trigger the event
     * @return true if the event was triggered successfully
     */
    public boolean forceEvent(String eventName, Location location) {
        WeatherEvent prototype = registeredEvents.prototype(eventName);
        if (prototype == null) {
            return false;
        }

        // Check if we've reached max concurrent events
        if (activeEvents.size() >= plugin.getPluginConfig().getMaxConcurrentEvents()) {
            plugin.getLogger().info("Cannot force " + eventName + ": max concurrent events reached");
            return false;
        }

        // Skip condition checks - this is a forced trigger
        plugin.getLogger().info("Force triggering " + eventName + " (bypassing conditions)");

        // Create a new instance of the event (clone the prototype)
        WeatherEvent newEvent = createEventInstance(eventName);
        if (newEvent == null) {
            return false;
        }

        // Start the event
        newEvent.start(location.getWorld(), location);
        activeEvents.add(newEvent);
        
        // Update last trigger time
        lastTriggerTimes.put(eventName.toLowerCase(), System.currentTimeMillis());
        
        plugin.getLogger().info("Force triggered weather event: " + eventName + " at " + 
                               location.getBlockX() + ", " + location.getBlockZ());
        
        return true;
    }

    /**
     * Trigger a weather event at a player's location
     * @param eventName The name of the event to trigger
     * @param playerName The name of the player at whose location to trigger
     * @return true if the event was triggered successfully
     */
    public boolean triggerEventAtPlayer(String eventName, String playerName) {
        Player player = Bukkit.getPlayer(playerName);
        if (player == null || !player.isOnline()) {
            return false;
        }
        
        return triggerEvent(eventName, player.getLocation());
    }

    /**
     * Force trigger a weather event at a player's location (bypasses condition checks)
     * @param eventName The name of the event to trigger
     * @param playerName The name of the player at whose location to trigger
     * @return true if the event was triggered successfully
     */
    public boolean forceEventAtPlayer(String eventName, String playerName) {
        Player player = Bukkit.getPlayer(playerName);
        if (player == null || !player.isOnline()) {
            return false;
        }
        
        return forceEvent(eventName, player.getLocation());
    }

    /**
     * Cancel a specific active weather event
     * @param eventId The UUID of the event to cancel
     * @return true if the event was found and cancelled
     */
    public boolean cancelEvent(UUID eventId) {
        for (WeatherEvent event : activeEvents) {
            if (event.getEventId().equals(eventId)) {
                event.end();
                activeEvents.remove(event);
                plugin.getLogger().info("Cancelled weather event: " + event.getName());
                return true;
            }
        }
        return false;
    }

    /**
     * Cancel all active weather events
     */
    public void cancelAllEvents() {
        for (WeatherEvent event : new HashSet<>(activeEvents)) {
            event.end();
        }
        activeEvents.clear();
        plugin.getLogger().info("Cancelled all active weather events");
    }

    /**
     * Check for natural triggers across all worlds
     */
    public void checkForNaturalTriggers() {
        for (World world : Bukkit.getWorlds()) {
            if (world.getEnvironment() != World.Environment.NORMAL) {
                continue; // Only check normal worlds
            }
            
            // Skip if no players are in this world
            if (world.getPlayers().isEmpty()) {
                continue;
            }
            
            checkWorldForTriggers(world);
        }
    }

    /**
     * Check a specific world for weather event triggers
     * @param world The world to check
     */
    private void checkWorldForTriggers(World world) {
        // Check each registered event
        for (WeatherEvent prototype : registeredEvents.prototypes()) {
            String eventName = prototype.getName().toLowerCase();
            
            // Check cooldown
            if (isEventOnCooldown(eventName)) {
                continue;
            }
            
            // Check if event can naturally trigger
            if (shouldTriggerEvent(prototype, world)) {
                // Find a suitable location for the event
                Location triggerLocation = findTriggerLocation(prototype, world);
                if (triggerLocation != null) {
                    triggerEvent(prototype.getName(), triggerLocation);
                    break; // Only trigger one event per check cycle
                }
            }
        }
    }

    /**
     * Check if an event is on cooldown
     * @param eventName The name of the event
     * @return true if the event is on cooldown
     */
    private boolean isEventOnCooldown(String eventName) {
        Long lastTrigger = lastTriggerTimes.get(eventName);
        if (lastTrigger == null) {
            return false;
        }
        
        // Different cooldowns for different events
        long cooldownMs;
        if (eventName.equals("obsidian storm")) {
            // Obsidian Storm has a much longer cooldown (hours)
            cooldownMs = plugin.getPluginConfig().getObsidianStormCooldownHours() * 60 * 60 * 1000;
        } else {
            // Default 30 minute cooldown for other events
            cooldownMs = 30 * 60 * 1000;
        }
        
        return (System.currentTimeMillis() - lastTrigger) < cooldownMs;
    }

    /**
     * Determine if an event should trigger naturally
     * @param event The weather event prototype
     * @param world The world to check
     * @return true if the event should trigger
     */
    private boolean shouldTriggerEvent(WeatherEvent event, World world) {
        // Weather preconditions live in each event's canTriggerAt (Monsoon needs rain, Obsidian Storm
        // needs a clear sky), checked by findTriggerLocation; a global "must be raining" gate here
        // made Obsidian Storm impossible to trigger naturally.
        // Random chance check
        double triggerChance = event.getTriggerChance();
        return ThreadLocalRandom.current().nextDouble() < triggerChance;
    }

    /**
     * Find a suitable location to trigger an event
     * @param event The weather event prototype
     * @param world The world to search in
     * @return A suitable location or null if none found
     */
    private Location findTriggerLocation(WeatherEvent event, World world) {
        // Try to find a location near active players
        List<Player> players = world.getPlayers();
        if (players.isEmpty()) {
            return null;
        }
        
        // Pick a random player and search around them
        Player randomPlayer = players.get(ThreadLocalRandom.current().nextInt(players.size()));
        Location playerLoc = randomPlayer.getLocation();
        
        // Search in a radius around the player
        int searchRadius = 64;
        for (int attempts = 0; attempts < 10; attempts++) {
            int offsetX = ThreadLocalRandom.current().nextInt(-searchRadius, searchRadius + 1);
            int offsetZ = ThreadLocalRandom.current().nextInt(-searchRadius, searchRadius + 1);
            
            Location testLoc = playerLoc.clone().add(offsetX, 0, offsetZ);
            if (!world.isChunkLoaded(testLoc.getBlockX() >> 4, testLoc.getBlockZ() >> 4)) {
                continue; // never load a chunk to search for a trigger site
            }
            testLoc.setY(world.getHighestBlockYAt(testLoc));
            
            if (event.canTriggerAt(testLoc)) {
                return testLoc;
            }
        }
        
        return null;
    }

    /**
     * Create a new instance of a weather event
     * @param prototype The prototype event
     * @param location The location where it will be triggered
     * @return A new event instance or null if creation failed
     */
    private WeatherEvent createEventInstance(String eventName) {
        try {
            WeatherEvent event = registeredEvents.create(eventName);
            if (event != null && event.isActive()) {
                // Only a legacy single-instance registration can hand back a running event.
                plugin.getLogger().info("Cannot trigger " + eventName + ": that event instance is already running");
                return null;
            }
            return event;
        } catch (RuntimeException e) {
            plugin.getLogger().severe("Failed to create event instance: " + e.getMessage());
            return null;
        }
    }

    /**
     * Start the event ticker that manages active events
     */
    private void startEventTicker() {
        new BukkitRunnable() {
            @Override
            public void run() {
                if (activeEvents.isEmpty()) {
                    return; // nothing running: no allocation, no work
                }
                // Tick all active events (copy: an event may end and be removed mid-pass)
                for (WeatherEvent event : new ArrayList<>(activeEvents)) {
                    if (event.isActive()) {
                        event.tick();
                    }
                }
                activeEvents.removeIf(event -> !event.isActive());
            }
        }.runTaskTimer(plugin, 20L, 20L); // Run every second
    }

    // Getters for information
    
    /**
     * Get all registered event names
     * @return Set of registered event names
     */
    public Set<String> getRegisteredEventNames() {
        return registeredEvents.names();
    }

    /**
     * Get all active events
     * @return Set of active weather events
     */
    public Set<WeatherEvent> getActiveEvents() {
        return new HashSet<>(activeEvents);
    }

    /**
     * Get a registered event by name
     * @param eventName The name of the event
     * @return The weather event or null if not found
     */
    public WeatherEvent getRegisteredEvent(String eventName) {
        return registeredEvents.prototype(eventName);
    }

    /**
     * Check if an event is currently active
     * @param eventName The name of the event to check
     * @return true if the event is active
     */
    public boolean isEventActive(String eventName) {
        return activeEvents.stream()
                .anyMatch(event -> event.getName().equalsIgnoreCase(eventName) && event.isActive());
    }

    /**
     * Get status information about the weather manager
     * @return Map containing status information
     */
    public Map<String, Object> getStatus() {
        Map<String, Object> status = new HashMap<>();
        status.put("registeredEvents", registeredEvents.size());
        status.put("activeEvents", activeEvents.size());
        status.put("maxConcurrentEvents", plugin.getPluginConfig().getMaxConcurrentEvents());
        
        List<Map<String, Object>> activeEventInfo = new ArrayList<>();
        for (WeatherEvent event : activeEvents) {
            Map<String, Object> eventInfo = new HashMap<>();
            eventInfo.put("name", event.getName());
            eventInfo.put("duration", event.getRemainingDuration());
            eventInfo.put("world", event.getWorld().getName());
            eventInfo.put("location", event.getCenterLocation());
            activeEventInfo.add(eventInfo);
        }
        status.put("activeEventDetails", activeEventInfo);
        
        return status;
    }

    /**
     * Force a weather event to start at a player's location, bypassing all condition checks
     * @param event The weather event to force
     * @param player The player to center the event on
     * @return true if the event was started successfully
     */
    public boolean forceEventAtPlayer(WeatherEvent event, Player player) {
        if (activeEvents.size() >= plugin.getPluginConfig().getMaxConcurrentEvents() || event.isActive()) {
            return false;
        }

        activeEvents.add(event);
        event.start(player.getWorld(), player.getLocation());
        lastTriggerTimes.put(event.getName().toLowerCase(), System.currentTimeMillis());
        
        plugin.getLogger().info("Forced weather event: " + event.getName() + " at player " + player.getName());
        return true;
    }

    /**
     * Force a weather event to start at a specific location, bypassing all condition checks
     * @param event The weather event to force
     * @param location The location to center the event on
     * @return true if the event was started successfully
     */
    public boolean forceEvent(WeatherEvent event, Location location) {
        if (activeEvents.size() >= plugin.getPluginConfig().getMaxConcurrentEvents() || event.isActive()) {
            return false;
        }

        activeEvents.add(event);
        event.start(location.getWorld(), location);
        lastTriggerTimes.put(event.getName().toLowerCase(), System.currentTimeMillis());
        
        plugin.getLogger().info("Forced weather event: " + event.getName() + " at location " + 
                               location.getBlockX() + ", " + location.getBlockZ());
        return true;
    }
}
