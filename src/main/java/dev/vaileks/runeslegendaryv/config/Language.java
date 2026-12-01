package dev.vaileks.runeslegendaryv.config;

import dev.vaileks.runeslegendaryv.RunesLegendaryV;
import dev.vaileks.runeslegendaryv.util.ItemUtil;

import net.kyori.adventure.text.Component;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;

/** Server-wide language; translated text is separate from item mechanics. */
public final class Language {
    private static Language current;
    private final YamlConfiguration defaults;
    private final YamlConfiguration selected;
    private final String code;

    public Language(RunesLegendaryV plugin) {
        String requested =
                plugin.getConfig()
                        .getString("language", "ru")
                        .toLowerCase(Locale.ROOT)
                        .replace('-', '_');
        code =
                switch (requested) {
                    case "ru", "ru_ru" -> "ru";
                    case "en", "en_us", "en_gb" -> "en";
                    default -> {
                        plugin.getLogger()
                                .warning(
                                        "Unknown language '"
                                                + requested
                                                + "'; using ru. Supported: ru, en.");
                        yield "ru";
                    }
                };
        for (String language : new String[] {"ru", "en"}) {
            String path = "lang/" + language + ".yml";
            if (!new File(plugin.getDataFolder(), path).exists()) plugin.saveResource(path, false);
        }
        defaults = bundled(plugin, "ru");
        selected = new YamlConfiguration();
        try {
            File selectedFile = new File(plugin.getDataFolder(), "lang/" + code + ".yml");
            selected.load(selectedFile);
            String nightLore = "items.NightBlade.lore-abilities";
            if (selected.getStringList(nightLore).equals(previousNightLore(code))) {
                selected.set(nightLore, bundled(plugin, code).getStringList(nightLore));
                selected.save(selectedFile);
            }
            var oldNightLore = selected.getStringList(nightLore);
            var updatedNightLore = upgradeShadowLore(oldNightLore);
            if (!oldNightLore.equals(updatedNightLore)) {
                selected.set(nightLore, updatedNightLore);
                selected.save(selectedFile);
            }
            String previousReady = code.equals("ru")
                    ? "&aСпособность готова к использованию: " : "&aAbility ready: ";
            if (previousReady.equals(selected.getString("messages.ready"))) {
                selected.set("messages.ready", bundled(plugin, code).getString("messages.ready"));
                selected.save(selectedFile);
            }
            String previousReload =
                    code.equals("ru")
                            ? "&aRunesLegendaryV: настройки обновлены."
                            : "&aRunesLegendaryV: settings reloaded.";
            if (previousReload.equals(selected.getString("messages.reloaded"))) {
                selected.set(
                        "messages.reloaded", bundled(plugin, code).getString("messages.reloaded"));
                selected.save(selectedFile);
            }
        } catch (Exception error) {
            throw new IllegalStateException("Cannot load language file: " + code, error);
        }
        selected.setDefaults(bundled(plugin, code));
        current = this;
    }

    private static java.util.List<String> upgradeShadowLore(java.util.List<String> lines) {
        return lines.stream().map(line -> switch (line) {
            case "ПКМ — закрыть врагам обзор: 5 секунд днём, 8 ночью. Слепота и Тьма. Владелец получает эффект Теневого Клинка на 2 секунды." ->
                    "ПКМ — закрыть врагам обзор: 5 секунд днём, 8 ночью. Слепота и Тьма. Владелец получает эффект Теневого Клинка на 5 секунд.";
            case "Right Click — close nearby enemies’ eyes for 5 seconds by day or 8 at night. Applies Blindness and Darkness. The wielder gains Shadow Blade for 2 seconds." ->
                    "Right Click — close nearby enemies’ eyes for 5 seconds by day or 8 at night. Applies Blindness and Darkness. The wielder gains Shadow Blade for 5 seconds.";
            default -> line;
        }).toList();
    }

    private static java.util.List<String> previousNightLore(String language) {
        return language.equals("ru") ? java.util.List.of(
                "В темноте, в том числе в пещерах — больше урона и Скорость III.",
                "ПКМ — закрыть врагам обзор на 8 секунд: Слабость I, Слепота и Тьма.",
                "Приседание + ПКМ — установить ночь на всём сервере на 2 минуты.") : java.util.List.of(
                "In darkness, including unlit caves — increased damage and Speed III.",
                "Right Click — close enemies’ eyes for 8 seconds: Weakness I, Blindness and Darkness.",
                "Crouch + Right click — bring night to the server for 2 minutes.");
    }

    private static YamlConfiguration bundled(RunesLegendaryV plugin, String code) {
        try (var input = plugin.getResource("lang/" + code + ".yml")) {
            if (input == null) throw new IOException("Missing bundled language: " + code);
            return YamlConfiguration.loadConfiguration(
                    new InputStreamReader(input, StandardCharsets.UTF_8));
        } catch (IOException error) {
            throw new IllegalStateException(error);
        }
    }

    public String code() {
        return code;
    }

    public static String text(String key, String... replacements) {
        String value = current.selected.getString(key);
        if (value == null) value = current.defaults.getString(key, key);
        if (replacements.length % 2 != 0)
            throw new IllegalArgumentException("Replacement pairs required");
        for (int i = 0; i < replacements.length; i += 2)
            value = value.replace("{" + replacements[i] + "}", replacements[i + 1]);
        return value;
    }

    public static Component component(String key, String... replacements) {
        return ItemUtil.parse(text(key, replacements));
    }

    public void applyItem(String key, YamlConfiguration item, File file) {
        ConfigurationSection section = defaults.getConfigurationSection("items." + key);
        if (section == null) return;
        boolean migrated = false;
        if (key.equals("NightBlade") && (item.getStringList("lore-abilities").equals(previousNightLore("ru"))
                || item.getStringList("lore-abilities").equals(previousNightLore("en")))) {
            item.set("lore-abilities", null);
            migrated = true;
        }
        if (key.equals("NightBlade") && item.isSet("lore-abilities")) {
            var oldLore = item.getStringList("lore-abilities");
            var newLore = upgradeShadowLore(oldLore);
            if (!oldLore.equals(newLore)) {
                item.set("lore-abilities", newLore);
                migrated = true;
            }
        }
        // Remove only known old defaults. Custom item text remains an explicit override.
        for (String path : section.getKeys(true)) {
            if (section.isConfigurationSection(path)) continue;
            if (item.isSet(path) && Objects.equals(item.get(path), section.get(path))) {
                item.set(path, null);
                migrated = true;
            }
        }
        if (migrated) {
            try {
                item.save(file);
            } catch (IOException error) {
                throw new IllegalStateException("Cannot migrate item text: " + file, error);
            }
        }
        for (String path : section.getKeys(true)) {
            if (!section.isConfigurationSection(path) && !item.isSet(path))
                item.set(
                        path,
                        Objects.requireNonNullElse(
                                selected.get("items." + key + "." + path), section.get(path)));
        }
    }
}
