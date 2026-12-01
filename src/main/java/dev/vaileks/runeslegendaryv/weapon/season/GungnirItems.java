package dev.vaileks.runeslegendaryv.weapon.season;

import dev.vaileks.runeslegendaryv.compat.ServerCompat;
import dev.vaileks.runeslegendaryv.config.Language;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Keeps the original item in the owner's saved player data while its display is flying. */
final class GungnirItems {
    private static final NamespacedKey ITEM =
            new NamespacedKey("legendaryweaponsvl", "gungnir_in_flight");
    private static final NamespacedKey SLOT =
            new NamespacedKey("legendaryweaponsvl", "gungnir_return_slot");
    private final Map<UUID, Lease> active = new HashMap<>();

    final class Lease {
        final Player owner;
        boolean ready;

        Lease(Player owner) {
            this.owner = owner;
        }

        void finish() {
            if (active.get(owner.getUniqueId()) != this) return;
            boolean firstReturn = !ready;
            ready = true;
            restore(owner);
            if (firstReturn && owner.isOnline() && !owner.isDead() && pending(owner))
                ServerCompat.sendMessage(owner, Language.component("messages.gungnir-full"));
            if (!owner.isOnline()) active.remove(owner.getUniqueId(), this);
        }
    }

    boolean pending(Player owner) {
        return owner.getPersistentDataContainer().has(ITEM, PersistentDataType.BYTE_ARRAY);
    }

    Lease take(Player owner) {
        if (pending(owner)) throw new IllegalStateException("Gungnir already in flight");
        var inventory = owner.getInventory();
        ItemStack original = inventory.getItemInMainHand().clone();
        ItemStack thrown = original.clone();
        thrown.setAmount(1);
        var data = owner.getPersistentDataContainer();
        data.set(ITEM, PersistentDataType.BYTE_ARRAY, ServerCompat.serializeAsBytes(thrown));
        data.set(SLOT, PersistentDataType.INTEGER, inventory.getHeldItemSlot());
        ItemStack remaining = original.clone();
        remaining.setAmount(original.getAmount() - 1);
        inventory.setItemInMainHand(remaining.getAmount() == 0 ? null : remaining);
        try {
            // Item removal and its recovery record are saved in the same player file.
            owner.saveData();
        } catch (RuntimeException error) {
            inventory.setItemInMainHand(original);
            data.remove(ITEM);
            data.remove(SLOT);
            throw error;
        }
        Lease lease = new Lease(owner);
        active.put(owner.getUniqueId(), lease);
        return lease;
    }

    void restore(Player owner) {
        Lease lease = active.get(owner.getUniqueId());
        if (lease != null && !lease.ready || !owner.isOnline() || owner.isDead()) return;
        var data = owner.getPersistentDataContainer();
        byte[] saved = data.get(ITEM, PersistentDataType.BYTE_ARRAY);
        if (saved == null) {
            active.remove(owner.getUniqueId());
            return;
        }
        var inventory = owner.getInventory();
        int slot = data.getOrDefault(SLOT, PersistentDataType.INTEGER, -1);
        if (slot < 0 || slot >= 36 || !empty(inventory.getItem(slot))) {
            slot = -1;
            for (int candidate = 0; candidate < 36; candidate++) {
                if (empty(inventory.getItem(candidate))) {
                    slot = candidate;
                    break;
                }
            }
        }
        // Never overwrite another item or drop the spear into a full inventory.
        if (slot < 0) return;
        ItemStack item = ServerCompat.deserializeBytes(saved);
        inventory.setItem(slot, item);
        data.remove(ITEM);
        data.remove(SLOT);
        try {
            owner.saveData();
        } catch (RuntimeException error) {
            inventory.setItem(slot, null);
            data.set(ITEM, PersistentDataType.BYTE_ARRAY, saved);
            data.set(SLOT, PersistentDataType.INTEGER, slot);
            throw error;
        }
        active.remove(owner.getUniqueId());
    }

    private static boolean empty(ItemStack item) {
        return item == null || item.getType().isAir();
    }

    void death(PlayerDeathEvent event) {
        Player owner = event.getEntity();
        active.remove(owner.getUniqueId());
        if (event.getKeepInventory()) return;
        var data = owner.getPersistentDataContainer();
        byte[] saved = data.get(ITEM, PersistentDataType.BYTE_ARRAY);
        if (saved != null) {
            event.getDrops().add(ServerCompat.deserializeBytes(saved));
            data.remove(ITEM);
            data.remove(SLOT);
        }
    }

    void retry() {
        for (Player owner : Bukkit.getOnlinePlayers()) restore(owner);
    }

    void close() {
        for (Lease lease : java.util.List.copyOf(active.values())) lease.finish();
    }
}
