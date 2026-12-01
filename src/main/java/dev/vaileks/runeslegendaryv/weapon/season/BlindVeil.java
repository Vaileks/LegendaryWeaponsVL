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
            NamespacedKey.fromString("runeslegendary:night_blackout");
    private static final List<Vector3f> NORMALS =
            List.of(
                    new Vector3f(1, 0, 0), new Vector3f(-1, 0, 0),
                    new Vector3f(0, 1, 0), new Vector3f(0, -1, 0),
                    new Vector3f(0, 0, 1), new Vector3f(0, 0, -1));
    private final JavaPlugin plugin;
    private final Player viewer;
    private final UUID world;
    private final double distance;
    private final boolean screenOverlay;
    private final List<ItemDisplay> panels = new ArrayList<>();
    private final EyeOverlay eye;
    private final int closingTicks;
    private final int openingTicks;
    private boolean darknessApplied;
    private final int faceParticleCount;
    private int age;
    private int frame;
    private int startFrame;
    private boolean titleShown;
    private int remaining;
    private boolean closed;

    BlindVeil(JavaPlugin plugin, Player viewer, SeasonItem blade, int duration) {
        this.plugin = plugin;
        this.viewer = viewer;
        world = viewer.getWorld().getUID();
        distance = blade.number("visuals.blind-veil.distance", 1.25, .8, 2);
        screenOverlay = blade.config().getBoolean("visuals.blind-veil.screen-overlay", true);
        eye = new EyeOverlay(viewer);
        closingTicks = blade.integer("visuals.blind-veil.close-ticks", 12, 0, 40);
        openingTicks = blade.integer("visuals.blind-veil.open-ticks", 16, 0, 40);
        faceParticleCount = blade.integer("visuals.blind-veil.face-particle-count", 4, 0, 16);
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
                                            display.setInterpolationDuration(0);
                                            display.getPersistentDataContainer()
                                                    .set(
                                                            MARKER,
                                                            PersistentDataType.STRING,
                                                            viewer.getUniqueId().toString());
                                            display.setTransformation(transform(face));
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
        remaining = Math.max(remaining, Math.max(1, Math.min(12080, duration)));
        startFrame = frame;
        age = 0;
        darknessApplied = false;
    }

    static int duration(SeasonItem blade, org.bukkit.World world) {
        return blade.integer(NightCycle.night(world) ? "blindness.night-duration-ticks" : "blindness.duration-ticks",
                NightCycle.night(world) ? 160 : 100, 1, 12000)
                + blade.integer("visuals.blind-veil.close-ticks", 12, 0, 40)
                + blade.integer("visuals.blind-veil.open-ticks", 16, 0, 40);
    }

    static int animationFrame(int age, int remaining, int closing, int opening, int start) {
        if (age < closing) return start + (int) Math.round((EyeOverlay.FRAMES - start)
                * smooth((age + 1.0) / closing));
        if (opening > 0 && remaining <= opening)
            return (int) Math.round(EyeOverlay.FRAMES * smooth((remaining - 1.0) / opening));
        return EyeOverlay.FRAMES;
    }

    private static double smooth(double progress) {
        double t = Math.max(0, Math.min(1, progress));
        return t * t * (3 - 2 * t);
    }

    private Location position(int face) {
        Vector3f normal = NORMALS.get(face);
        return viewer.getEyeLocation()
                .add(normal.x * distance, normal.y * distance, normal.z * distance)
                .setDirection(new org.bukkit.util.Vector(0, 0, 1));
    }

    private Transformation transform(int face) {
        float side = frame == EyeOverlay.FRAMES || !screenOverlay
                ? (float) (distance * 2.08) : 0;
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
        frame = animationFrame(age++, remaining, closingTicks, openingTicks, startFrame);
        if (!darknessApplied && age > closingTicks) {
            viewer.addPotionEffect(new org.bukkit.potion.PotionEffect(PotionEffectType.DARKNESS,
                    Math.max(1, remaining - openingTicks), 0, true, false, true));
            darknessApplied = true;
        }
        if (age % 3 == 0 && faceParticleCount > 0) {
            var face = viewer.getEyeLocation();
            face.add(face.getDirection().multiply(.28));
            viewer.getWorld().spawnParticle(org.bukkit.Particle.DUST, face, faceParticleCount, .16, .12, .12, 0,
                    new org.bukkit.Particle.DustOptions(org.bukkit.Color.BLACK, .7f));
        }
        if (screenOverlay) eye.show(frame);
        for (int i = 0; i < panels.size(); i++) {
            ItemDisplay panel = panels.get(i);
            if (!panel.teleport(position(i))) {
                close();
                return false;
            }
            panel.setInterpolationDelay(0);
            panel.setTransformation(transform(i));
        }
        // A GUI glyph covers nearby geometry and third-person views as well.
        // Its unique private-use character is supplied by the resource-pack overlay.
        if (screenOverlay && (frame == EyeOverlay.FRAMES || !eye.available())) {
            viewer.sendTitle("§0\uDB80\uDC01", "", 0, Math.max(1, remaining - openingTicks), 0);
            titleShown = true;
        } else if (titleShown) {
            viewer.resetTitle();
            titleShown = false;
        }
        remaining--;
        return true;
    }

    public void close() {
        if (closed) return;
        closed = true;
        eye.close();
        if (titleShown && viewer.isOnline()) viewer.resetTitle();
        for (ItemDisplay panel : panels) {
            if (plugin.isEnabled()) viewer.hideEntity(plugin, panel);
            panel.remove();
        }
        panels.clear();
    }
}
