package dev.vaileks.runeslegendaryv.weapon.season;

import dev.vaileks.runeslegendaryv.compat.ServerCompat;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Shared display settings for the static, plugin-animated ice models. */
final class StormModels {
    static final NamespacedKey MARKER = new NamespacedKey("legendaryweaponsvl", "gungnir_storm");

    private StormModels() {}

    static ItemDisplay spawn(SeasonItem item, Location at, String name) {
        var stack = new ItemStack(Material.PAPER);
        var meta = stack.getItemMeta();
        var key =
                NamespacedKey.fromString(
                        item.config().getString("storm.models." + name, "runeslegendary:" + name));
        ServerCompat.model(meta, key == null ? new NamespacedKey("runeslegendary", name) : key);
        stack.setItemMeta(meta);
        return at.getWorld()
                .spawn(
                        at.clone().setDirection(new org.bukkit.util.Vector(0, 0, 1)),
                        ItemDisplay.class,
                        display -> {
                            display.setItemStack(stack);
                            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                            display.setPersistent(false);
                            display.getPersistentDataContainer()
                                    .set(
                                            MARKER,
                                            org.bukkit.persistence.PersistentDataType.BYTE,
                                            (byte) 1);
                            display.setBrightness(new Display.Brightness(15, 15));
                            display.setShadowRadius(0);
                            display.setViewRange(1.5f);
                            display.setTeleportDuration(1);
                            display.setInterpolationDuration(2);
                            transform(display, new Quaternionf(), 0, 0);
                        });
    }

    static void transform(ItemDisplay display, Quaternionf rotation, float scale, float lift) {
        display.setInterpolationDelay(0);
        display.setTransformation(
                new Transformation(
                        new Vector3f(0, lift, 0),
                        rotation,
                        new Vector3f(scale),
                        new Quaternionf()));
    }

    static boolean loaded(Location at) {
        return at.getWorld().isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4);
    }
}
