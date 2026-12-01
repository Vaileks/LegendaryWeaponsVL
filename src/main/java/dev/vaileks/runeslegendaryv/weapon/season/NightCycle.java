package dev.vaileks.runeslegendaryv.weapon.season;

import org.bukkit.Bukkit;
import org.bukkit.GameRule;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Owns only the time change it applied; administrator time changes take precedence. */
final class NightCycle {
    private static final NamespacedKey ORIGINAL =
            new NamespacedKey("legendaryweaponsvl", "night_original_time");
    private static final NamespacedKey APPLIED =
            new NamespacedKey("legendaryweaponsvl", "night_applied_time");
    private static final NamespacedKey READY =
            new NamespacedKey("legendaryweaponsvl", "night_ready_at");

    private record Snapshot(World world, long original, long applied, boolean ticking) {}

    private final Map<UUID, Snapshot> worlds = new HashMap<>();
    private int remaining;

    static void recover(World world) {
        var pdc = world.getPersistentDataContainer();
        Long original = pdc.get(ORIGINAL, PersistentDataType.LONG);
        Long applied = pdc.get(APPLIED, PersistentDataType.LONG);
        if (original != null && applied != null) {
            long advanced = world.getFullTime() - applied;
            if (advanced >= 0 && advanced <= 12020) world.setFullTime(original + advanced);
        }
        pdc.remove(ORIGINAL);
        pdc.remove(APPLIED);
    }

    long cooldownMillis() {
        long ready = 0;
        for (World world : Bukkit.getWorlds())
            ready =
                    Math.max(
                            ready,
                            world.getPersistentDataContainer()
                                    .getOrDefault(READY, PersistentDataType.LONG, 0L));
        return Math.max(0, ready - System.currentTimeMillis());
    }

    int remainingTicks() {
        return remaining;
    }

    void unload(World world) {
        Snapshot snapshot = worlds.remove(world.getUID());
        if (snapshot != null) restore(snapshot);
    }

    boolean active() {
        return remaining > 0;
    }

    void start(int duration, int time, int cooldown) {
        remaining = duration;
        for (World world : Bukkit.getWorlds()) {
            if (world.getEnvironment() != World.Environment.NORMAL) continue;
            addWorld(world, time);
            world.getPersistentDataContainer()
                    .set(
                            READY,
                            PersistentDataType.LONG,
                            System.currentTimeMillis() + cooldown * 50L);
        }
    }

    void addWorld(World world, int time) {
        if (!active()
                || world.getEnvironment() != World.Environment.NORMAL
                || worlds.containsKey(world.getUID())) return;
        long original = world.getFullTime();
        long applied = Math.floorDiv(original, 24000L) * 24000L + time;
        Snapshot snapshot =
                new Snapshot(
                        world,
                        original,
                        applied,
                        Boolean.TRUE.equals(world.getGameRuleValue(GameRule.DO_DAYLIGHT_CYCLE)));
        worlds.put(world.getUID(), snapshot);
        world.getPersistentDataContainer().set(ORIGINAL, PersistentDataType.LONG, original);
        world.getPersistentDataContainer().set(APPLIED, PersistentDataType.LONG, applied);
        world.setFullTime(applied);
    }

    void tick() {
        if (remaining > 0 && --remaining == 0) close();
    }

    void close() {
        for (Snapshot snapshot : worlds.values()) {
            restore(snapshot);
        }
        worlds.clear();
        remaining = 0;
    }

    private void restore(Snapshot snapshot) {
        World world = snapshot.world();
        long advanced = world.getFullTime() - snapshot.applied();
        if (advanced >= 0 && advanced <= 12020)
            world.setFullTime(snapshot.original() + (snapshot.ticking() ? advanced : 0));
        world.getPersistentDataContainer().remove(ORIGINAL);
        world.getPersistentDataContainer().remove(APPLIED);
    }

    static boolean dark(org.bukkit.Location at, SeasonItem blade) {
        int threshold = blade.integer("passive.darkness-threshold", 0, 0, 15);
        if (at.getBlock().getLightFromBlocks() > threshold) return false;
        World world = at.getWorld();
        long time = world.getTime();
        return (world.getEnvironment() == World.Environment.NORMAL && time >= 13000 && time < 23000)
                || (blade.config().getBoolean("passive.underground-darkness", true)
                        && at.getBlock().getLightFromSky() <= threshold);
    }
}
