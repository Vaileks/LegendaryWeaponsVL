package dev.vaileks.runeslegendaryv.weapon.season;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

final class SeasonVisuals {
    interface Effect {
        boolean update();

        void close();
    }

    private static final Particle.DustOptions SHADOW =
            new Particle.DustOptions(Color.fromRGB(70, 20, 110), 1.3f);

    private SeasonVisuals() {}

    static void charge(Player player, int count) {
        Location at =
                player.getEyeLocation().add(player.getEyeLocation().getDirection().multiply(.6));
        at.getWorld().spawnParticle(Particle.SNOWFLAKE, at, count, .3, .3, .3, .02);
        if (count > 0) at.getWorld().spawnParticle(Particle.END_ROD, at, 1, .1, .1, .1, .01);
    }

    static Effect darkRing(Location at, double radius, int particles) {
        Location center = at.clone().add(0, .15, 0);
        return new Effect() {
            int age;

            public boolean update() {
                if (++age > 20
                        || !center.getWorld()
                                .isChunkLoaded(center.getBlockX() >> 4, center.getBlockZ() >> 4))
                    return false;
                double r = radius * age / 20.;
                for (int i = 0; i < particles; i++) {
                    double angle = Math.PI * 2 * i / Math.max(1, particles);
                    Location point =
                            center.clone()
                                    .add(
                                            Math.cos(angle) * r,
                                            Math.sin(angle * 3 + age * .2) * .18,
                                            Math.sin(angle) * r);
                    point.getWorld().spawnParticle(Particle.DUST, point, 1, 0, 0, 0, 0, SHADOW);
                    if (i % 5 == 0)
                        point.getWorld().spawnParticle(Particle.SMOKE, point, 1, 0, .1, 0, .01);
                }
                return true;
            }

            public void close() {}
        };
    }

    static void impact(Location at, double radius) {
        at.getWorld().playSound(at, Sound.BLOCK_GLASS_BREAK, 1, .7f);
        at.getWorld().spawnParticle(Particle.SNOWFLAKE, at, 50, radius * .4, .8, radius * .4, .08);
        at.getWorld()
                .spawnParticle(
                        Particle.BLOCK, at, 30, .5, .5, .5, Material.BLUE_ICE.createBlockData());
    }

    static Effect fullFreeze(Player target, int duration, java.util.function.IntSupplier clock) {
        var ice = new FrozenShell(target);
        Location anchor = target.getLocation().clone();
        ice.play(anchor);
        int until = clock.getAsInt() + duration;
        return new Effect() {
            boolean closed;

            public boolean update() {
                if (closed) return false;
                if (clock.getAsInt() >= until
                        || !target.isOnline()
                        || target.isDead()
                        || target.getWorld() != anchor.getWorld()
                        || target.getLocation().distanceSquared(anchor) > 16) {
                    close();
                    return false;
                }
                return true;
            }

            public void close() {
                if (closed) return;
                closed = true;
                ice.clear();
            }
        };
    }

    static Effect freeze(LivingEntity target, int duration, int amount) {
        Location anchor = target.getLocation().clone();
        List<BlockDisplay> shards = new ArrayList<>();
        for (int i = 0; i < amount; i++) {
            double angle = Math.PI * 2 * i / Math.max(1, amount);
            Location at = anchor.clone().add(Math.cos(angle) * .55, .05, Math.sin(angle) * .55);
            BlockDisplay shard =
                    anchor.getWorld()
                            .spawn(
                                    at,
                                    BlockDisplay.class,
                                    display -> {
                                        display.setBlock(Material.BLUE_ICE.createBlockData());
                                        display.setPersistent(false);
                                        display.setBrightness(new Display.Brightness(12, 15));
                                        display.setShadowRadius(0);
                                        display.setViewRange(1);
                                        display.setInterpolationDuration(2);
                                    });
            shards.add(shard);
        }
        return new Effect() {
            int age;
            boolean closed;

            public boolean update() {
                if (closed) return false;
                if (target.isDead()
                        || !target.isValid()
                        || target.getWorld() != anchor.getWorld()
                        || target.getLocation().distanceSquared(anchor) > 16
                        || ++age > duration) {
                    close();
                    return false;
                }
                float growth =
                        Math.min(1, age / 5f) * Math.min(1, Math.max(0, duration - age) / 8f);
                for (int i = 0; i < shards.size(); i++) {
                    BlockDisplay shard = shards.get(i);
                    if (!shard.isValid()) continue;
                    float height = (i % 2 == 0 ? 1.5f : .9f) * growth;
                    shard.setInterpolationDelay(0);
                    shard.setTransformation(
                            new Transformation(
                                    new Vector3f(-.12f, 0, -.12f),
                                    new Quaternionf().rotateZ((i % 2 == 0 ? .18f : -.18f)),
                                    new Vector3f(.25f * growth, height, .25f * growth),
                                    new Quaternionf()));
                }
                if (age % 4 == 0)
                    anchor.getWorld()
                            .spawnParticle(
                                    Particle.SNOWFLAKE,
                                    anchor.clone().add(0, .8, 0),
                                    5,
                                    .6,
                                    .8,
                                    .6,
                                    .01);
                return true;
            }

            public void close() {
                if (closed) return;
                closed = true;
                shards.forEach(BlockDisplay::remove);
            }
        };
    }
}
