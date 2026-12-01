package dev.vaileks.runeslegendaryv.weapon.season;

import dev.vaileks.runeslegendaryv.support.DamageGuard;

import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;

import java.util.UUID;

/** Observe native damage without converting the spear's damage into pure damage. */
final class SeasonDamage implements Listener {
    private static final class Attempt {
        final UUID target;
        boolean accepted;

        Attempt(UUID target) {
            this.target = target;
        }
    }

    private final ThreadLocal<Attempt> current = new ThreadLocal<>();

    boolean apply(LivingEntity target, Player owner, double amount) {
        Attempt previous = current.get(), attempt = new Attempt(target.getUniqueId());
        current.set(attempt);
        try {
            target.damage(amount, owner);
            return attempt.accepted;
        } finally {
            if (previous == null) current.remove();
            else current.set(previous);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void observe(EntityDamageEvent event) {
        Attempt attempt = current.get();
        if (attempt != null && attempt.target.equals(event.getEntity().getUniqueId()))
            attempt.accepted =
                    !event.isCancelled()
                            && event.getFinalDamage() > 0
                            && !DamageGuard.wasProtected(event);
    }
}
