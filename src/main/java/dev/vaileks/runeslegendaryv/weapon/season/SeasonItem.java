package dev.vaileks.runeslegendaryv.weapon.season;

import dev.vaileks.runeslegendaryv.compat.Attributes;
import dev.vaileks.runeslegendaryv.compat.ServerCompat;
import dev.vaileks.runeslegendaryv.support.Presentation;
import dev.vaileks.runeslegendaryv.util.ItemUtil;
import dev.vaileks.runeslegendaryv.weapon.AbstractLegendaryWeapon;
import dev.vaileks.runeslegendaryv.weapon.ULegendaryContext;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.UUID;

final class SeasonItem extends AbstractLegendaryWeapon {
    SeasonItem(ULegendaryContext context, String key) {
        super(context, key);
    }

    ConfigurationSection config() {
        return config;
    }

    @Override
    protected ItemStack buildItem() {
        Material material = Material.matchMaterial(config.getString("material", "NETHERITE_SWORD"));
        if (material == null)
            material = key.equals("Gungnir") ? Material.TRIDENT : Material.NETHERITE_SWORD;
        var item = ItemUtil.base(material, config.getString("name", key), java.util.List.of());
        var meta = item.getItemMeta();
        meta.setAttributeModifiers(material.getDefaultAttributeModifiers(EquipmentSlot.HAND));
        meta.getPersistentDataContainer().set(TYPE, PersistentDataType.STRING, key);
        meta.setUnbreakable(true);
        if (key.equals("Gungnir")) {
            var enchantment = Registry.ENCHANTMENT.get(NamespacedKey.minecraft("lunge"));
            if (enchantment != null)
                meta.addEnchant(enchantment, integer("lunge-level", 3, 1, 3), true);
        }
        item.setItemMeta(meta);
        refresh(item, false);
        return item;
    }

    String ensureIdentity(ItemStack item) {
        if (!isItem(item)) return null;
        var meta = item.getItemMeta();
        String identity = meta.getPersistentDataContainer().get(ID, PersistentDataType.STRING);
        if (identity == null || identity.isBlank()) {
            identity = UUID.randomUUID().toString();
            meta.getPersistentDataContainer().set(ID, PersistentDataType.STRING, identity);
            item.setItemMeta(meta);
        }
        return identity;
    }

    void refresh(ItemStack item, boolean dark) {
        if (!isItem(item)) return;
        boolean nightBlade = key.equals("NightBlade");
        var meta = item.getItemMeta();
        double damage =
                number(dark ? "passive.night-damage" : "attack-damage", dark ? 8.5 : (nightBlade ? 8 : 10), 1, 50);
        double speed = number("attack-speed", 1.6, .1, 4);
        NamespacedKey model =
                NamespacedKey.fromString(config.getString(dark ? "night-model" : "item_model", ""));
        var damageKey = new NamespacedKey("legendaryweaponsvl", "season_damage");
        var speedKey = new NamespacedKey("legendaryweaponsvl", "season_attack_speed");
        var modifiers = meta.getAttributeModifiers(Attributes.ATTACK_DAMAGE);
        boolean same =
                modifiers != null
                        && modifiers.stream()
                                .anyMatch(
                                        m ->
                                                m.getKey().equals(damageKey)
                                                        && Math.abs(m.getAmount() - (damage - 1))
                                                                < .0001);
        var speeds = meta.getAttributeModifiers(Attributes.ATTACK_SPEED);
        same &=
                speeds != null
                        && speeds.stream()
                                .anyMatch(
                                        m ->
                                                m.getKey().equals(speedKey)
                                                        && Math.abs(m.getAmount() - (speed - 4))
                                                                < .0001);
        var movementKey = new NamespacedKey("legendaryweaponsvl", "night_blade_held_speed");
        double movement = dark ? number("passive.night-movement-speed-bonus", .30, 0, 1) : 0;
        var movementModifiers = meta.getAttributeModifiers(Attributes.MOVEMENT_SPEED);
        if (nightBlade) same &= movementModifiers != null && movementModifiers.stream()
                .anyMatch(m -> m.getKey().equals(movementKey)
                        && Math.abs(m.getAmount() - movement) < .0001);
        var sharpness = Registry.ENCHANTMENT.get(NamespacedKey.minecraft("sharpness"));
        int sharpnessLevel = integer("sharpness-level", 11, 0, 255);
        if (nightBlade && sharpness != null) same &= meta.getEnchantLevel(sharpness) == sharpnessLevel;
        if (same && java.util.Objects.equals(model, ServerCompat.model(meta))) return;
        // Preserve the spear's native reach and use attributes.
        if (meta.getAttributeModifiers() == null)
            meta.setAttributeModifiers(
                    item.getType().getDefaultAttributeModifiers(EquipmentSlot.HAND));
        meta.removeAttributeModifier(Attributes.ATTACK_DAMAGE);
        meta.removeAttributeModifier(Attributes.ATTACK_SPEED);
        meta.addAttributeModifier(
                Attributes.ATTACK_DAMAGE,
                new AttributeModifier(
                        damageKey,
                        damage - 1,
                        AttributeModifier.Operation.ADD_NUMBER,
                        EquipmentSlotGroup.MAINHAND));
        meta.addAttributeModifier(
                Attributes.ATTACK_SPEED,
                new AttributeModifier(
                        speedKey,
                        speed - 4,
                        AttributeModifier.Operation.ADD_NUMBER,
                        EquipmentSlotGroup.MAINHAND));
        if (nightBlade && sharpness != null) {
            if (sharpnessLevel > 0) meta.addEnchant(sharpness, sharpnessLevel, true);
            else meta.removeEnchant(sharpness);
        }
        if (nightBlade) {
            if (movementModifiers != null)
                for (var modifier : java.util.List.copyOf(movementModifiers))
                    if (modifier.getKey().equals(movementKey))
                        meta.removeAttributeModifier(Attributes.MOVEMENT_SPEED, modifier);
            meta.addAttributeModifier(Attributes.MOVEMENT_SPEED, new AttributeModifier(movementKey, movement,
                    AttributeModifier.Operation.MULTIPLY_SCALAR_1, EquipmentSlotGroup.MAINHAND));
        }
        ServerCompat.model(meta, model);
        item.setItemMeta(meta);
        Presentation.decorate(item, config, key);
    }

    double number(String path, double fallback, double min, double max) {
        double value = config.getDouble(path, fallback);
        return Double.isFinite(value) ? Math.max(min, Math.min(max, value)) : fallback;
    }

    int integer(String path, int fallback, int min, int max) {
        return (int) number(path, fallback, min, max);
    }
}
