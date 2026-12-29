package dev.anhuar.manager;

import dev.anhuar.SizeChange;

// The parts of the plugin that can be switched off, MODULES in setting.yml.
// Switching one off keeps its settings.
public enum Module {
    REGIONS, WORLDS, COMBAT, EFFECTS;

    public String path() {
        return "MODULES." + name();
    }

    public boolean isOn(SizeChange plugin) {
        return plugin.getSetting().getConfig().getBoolean(path(), true);
    }

    public void toggle(SizeChange plugin) {
        plugin.getSetting().set(path(), !isOn(plugin));
        plugin.getSetting().save();
        if (this == COMBAT) {
            plugin.getManagerHandler().getCombatTagManager().reload();
        }
        plugin.getManagerHandler().getOverrideManager().recheckAll();
    }
}
