package dev.vaileks.runeslegendaryv.weapon.season;

import dev.vaileks.runeslegendaryv.compat.ServerCompat;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Swept outbound collision followed by a harmless flight back to the owner. */
final class GungnirFlight {
    private final SeasonWeapons module;
    private final Player owner;
    private final GungnirItems.Lease lease;
    private boolean returning;
    private final List<ItemDisplay> shards = new ArrayList<>();
    private final boolean charged;
    private final ItemDisplay display;
    private final double speed;
    private final double range;
    private final double turn;
    private final double damage;
    private final int freeze;
    private Location position;
    private Vector direction;
    private Player target;
    private double distance;
    private int age;
    private boolean closed;

    GungnirFlight(SeasonWeapons module, Player owner, boolean charged) {
        this(module, owner, charged, null);
    }

    GungnirFlight(SeasonWeapons module, Player owner, boolean charged, GungnirItems.Lease lease) {
        this.lease = lease;
        this.module = module;
        this.owner = owner;
        this.charged = charged;
        SeasonItem item = module.spear;
        String prefix = charged ? "charged." : "homing.";
        speed = item.number(prefix + "speed", charged ? 3.2 : 1.8, .2, 8);
        range = item.number(prefix + "range", charged ? 64 : 48, 4, 96);
        turn = Math.toRadians(item.number("homing.turn-degrees-per-tick", 6, 0, 15));
        damage = item.number(prefix + "damage", charged ? 18 : 14, 0, 50);
        freeze = item.integer(prefix + "freeze-ticks", charged ? 60 : 40, 0, 100);
        position = owner.getEyeLocation().clone();
        direction = position.getDirection().normalize();
        if (!charged) target = findTarget(module, owner);
        ItemStack model = new ItemStack(org.bukkit.Material.PAPER);
        var meta = model.getItemMeta();
        ServerCompat.model(
                meta,
                NamespacedKey.fromString(
                        item.config()
                                .getString(
                                        "flight-model",
                                        "bloodlegendary:tools/gungnir_shot/default/gungnir_shot")));
        model.setItemMeta(meta);
        display =
                position.getWorld()
                        .spawn(
                                position.clone().setDirection(new Vector(0, 0, 1)),
                                ItemDisplay.class,
                                entity -> {
                                    entity.setItemStack(model);
                                    entity.setItemDisplayTransform(
                                            ItemDisplay.ItemDisplayTransform.NONE);
                                    entity.setPersistent(false);
                                    entity.setBrightness(new Display.Brightness(15, 15));
                                    entity.setShadowRadius(0);
                                    entity.setViewRange(1.5f);
                                    entity.setInterpolationDuration(1);
                                    entity.setTeleportDuration(1);
                                });
        if (charged && item.config().getBoolean("storm.enabled", true)) {
            try {
                for (int i = 0; i < item.integer("storm.flight-shards", 3, 0, 8); i++)
                    shards.add(StormModels.spawn(item, position, "ice_shard"));
            } catch (RuntimeException error) {
                close();
                throw error;
            }
        }
        rotate();
        owner.getWorld().playSound(position, Sound.ITEM_TRIDENT_THROW, 1, charged ? .65f : 1.2f);
    }

    static Player findTarget(SeasonWeapons module, Player owner) {
        double radius = module.spear.number("homing.target-range", 32, 4, 64);
        double cone =
                Math.cos(Math.toRadians(module.spear.number("homing.target-angle", 35, 1, 70)));
        Location eye = owner.getEyeLocation();
        Vector forward = eye.getDirection();
        return owner.getWorld().getNearbyEntities(eye, radius, radius, radius).stream()
                .filter(Player.class::isInstance)
                .map(Player.class::cast)
                .filter(entity -> module.enemy(owner, entity))
                .filter(entity -> entity.getEyeLocation().distanceSquared(eye) <= radius * radius)
                .filter(owner::hasLineOfSight)
                .filter(
                        entity -> {
                            Vector delta =
                                    entity.getEyeLocation().toVector().subtract(eye.toVector());
                            return delta.lengthSquared() > .01
                                    && delta.normalize().dot(forward) >= cone;
                        })
                .min(
                        Comparator.comparingDouble(
                                entity -> {
                                    Vector delta =
                                            entity.getEyeLocation()
                                                    .toVector()
                                                    .subtract(eye.toVector());
                                    return (1 - delta.clone().normalize().dot(forward)) * 100
                                            + delta.length();
                                }))
                .orElse(null);
    }

