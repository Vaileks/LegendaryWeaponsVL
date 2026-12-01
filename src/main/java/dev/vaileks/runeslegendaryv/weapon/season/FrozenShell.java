package dev.vaileks.runeslegendaryv.weapon.season;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Player;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Full-body ice shell with the original frost sword's dimensions and placement. */
final class FrozenShell {
    private final Player player;
    private BlockDisplay display;

    FrozenShell(Player player) {
        this.player = player;
    }

    void play(Location at) {
        var box = player.getBoundingBox();
        float width = (float) box.getWidthX(), height = (float) box.getHeight() + .2f;
        display =
                at.getWorld()
                        .spawn(
                                at,
                                BlockDisplay.class,
                                entity -> {
                                    entity.setBlock(Material.ICE.createBlockData());
                                    entity.setPersistent(false);
                                    entity.setShadowRadius(0);
                                    entity.setTransformation(
                                            new Transformation(
                                                    new Vector3f(-width, 0, -width),
                                                    new Quaternionf(),
                                                    new Vector3f(width * 2, height, width * 2),
                                                    new Quaternionf()));
                                });
        at.getWorld().playSound(at, Sound.BLOCK_GLASS_PLACE, 1, .7f);
    }

    void clear() {
        if (display != null) {
            display.remove();
            display = null;
        }
    }
}
