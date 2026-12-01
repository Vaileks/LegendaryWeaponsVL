package dev.vaileks.runeslegendaryv.weapon.season;

import dev.vaileks.runeslegendaryv.compat.ServerCompat;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** A private, world-aligned veil; camera turns do not depend on a server rotation packet. */
final class BlindVeil implements SeasonVisuals.Effect {
    static final NamespacedKey MARKER = new NamespacedKey("legendaryweaponsvl", "night_blind_veil");
    private static final NamespacedKey DEFAULT_MODEL =
            NamespacedKey.fromString("bloodlegendary:blind_veil");
    private static final List<Vector3f> NORMALS =
            List.of(
                    new Vector3f(1, 0, 0), new Vector3f(-1, 0, 0),
                    new Vector3f(0, 1, 0), new Vector3f(0, -1, 0),
                    new Vector3f(0, 0, 1), new Vector3f(0, 0, -1));
    private final JavaPlugin plugin;
    private final Player viewer;
    private final UUID world;
    private final double distance;
    private final List<ItemDisplay> panels = new ArrayList<>();
    private int remaining;
    private int age;
    private float growth;
    private boolean closed;

    BlindVeil(JavaPlugin plugin, Player viewer, SeasonItem blade, int duration) {
        this.plugin = plugin;
        this.viewer = viewer;
        world = viewer.getWorld().getUID();
        distance = blade.number("visuals.blind-veil.distance", 1.25, .8, 2);
        refresh(duration);
        NamespacedKey model =
                NamespacedKey.fromString(
                        blade.config()
                                .getString("visuals.blind-veil.model", DEFAULT_MODEL.toString()));
        ItemStack item = new ItemStack(Material.PAPER);
        var meta = item.getItemMeta();
        ServerCompat.model(meta, model == null ? DEFAULT_MODEL : model);
        item.setItemMeta(meta);
        try {
            for (int i = 0; i < NORMALS.size(); i++) {
                final int face = i;
                ItemDisplay panel =
                        viewer.getWorld()
                                .spawn(
                                        position(face),
                                        ItemDisplay.class,
                                        display -> {
                                            display.setVisibleByDefault(false);
                                            display.setPersistent(false);
                                            display.setInvulnerable(true);
                                            display.setItemStack(item);
                                            display.setItemDisplayTransform(
                                                    ItemDisplay.ItemDisplayTransform.NONE);
                                            display.setBillboard(Display.Billboard.FIXED);
                                            display.setBrightness(new Display.Brightness(15, 15));
                                            display.setShadowRadius(0);
                                            display.setViewRange(.2f);
                                            display.setTeleportDuration(0);
                                            display.setInterpolationDuration(1);
                                            display.getPersistentDataContainer()
                                                    .set(
                                                            MARKER,
                                                            PersistentDataType.STRING,
                                                            viewer.getUniqueId().toString());
                                            display.setTransformation(transform(face, 0));
                                        });
                panels.add(panel);
                viewer.showEntity(plugin, panel);
            }
        } catch (RuntimeException error) {
            close();
            throw error;
        }
    }

    void refresh(int duration) {
        remaining = Math.max(remaining, Math.max(1, Math.min(200, duration)));
    }

    private Location position(int face) {
        Vector3f normal = NORMALS.get(face);
        return viewer.getEyeLocation()
                .add(normal.x * distance, normal.y * distance, normal.z * distance)
                .setDirection(new org.bukkit.util.Vector(0, 0, 1));
    }

    private Transformation transform(int face, float growth) {
        float side = (float) (distance * 2.02) * growth;
        return new Transformation(
                new Vector3f(),
                new Quaternionf().rotationTo(new Vector3f(0, 0, 1), NORMALS.get(face)),
                new Vector3f(side, side, 1),
                new Quaternionf());
    }

    public boolean update() {
        if (closed) return false;
        var blindness = viewer.getPotionEffect(PotionEffectType.BLINDNESS);
        if (!viewer.isOnline()
                || !viewer.isValid()
                || viewer.isDead()
                || viewer.getGameMode() == org.bukkit.GameMode.CREATIVE
                || viewer.getGameMode() == org.bukkit.GameMode.SPECTATOR
                || !viewer.getWorld().getUID().equals(world)
                || blindness == null
                || blindness.getDuration() == 0
                || remaining <= 0
                || panels.stream().anyMatch(panel -> !panel.isValid())) {
            close();
            return false;
        }
        if (blindness.getDuration() >= 0) remaining = Math.min(remaining, blindness.getDuration());
        float blend = Math.min(1f, Math.min(++age / 6f, remaining / 8f));
        float desiredGrowth = blend * blend * (3 - 2 * blend);
        growth += Math.max(-.2f, Math.min(.2f, desiredGrowth - growth));
        for (int i = 0; i < panels.size(); i++) {
            ItemDisplay panel = panels.get(i);
            if (!panel.teleport(position(i))) {
                close();
                return false;
            }
            panel.setInterpolationDelay(0);
            panel.setTransformation(transform(i, growth));
        }
        remaining--;
        return true;
    }

    public void close() {
        if (closed) return;
        closed = true;
        for (ItemDisplay panel : panels) {
            if (plugin.isEnabled()) viewer.hideEntity(plugin, panel);
            panel.remove();
        }
        panels.clear();
    }
}
