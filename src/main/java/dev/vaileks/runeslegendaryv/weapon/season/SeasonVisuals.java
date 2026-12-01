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

    private SeasonVisuals() {}

    static void charge(Player player, int count) {
        Location at =
                player.getEyeLocation().add(player.getEyeLocation().getDirection().multiply(.6));
        at.getWorld().spawnParticle(Particle.SNOWFLAKE, at, count, .3, .3, .3, .02);
        if (count > 0) at.getWorld().spawnParticle(Particle.END_ROD, at, 1, .1, .1, .1, .01);
    }

    static final org.bukkit.NamespacedKey BAT = new org.bukkit.NamespacedKey("legendaryweaponsvl", "night_visual_bat");

    static boolean cosmetic(org.bukkit.entity.Entity entity) {
        return entity != null && entity.getPersistentDataContainer().has(BAT);
    }

    static Effect bats(org.bukkit.plugin.java.JavaPlugin plugin, Player owner, int count, int duration) {
        var world = owner.getWorld();
        var bats = new ArrayList<org.bukkit.entity.Bat>();
        try {
            for (int i = 0; i < count; i++) {
                double angle = Math.PI * 2 * i / Math.max(1, count);
                Location start = owner.getEyeLocation().add(Math.cos(angle) * .7, .2, Math.sin(angle) * .7);
                var bat = world.spawn(start, org.bukkit.entity.Bat.class, entity -> {
                    entity.setPersistent(false);
                    entity.setInvulnerable(true);
                    entity.setSilent(true);
                    entity.setCollidable(false);
                    entity.setGravity(false);
                    entity.setAI(false);
                    entity.setAwake(true);
                    entity.setCanPickupItems(false);
                    entity.setLootTable(null);
                    entity.getPersistentDataContainer().set(BAT,
                            org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);
                });
                if (bat.isValid()) bats.add(bat);
            }
        } catch (RuntimeException error) {
            bats.forEach(org.bukkit.entity.Entity::remove);
            throw error;
        }
        return new Effect() {
            int age;
            boolean closed;
            public boolean update() {
                if (closed || ++age > duration || !owner.isOnline() || owner.isDead()
                        || owner.getWorld() != world) { close(); return false; }
                double progress = age / (double) duration;
                for (int i = 0; i < bats.size(); i++) {
                    var bat = bats.get(i);
                    if (!bat.isValid()) continue;
                    double angle = Math.PI * 2 * i / Math.max(1, bats.size()) + age * .22;
                    double radius = .7 + progress * 1.7;
                    Location at = owner.getEyeLocation().add(Math.cos(angle) * radius,
                            progress * 1.2 + Math.sin(angle * 2) * .2, Math.sin(angle) * radius);
                    if (!world.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)
                            || !bat.teleport(at)) { close(); return false; }
                }
                return true;
            }
            public void close() {
                if (closed) return;
                closed = true;
                bats.forEach(org.bukkit.entity.Entity::remove);
                bats.clear();
            }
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
