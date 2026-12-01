package dev.vaileks.runeslegendaryv.weapon.season;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** A surface-following wave. No block changes, chunk loads or repeated damage per target. */
final class StormWave implements SeasonVisuals.Effect {
    private record Crest(Location at, ItemDisplay display, int born) {}

    private final SeasonWeapons module;
    private final Player owner;
    private final Vector direction;
    private final Set<UUID> struck;
    private final List<Crest> crests = new ArrayList<>();
    private Location front;
    private int age;
    private int steps;
    private boolean stopped;
    private boolean closed;

    StormWave(
            SeasonWeapons module,
            Player owner,
            Location impact,
            Vector direction,
            Set<UUID> struck) {
        this.module = module;
        this.owner = owner;
        this.struck = struck;
        this.direction = direction.clone().setY(0);
        if (this.direction.lengthSquared() < .001)
            this.direction.copy(owner.getLocation().getDirection()).setY(0);
        if (this.direction.lengthSquared() < .001) this.direction.setZ(1);
        this.direction.normalize();
        front = ground(impact, 6);
        stopped = front == null;
    }

    private Location ground(Location point, double depth) {
        var start = point.clone().add(0, 1.2, 0);
        if (!StormModels.loaded(start)) return null;
        var hit =
                start.getWorld()
                        .rayTraceBlocks(
                                start, new Vector(0, -1, 0), depth, FluidCollisionMode.NEVER, true);
        if (hit == null || hit.getHitBlockFace() != org.bukkit.block.BlockFace.UP) return null;
        var at = hit.getHitPosition().toLocation(start.getWorld()).add(0, .02, 0);
        if (!at.getBlock().isPassable() || !at.clone().add(0, 1, 0).getBlock().isPassable())
            return null;
        return at;
    }

    @Override
    public boolean update() {
        if (closed) return false;
        if (!owner.isOnline()
                || owner.isDead()
                || owner.getGameMode() == org.bukkit.GameMode.SPECTATOR
                || front != null
                        && (owner.getWorld() != front.getWorld() || !StormModels.loaded(front))) {
            close();
            return false;
        }
        age++;
        int interval = module.spear.integer("storm.wave-interval-ticks", 2, 1, 10);
        int maximum = module.spear.integer("storm.wave-steps", 8, 1, 16);
        if (!stopped && (age - 1) % interval == 0 && steps < maximum) advance();
        int lifetime = module.spear.integer("storm.crest-lifetime-ticks", 32, 10, 80);
        for (var iterator = crests.iterator(); iterator.hasNext(); ) {
            Crest crest = iterator.next();
            int elapsed = age - crest.born();
            if (elapsed >= lifetime
                    || !crest.display().isValid()
                    || !StormModels.loaded(crest.at())) {
                crest.display().remove();
                iterator.remove();
                continue;
            }
            float growth = Math.min(1, (elapsed + 1) / 4f) * Math.min(1, (lifetime - elapsed) / 7f);
            float scale = (float) module.spear.number("storm.crest-scale", 1.1, .3, 2) * growth;
            float yaw = (float) Math.atan2(-direction.getX(), -direction.getZ());
            StormModels.transform(
                    crest.display(), new Quaternionf().rotateY(yaw), scale, scale * .5f);
            if (age % 5 == 0) slow(crest.at());
            if (elapsed == lifetime - 6)
                crest.at()
                        .getWorld()
                        .spawnParticle(
                                Particle.SNOWFLAKE,
                                crest.at().clone().add(0, .8, 0),
                                12,
                                .6,
                                .6,
                                .6,
                                .05);
        }
        if ((stopped || steps >= maximum) && crests.isEmpty()) {
            close();
            return false;
        }
        return true;
    }

    private void advance() {
        if (steps > 0) {
            double spacing = module.spear.number("storm.wave-spacing", 1.25, .5, 2);
            Location next = front.clone().add(direction.clone().multiply(spacing));
            if (!StormModels.loaded(next)
                    || front.getWorld()
                                    .rayTraceBlocks(
                                            front.clone().add(0, .65, 0),
                                            direction,
                                            spacing,
                                            FluidCollisionMode.NEVER,
                                            true)
                            != null) {
                stopped = true;
                return;
            }
            next = ground(next, 2.5);
            if (next == null || Math.abs(next.getY() - front.getY()) > 1.1) {
                stopped = true;
                return;
            }
            front = next;
        }
        crests.add(
                new Crest(front.clone(), StormModels.spawn(module.spear, front, "ice_crest"), age));
        steps++;
        front.getWorld().playSound(front, Sound.BLOCK_GLASS_BREAK, .65f, .6f + steps * .07f);
        front.getWorld().spawnParticle(Particle.SNOWFLAKE, front, 14, .5, .2, .5, .05);
        double radius = module.spear.number("storm.wave-radius", 1.7, .5, 3);
        for (var entity : front.getWorld().getNearbyEntities(front, radius, 2, radius)) {
            if (!(entity instanceof LivingEntity target)
                    || !module.enemy(owner, target)
                    || struck.contains(target.getUniqueId())
                    || struck.size() >= module.spear.integer("charged.max-targets", 8, 1, 20)
                    || !visible(front, target)) continue;
            struck.add(target.getUniqueId());
            double damage =
                    module.spear.number("charged.damage", 18, 0, 50)
                            * module.spear.number("storm.wave-damage-multiplier", .4, 0, 1);
            if (module.hit(owner, target, damage, 0))
                target.setVelocity(
                        direction
                                .clone()
                                .multiply(.25)
                                .setY(module.spear.number("storm.wave-lift", .35, 0, .6)));
        }
    }

    private void slow(Location at) {
        double radius = module.spear.number("storm.wave-radius", 1.7, .5, 3);
        for (var entity : at.getWorld().getNearbyEntities(at, radius, 1.5, radius)) {
            if (entity instanceof LivingEntity target
                    && module.enemy(owner, target)
                    && visible(at, target)
                    && module.affect(owner, target, 0))
                target.addPotionEffect(
                        new PotionEffect(
                                PotionEffectType.SLOWNESS,
                                12,
                                module.spear.integer("storm.slow-amplifier", 1, 0, 3),
                                true,
                                true,
                                true));
        }
    }

    private boolean visible(Location at, LivingEntity target) {
        var from = at.clone().add(0, .3, 0);
        var delta = target.getEyeLocation().toVector().subtract(from.toVector());
        double length = delta.length();
        return length < .01
                || from.getWorld()
                                .rayTraceBlocks(
                                        from,
                                        delta.normalize(),
                                        length,
                                        FluidCollisionMode.NEVER,
                                        true)
                        == null;
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        for (var crest : crests) crest.display().remove();
        crests.clear();
    }
}
