package dev.vaileks.runeslegendaryv.weapon.season;

import dev.vaileks.runeslegendaryv.compat.ServerCompat;

import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** A readable windup that follows the aim and removes only its own speed modifier. */
final class StormCharge implements AutoCloseable {
    static final NamespacedKey SLOW =
            new NamespacedKey("legendaryweaponsvl", "gungnir_charge_slow");
    private final Player player;
    private final SeasonItem item;
    private final List<ItemDisplay> displays = new ArrayList<>();
    private final int duration;
    private final int rings;
    private int age;
    private boolean closed;

    StormCharge(Player player, SeasonItem item, int duration) {
        this.player = player;
        this.item = item;
        this.duration = duration;
        rings = item.integer("storm.charge-rings", 2, 0, 4);
        try {
            for (int i = 0; i < rings; i++)
                displays.add(StormModels.spawn(item, player.getEyeLocation(), "storm_ring"));
            for (int i = 0; i < item.integer("storm.charge-shards", 4, 0, 8); i++)
                displays.add(StormModels.spawn(item, player.getEyeLocation(), "ice_shard"));
            var speed =
                    player.getAttribute(
                            dev.vaileks.runeslegendaryv.compat.Attributes.MOVEMENT_SPEED);
            if (speed != null) {
                for (var modifier : java.util.List.copyOf(speed.getModifiers()))
                    if (modifier.getKey().equals(SLOW)) speed.removeModifier(modifier);
                ServerCompat.addTransientModifier(
                        speed,
                        new AttributeModifier(
                                SLOW,
                                -item.number("storm.charge-slowdown", .3, 0, .8),
                                AttributeModifier.Operation.MULTIPLY_SCALAR_1,
                                org.bukkit.inventory.EquipmentSlotGroup.ANY));
            }
        } catch (RuntimeException error) {
            close();
            throw error;
        }
    }

    void update() {
        if (closed) return;
        float progress = Math.min(1, ++age / (float) duration);
        var eye = player.getEyeLocation();
        Vector forward = eye.getDirection().normalize();
        Vector side = forward.clone().crossProduct(new Vector(0, 1, 0));
        if (side.lengthSquared() < .001) side = new Vector(1, 0, 0);
        side.normalize();
        Vector up = side.clone().crossProduct(forward).normalize();
        var aim =
                new Quaternionf()
                        .rotationTo(
                                new Vector3f(0, 1, 0),
                                new Vector3f(
                                        (float) forward.getX(),
                                        (float) forward.getY(),
                                        (float) forward.getZ()));
        for (int i = 0; i < displays.size(); i++) {
            var display = displays.get(i);
            if (!display.isValid()) continue;
            var at = eye.clone().add(forward.clone().multiply(1.1 + (i % 2) * .55));
            float size;
            Quaternionf rotation;
            if (i < rings) {
                size =
                        (.6f + .3f * progress)
                                * (i == 0 ? 1 : .7f)
                                * (float) item.number("storm.ring-scale", 1, .25, 2);
                rotation = new Quaternionf(aim).rotateY(age * (i == 0 ? .24f : -.32f));
            } else {
                double angle =
                        age * .32
                                + (i - rings) * Math.PI * 2 / Math.max(1, displays.size() - rings);
                double radius = .85 - .4 * progress;
                at.add(side.clone().multiply(Math.cos(angle) * radius))
                        .add(up.clone().multiply(Math.sin(angle) * radius));
                size =
                        (.18f + .1f * progress)
                                * (float) item.number("storm.shard-scale", .35, .1, 1)
                                / .35f;
                rotation = new Quaternionf(aim).rotateY((float) angle);
            }
            if (StormModels.loaded(at)) display.teleport(at.setDirection(new Vector(0, 0, 1)));
            StormModels.transform(display, rotation, size, 0);
        }
        SeasonVisuals.charge(player, item.integer("visuals.particle-count", 12, 0, 80));
        if (age % 5 == 1)
            player.getWorld()
                    .playSound(
                            eye, Sound.BLOCK_AMETHYST_BLOCK_RESONATE, .7f, .6f + progress * 1.2f);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        displays.forEach(ItemDisplay::remove);
        var speed =
                player.getAttribute(dev.vaileks.runeslegendaryv.compat.Attributes.MOVEMENT_SPEED);
        if (speed != null)
            for (var modifier : java.util.List.copyOf(speed.getModifiers()))
                if (modifier.getKey().equals(SLOW)) speed.removeModifier(modifier);
    }
}