    static Vector steer(Vector direction, Vector desired, double maxAngle) {
        Vector start = direction.clone().normalize(), end = desired.clone().normalize();
        double angle = Math.acos(Math.max(-1, Math.min(1, start.dot(end))));
        if (angle <= maxAngle || angle < .00001) return end;
        Vector axis = start.clone().crossProduct(end);
        if (axis.lengthSquared() < .000001) axis = start.clone().crossProduct(new Vector(0, 1, 0));
        if (axis.lengthSquared() < .000001) axis = new Vector(1, 0, 0);
        return start.rotateAroundAxis(axis.normalize(), maxAngle).normalize();
    }

    boolean update() {
        if (closed
                || !display.isValid()
                || !owner.isOnline()
                || owner.isDead()
                || owner.getGameMode() == org.bukkit.GameMode.SPECTATOR
                || owner.getWorld() != position.getWorld()
                || ++age > 160
                || !loaded(position)) {
            close();
            return false;
        }
        if (returning) return returnStep();
        if (target != null && (!module.enemy(owner, target) || !loaded(target.getLocation())))
            target = null;
        if (target != null) {
            Vector desired = target.getEyeLocation().toVector().subtract(position.toVector());
            if (desired.lengthSquared() > .01) direction = steer(direction, desired, turn);
        }
        double step = Math.min(speed, range - distance);
        Location next = position.clone().add(direction.clone().multiply(step));
        if (!loaded(next)) {
            close();
            return false;
        }
        var hit =
                position.getWorld()
                        .rayTrace(
                                position,
                                direction,
                                step,
                                FluidCollisionMode.NEVER,
                                true,
                                .3,
                                entity -> module.enemy(owner, entity));
        if (hit != null) {
            Location impact = hit.getHitPosition().toLocation(position.getWorld());
            if (charged)
                burst(
                        impact.clone().subtract(direction.clone().multiply(.08)),
                        hit.getHitEntity() instanceof LivingEntity living ? living : null);
            else if (hit.getHitEntity() instanceof LivingEntity living)
                module.hit(owner, living, damage, freeze);
            SeasonVisuals.impact(
                    impact, charged ? module.spear.number("charged.radius", 4, 1, 8) : 1);
            position = impact;
            return beginReturn();
        }
        position = next;
        distance += step;
        display.teleport(position.clone().setDirection(new Vector(0, 0, 1)));
        rotate();
        position.getWorld()
                .spawnParticle(
                        Particle.SNOWFLAKE,
                        position,
                        module.spear.integer("visuals.particle-count", 12, 0, 80),
                        .12,
                        .12,
                        .12,
                        .01);
        if (distance >= range) {
            if (charged) burst(position, null);
            SeasonVisuals.impact(position, 1);
            return beginReturn();
        }
        return true;
    }

    private boolean beginReturn() {
        if (lease == null) {
            close();
            return false;
        }
        returning = true;
        target = null;
        display.teleport(position.clone().setDirection(new Vector(0, 0, 1)));
        return true;
    }

    private boolean returnStep() {
        Vector delta = owner.getEyeLocation().toVector().subtract(position.toVector());
        double step = module.spear.number("return.speed", 2.8, .5, 8);
        if (delta.lengthSquared() <= step * step) {
            close();
            owner.getWorld().playSound(owner.getLocation(), Sound.ITEM_TRIDENT_RETURN, .8f, 1.2f);
            return false;
        }
        direction = delta.normalize();
        position.add(direction.clone().multiply(step));
        if (!loaded(position)) {
            close();
            return false;
        }
        display.teleport(position.clone().setDirection(new Vector(0, 0, 1)));
        rotate();
        return true;
    }

