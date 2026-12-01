package dev.vaileks.runeslegendaryv.weapon.season;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.*;
import java.util.function.IntSupplier;

/** Short Shadow Blade state, with full equipment concealment and plugin-scoped restoration. */
public final class NightShadow {
    private static final Map<UUID, NightShadow> ACTIVE = new HashMap<>();
    private final JavaPlugin plugin;
    private final Player owner;
    private final UUID world;
    private final IntSupplier clock;
    private final int until;
    private final Set<UUID> viewers = new HashSet<>();
    private boolean closed;

    NightShadow(JavaPlugin plugin, Player owner, int duration, IntSupplier clock) {
        this.plugin = plugin;
        this.owner = owner;
        this.world = owner.getWorld().getUID();
        this.clock = clock;
        until = clock.getAsInt() + duration;
        owner.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, duration, 2, true, false, true));
        owner.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, duration, 2, true, false, true));
        ACTIVE.put(owner.getUniqueId(), this);
        for (Player viewer : Bukkit.getOnlinePlayers()) hide(viewer);
    }

    private void hide(Player viewer) {
        if (viewer.equals(owner)) return;
        viewer.hideEntity(plugin, owner);
        viewers.add(viewer.getUniqueId());
    }

    public static void joined(Player viewer) {
        for (var state : ACTIVE.values()) if (!state.closed) state.hide(viewer);
    }

    /** Transfer concealment when another effect from the same plugin ends first. */
    public static boolean keepHidden(Player owner, Collection<UUID> viewers) {
        NightShadow state = ACTIVE.get(owner.getUniqueId());
        if (state == null || state.closed || state.clock.getAsInt() >= state.until) return false;
        state.viewers.addAll(viewers);
        for (UUID id : viewers) {
            Player viewer = Bukkit.getPlayer(id);
            if (viewer != null) state.hide(viewer);
        }
        return true;
    }

    boolean update() {
        if (closed || clock.getAsInt() >= until || !owner.isOnline() || owner.isDead()
                || !owner.getWorld().getUID().equals(world)) {
            close();
            return false;
        }
        for (Player viewer : Bukkit.getOnlinePlayers()) hide(viewer);
        return true;
    }

    void close() {
        if (closed) return;
        closed = true;
        ACTIVE.remove(owner.getUniqueId(), this);
        if (!anotherShadowActive())
            for (UUID id : viewers) {
                Player viewer = Bukkit.getPlayer(id);
                if (viewer != null) viewer.showEntity(plugin, owner);
            }
        viewers.clear();
    }

    private boolean anotherShadowActive() {
        return ((dev.vaileks.runeslegendaryv.RunesLegendaryV) plugin).gambleSword().shadowActive(owner);
    }
}
