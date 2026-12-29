package dev.anhuar.handler;

import dev.anhuar.SizeChange;
import dev.anhuar.listener.CombatListener;
import dev.anhuar.listener.PlayerListener;
import dev.anhuar.menu.MenuHolder;
import lombok.Getter;
import org.bukkit.Bukkit;

public class ListenerHandler {

    private final SizeChange plugin;

    @Getter
    private final PlayerListener playerListener;

    public ListenerHandler(SizeChange plugin) {
        this.plugin = plugin;
        this.playerListener = new PlayerListener(plugin);
        registerListeners();
    }

    private void registerListeners() {
        Bukkit.getPluginManager().registerEvents(playerListener, plugin);
        Bukkit.getPluginManager().registerEvents(new CombatListener(plugin), plugin);
        Bukkit.getPluginManager().registerEvents(new MenuHolder.MenuListener(plugin), plugin);
        Bukkit.getPluginManager().registerEvents(plugin.getManagerHandler().getChatInputManager(), plugin);
        Bukkit.getPluginManager().registerEvents(plugin.getManagerHandler().getSelectionManager(), plugin);
    }
}