    private static boolean loaded(Location location) {
        return location.getWorld()
                .isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4);
    }

    private void rotate() {
        var rotation =
                new Quaternionf()
                        .rotationTo(
                                new Vector3f(0, 1, 0),
                                new Vector3f(
                                        (float) direction.getX(),
                                        (float) direction.getY(),
                                        (float) direction.getZ()));
        float size =
                (float)
                        module.spear.number(
                                charged && module.spear.config().getBoolean("storm.enabled", true)
                                        ? "storm.flight-scale"
                                        : "visuals.flight-scale",
                                charged && module.spear.config().getBoolean("storm.enabled", true)
                                        ? 1.65
                                        : 1.25,
                                .25,
                                3);
        display.setInterpolationDelay(0);
        display.setTransformation(
                new Transformation(
                        new Vector3f(), rotation, new Vector3f(size), new Quaternionf()));
        Vector side = direction.clone().crossProduct(new Vector(0, 1, 0));
        if (side.lengthSquared() < .001) side = new Vector(1, 0, 0);
        side.normalize();
        Vector up = side.clone().crossProduct(direction).normalize();
        for (int i = 0; i < shards.size(); i++) {
            double angle = age * .5 + i * Math.PI * 2 / shards.size();
            Location at =
                    position.clone()
                            .subtract(direction.clone().multiply(.9))
                            .add(side.clone().multiply(Math.cos(angle) * .3))
                            .add(up.clone().multiply(Math.sin(angle) * .3));
            if (loaded(at)) shards.get(i).teleport(at.setDirection(new Vector(0, 0, 1)));
            StormModels.transform(
                    shards.get(i),
                    new Quaternionf(rotation),
                    (float) module.spear.number("storm.shard-scale", .35, .1, 1),
                    0);
        }
    }

    private void burst(Location impact, LivingEntity direct) {
        double radius = module.spear.number("charged.radius", 4, 1, 8);
        double edge = module.spear.number("charged.edge-damage-multiplier", .5, .1, 1);
        int maximum = module.spear.integer("charged.max-targets", 8, 1, 20);
        int hit = 0;
        Set<UUID> struck = new HashSet<>();
        if (direct != null && module.enemy(owner, direct)) {
            struck.add(direct.getUniqueId());
            module.hit(owner, direct, damage, freeze);
            ++hit;
        }
        var targets =
                impact.getWorld().getNearbyEntities(impact, radius, radius, radius).stream()
                        .filter(entity -> entity != direct && module.enemy(owner, entity))
                        .map(entity -> (LivingEntity) entity)
                        .filter(
                                entity ->
                                        entity.getLocation().distanceSquared(impact)
                                                <= radius * radius)
                        .sorted(
                                Comparator.comparingDouble(
                                        entity -> entity.getLocation().distanceSquared(impact)))
                        .toList();
        for (LivingEntity living : targets) {
            if (hit >= maximum) break;
            Vector delta = living.getEyeLocation().toVector().subtract(impact.toVector());
            double length = delta.length();
            if (length > .01
                    && impact.getWorld()
                                    .rayTraceBlocks(
                                            impact,
                                            delta.normalize(),
                                            length,
                                            FluidCollisionMode.NEVER,
                                            true)
                            != null) continue;
            double falloff =
                    1 - (1 - edge) * Math.min(1, living.getLocation().distance(impact) / radius);
            struck.add(living.getUniqueId());
            module.hit(owner, living, damage * falloff, Math.max(0, (int) (freeze * falloff)));
            if (++hit >= maximum) break;
        }
        if (module.spear.config().getBoolean("storm.enabled", true))
            module.effects.add(new StormWave(module, owner, impact, direction, struck));
    }

    void close() {
        if (closed) return;
        closed = true;
        display.remove();
        shards.forEach(ItemDisplay::remove);
        if (lease != null) lease.finish();
    }
}
