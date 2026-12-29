package dev.anhuar;

import dev.anhuar.handler.CommandHandler;
import dev.anhuar.handler.ListenerHandler;
import dev.anhuar.handler.ManagerHandler;
import dev.anhuar.hook.PlaceholderHook;
import dev.anhuar.hook.RegionHook;
import dev.anhuar.hook.WorldGuardHook;
import dev.anhuar.util.ConfigUtil;
import lombok.Getter;
import org.bstats.bukkit.Metrics;
import org.bstats.charts.SimplePie;
import org.bstats.charts.SingleLineChart;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;

@Getter
public class SizeChange extends JavaPlugin {

    // Getter only, assigned once in onEnable().
    @Getter
    private static SizeChange instance;

    private ConfigUtil setting, message, menu;

    // RegionHook.NONE when WorldGuard is not installed.
    private RegionHook regionHook = RegionHook.NONE;

    private CommandHandler commandHandler;
    private ListenerHandler listenerHandler;
    private ManagerHandler managerHandler;

    private PlaceholderHook placeholderHook;

    // bStats plugin id. Developer-only: register the plugin once at
    // https://bstats.org and paste the id here. 0 keeps metrics off entirely.
    // Server owners opt out through the global plugins/bStats/config.yml.
    private static final int BSTATS_PLUGIN_ID = 0;

    @Override
    public void onEnable() {
        instance = this;

        setting = new ConfigUtil(this, "setting.yml", "DENY-REGION", "SIZE-REGION", "DENY-WORLD", "SIZE-WORLD");
        ConfigUtil.replaceOutdated(getDataFolder(), "message.yml", "message-version", 3, getLogger());
        message = new ConfigUtil(this, "message.yml");
        ConfigUtil.replaceOutdated(getDataFolder(), "menu.yml", "menu-version", 3, getLogger());
        menu = new ConfigUtil(this, "menu.yml");

        // IMPORTANT: not a ConfigUtil — SizeChange never reads this file itself.
        // It's a reference DeluxeMenus menu (a separate, optional plugin) that the
        // admin can copy into plugins/DeluxeMenus/menus/ if they want a self-service
        // size picker. Never overwritten; the check only avoids the warning
        // saveResource logs when the file already exists.
        if (!new File(getDataFolder(), "deluxemenu_template.yml").exists()) {
            saveResource("deluxemenu_template.yml", false);
        }

        setupWorldGuard();

        managerHandler = new ManagerHandler(this);

        if (!verifyDatabaseConnection()) {
            getLogger().severe("Could not connect to the database. The plugin will be disabled");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        commandHandler = new CommandHandler(this);
        listenerHandler = new ListenerHandler(this);
        regionHook.enable();

        setupMetrics();
        setupPlaceholders();

        // Only matters when the plugin is loaded with players already online.
        getServer().getOnlinePlayers().forEach(listenerHandler.getPlayerListener()::loadPlayer);

        getLogger().info("Size plugin enabled successfully");
    }

    // bStats is shaded + relocated (see build.gradle.kts). Fully off unless a
    // real id is compiled into BSTATS_PLUGIN_ID; see BSTATS.md.
    private void setupMetrics() {
        if (BSTATS_PLUGIN_ID <= 0) {
            return;
        }

        Metrics metrics = new Metrics(this, BSTATS_PLUGIN_ID);
        metrics.addCustomChart(new SimplePie("database_type",
                () -> setting.getString("DATABASE.TYPE")));
        metrics.addCustomChart(new SimplePie("animation_enabled",
                () -> String.valueOf(setting.getConfig().getBoolean("ANIMATION.ENABLED", true))));
        metrics.addCustomChart(new SingleLineChart("active_temporary_sizes",
                () -> managerHandler.getTemporarySizeManager().activeCount()));
        metrics.addCustomChart(new SimplePie("attributes_enabled",
                () -> String.valueOf(setting.getConfig().getBoolean("ATTRIBUTES.ENABLED", true))));
        metrics.addCustomChart(new SingleLineChart("active_attribute_modifiers",
                () -> managerHandler.getAttributeModifierManager().activeCount()));
    }

    private void setupPlaceholders() {
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") == null) {
            return;
        }
        placeholderHook = new PlaceholderHook(this);
        if (placeholderHook.register()) {
            getLogger().info("Registered the PlaceholderAPI expansion (%sizechange_...%)");
        }
    }

    // IMPORTANT: WorldGuardHook may only be mentioned after this check. Loading
    // that class without WorldGuard installed throws NoClassDefFoundError.
    private void setupWorldGuard() {
        if (getServer().getPluginManager().getPlugin("WorldGuard") == null) {
            getLogger().info("WorldGuard is not installed: only the plugin's own regions are used (/sizechange region)");
            return;
        }
        regionHook = new WorldGuardHook(this);
    }

    private boolean verifyDatabaseConnection() {
        try {
            Boolean connected = managerHandler.getPlayerDataManager()
                    .getConnectFuture()
                    .get(10, java.util.concurrent.TimeUnit.SECONDS);

            return connected != null && connected;
        } catch (Exception e) {
            getLogger().severe("Error connecting to the database: " + e.getMessage());
            return false;
        }
    }

    @Override
    public void onDisable() {
        if (placeholderHook != null) {
            placeholderHook.unregister();
        }
        if (listenerHandler != null) {
            regionHook.disable();
        }
        if (managerHandler != null) {
            managerHandler.shutdown();
        }
        getLogger().info("Size plugin disabled");
    }
}
