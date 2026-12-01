package dev.vaileks.runeslegendaryv.weapon.season;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.lang.reflect.Method;

/** Client-only camera masks; the server inventory and armor attributes are never edited. */
final class EyeOverlay {
    static final int FRAMES = 24;
    private static final Method GET = method(ItemMeta.class, "getEquippable");
    private final Player viewer;
    private boolean sent;

    EyeOverlay(Player viewer) {
        this.viewer = viewer;
    }

    boolean available() {
        return GET != null;
    }

    void show(int frame) {
        if (!available()) return;
        ItemStack helmet = viewer.getInventory().getHelmet();
        ItemStack mask = helmet == null || helmet.getType().isAir()
                ? new ItemStack(Material.PAPER) : helmet.clone();
        var meta = mask.getItemMeta();
        try {
            Object equippable = GET.invoke(meta);
            Class<?> component = GET.getReturnType();
            component.getMethod("setSlot", EquipmentSlot.class).invoke(equippable, EquipmentSlot.HEAD);
            component.getMethod("setCameraOverlay", NamespacedKey.class).invoke(equippable,
                    new NamespacedKey("runeslegendary", "effect/eye_" + String.format(java.util.Locale.ROOT, "%02d", frame)));
            ItemMeta.class.getMethod("setEquippable", component).invoke(meta, equippable);
            mask.setItemMeta(meta);
            viewer.sendEquipmentChange(viewer, EquipmentSlot.HEAD, mask);
            sent = true;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("Cannot send eye overlay", error);
        }
    }

    void close() {
        if (!sent || !viewer.isOnline()) return;
        ItemStack helmet = viewer.getInventory().getHelmet();
        viewer.sendEquipmentChange(viewer, EquipmentSlot.HEAD,
                helmet == null ? new ItemStack(Material.AIR) : helmet);
        sent = false;
    }

    private static Method method(Class<?> type, String name) {
        try {
            return type.getMethod(name);
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }
}
