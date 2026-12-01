package dev.vaileks.runeslegendaryv.weapon.season;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerVelocityEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Holds the stun position, without cancelling item use or pearl launches. */
public final class StunLocks implements Listener {
    private final JavaPlugin plugin;
    private final java.util.function.LongSupplier clock;
    private final Map<UUID, Lock> locks = new ConcurrentHashMap<>();
    private final ThreadLocal<Boolean> restoring = ThreadLocal.withInitial(() -> false);

    private static final class Lock {
        final Location anchor;
        final long until;
        BukkitTask task;

        Lock(Location anchor, long until) {
            this.anchor = anchor;
            this.until = until;
        }
    }

    public StunLocks(JavaPlugin plugin) {
        this(plugin, System::currentTimeMillis);
    }

    public StunLocks(JavaPlugin plugin, java.util.function.LongSupplier clock) {
        this.plugin = plugin;
        this.clock = java.util.Objects.requireNonNull(clock);
    }

    public void freeze(Player player, long milliseconds) {
        clear(player.getUniqueId());
        Lock lock = new Lock(player.getLocation().clone(), clock.getAsLong() + milliseconds);
        locks.put(player.getUniqueId(), lock);
        player.leaveVehicle();
        player.setVelocity(new Vector());
        lock.task =
                org.bukkit.Bukkit.getScheduler()
                        .runTaskTimer(
                                plugin,
                                () -> {
                                    if (active(player) != lock
                                            || !player.isOnline()
                                            || player.isDead()) {
                                        clear(player.getUniqueId());
                                        return;
                                    }
                                    player.setVelocity(new Vector());
                                    player.setFallDistance(0);
                                    Location now = player.getLocation();
                                    if (now.getWorld() != lock.anchor.getWorld()) {
                                        clear(player.getUniqueId());
                                        return;
                                    }
                                    if (now.distanceSquared(lock.anchor) > .0001) {
                                        Location destination = lock.anchor.clone();
                                        destination.setYaw(now.getYaw());
                                        destination.setPitch(now.getPitch());
                                        restoring.set(true);
                                        try {
                                            player.teleport(
                                                    destination,
                                                    PlayerTeleportEvent.TeleportCause.PLUGIN);
                                        } finally {
                                            restoring.remove();
                                        }
                                    }
                                },
                                1,
                                1);
    }

    private Lock active(Player player) {
        Lock lock = locks.get(player.getUniqueId());
        if (lock != null && lock.until <= clock.getAsLong()) {
            clear(player.getUniqueId());
            return null;
        }
        return lock;
    }

    private void clear(UUID id) {
        Lock lock = locks.remove(id);
        if (lock != null && lock.task != null) lock.task.cancel();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onMove(PlayerMoveEvent event) {
        if (event instanceof PlayerTeleportEvent) return;
        Lock lock = active(event.getPlayer());
        if (lock == null || event.getTo() == null) return;
        Location to = lock.anchor.clone();
        to.setYaw(event.getTo().getYaw());
        to.setPitch(event.getTo().getPitch());
        // Paper retains this Location reference when reverting a cancelled move.
        Location from = event.getFrom();
        from.setWorld(to.getWorld());
        from.setX(to.getX());
        from.setY(to.getY());
        from.setZ(to.getZ());
        from.setYaw(to.getYaw());
        from.setPitch(to.getPitch());
        event.setTo(to);
        event.getPlayer().setVelocity(new Vector());
    }

    @SuppressWarnings("unchecked")
    void registerPaperJump() {
        try {
            Class<? extends org.bukkit.event.Event> type =
                    (Class<? extends org.bukkit.event.Event>)
                            Class.forName("com.destroystokyo.paper.event.player.PlayerJumpEvent");
            org.bukkit.Bukkit.getPluginManager()
                    .registerEvent(
                            type,
                            this,
                            EventPriority.HIGHEST,
                            (listener, event) -> {
                                onJump(event);
                            },
                            plugin);
        } catch (ClassNotFoundException ignored) {
            /* Spigot uses the shared movement lock. */
        }
    }

    public void onJump(org.bukkit.event.Event event) throws org.bukkit.event.EventException {
        Class<?> type = event.getClass();
        try {
            Player player = (Player) type.getMethod("getPlayer").invoke(event);
            Lock lock = active(player);
            if (lock == null) return;
            Location to = (Location) type.getMethod("getTo").invoke(event);
            Location from = lock.anchor.clone();
            from.setYaw(to.getYaw());
            from.setPitch(to.getPitch());
            type.getMethod("setFrom", Location.class).invoke(event, from);
            ((org.bukkit.event.Cancellable) event).setCancelled(true);
            player.setVelocity(new Vector());
        } catch (ReflectiveOperationException error) {
            throw new org.bukkit.event.EventException(error);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (!restoring.get() && active(event.getPlayer()) != null) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onVelocity(PlayerVelocityEvent event) {
        if (active(event.getPlayer()) != null) {
            event.setVelocity(new Vector());
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onKnockback(org.bukkit.event.entity.EntityKnockbackEvent event) {
        if (event.getEntity() instanceof Player player && active(player) != null)
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMount(EntityMountEvent event) {
        if (event.getEntity() instanceof Player player && active(player) != null)
            event.setCancelled(true);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        clear(event.getEntity().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        clear(event.getPlayer().getUniqueId());
    }

    public void disable() {
        for (UUID id : java.util.List.copyOf(locks.keySet())) clear(id);
    }
}
