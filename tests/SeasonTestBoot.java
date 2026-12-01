package season.test;

public final class SeasonTestBoot extends org.bukkit.plugin.java.JavaPlugin {
    public void onEnable() {
        try {
            Class<?> test =
                    Class.forName(
                            "dev.vaileks.runeslegendaryv.weapon.season.SeasonWeaponsTest",
                            true,
                            getServer()
                                    .getPluginManager()
                                    .getPlugin("LegendaryWeaponsVL")
                                    .getClass()
                                    .getClassLoader());
            Object instance =
                    test.getConstructor(org.bukkit.plugin.java.JavaPlugin.class).newInstance(this);
            test.getMethod("onEnable").invoke(instance);
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
    }
}
