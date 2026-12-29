package dev.anhuar.handler;

import dev.anhuar.SizeChange;
import dev.anhuar.manager.AttributeModifierManager;
import dev.anhuar.manager.CombatTagManager;
import dev.anhuar.manager.OverrideManager;
import dev.anhuar.manager.PlayerDataManager;
import dev.anhuar.manager.PlayerTicker;
import dev.anhuar.manager.RegionManager;
import dev.anhuar.manager.SelectionManager;
import dev.anhuar.manager.SizeAnimator;
import dev.anhuar.manager.SizeManager;
import dev.anhuar.manager.TemporarySizeManager;
import dev.anhuar.manager.WorldManager;
import dev.anhuar.menu.ChatInputManager;
import lombok.Getter;
import org.bukkit.entity.Player;

import java.util.UUID;

@Getter
public class ManagerHandler {

    private final RegionManager regionManager;
    private final SelectionManager selectionManager;
    private final WorldManager worldManager;
    private final SizeManager sizeManager;
    private final SizeAnimator sizeAnimator;
    private final PlayerDataManager playerDataManager;
    private final TemporarySizeManager temporarySizeManager;
    private final CombatTagManager combatTagManager;
    private final AttributeModifierManager attributeModifierManager;
    private final OverrideManager overrideManager;
    private final ChatInputManager chatInputManager;
    private final PlayerTicker playerTicker;

    public ManagerHandler(SizeChange plugin) {
        this.regionManager = new RegionManager(plugin);
        this.selectionManager = new SelectionManager(plugin);
        this.worldManager = new WorldManager(plugin);
        this.sizeManager = new SizeManager();
        this.sizeAnimator = new SizeAnimator(plugin, sizeManager);
        this.temporarySizeManager = new TemporarySizeManager(plugin);
        this.combatTagManager = new CombatTagManager(plugin);
        this.attributeModifierManager = new AttributeModifierManager(plugin);
        this.overrideManager = new OverrideManager(plugin);
        this.chatInputManager = new ChatInputManager(plugin);
        this.playerDataManager = new PlayerDataManager(plugin);
        this.playerTicker = new PlayerTicker(plugin, this);
    }

    // Nothing is saved here: every change was already written when it happened.
    public void handleQuit(Player player) {
        UUID uuid = player.getUniqueId();
        sizeAnimator.cancel(uuid);
        combatTagManager.handleQuit(uuid);
        attributeModifierManager.handleQuit(player);
        overrideManager.handleQuit(uuid);
        selectionManager.handleQuit(uuid);
        temporarySizeManager.discard(uuid);
        playerDataManager.closeSession(uuid);
        sizeManager.handleQuit(uuid);
    }

    public void shutdown() {
        playerTicker.shutdown();
        sizeAnimator.shutdown();
        combatTagManager.shutdown();
        attributeModifierManager.shutdown();
        playerDataManager.shutdown();
        temporarySizeManager.shutdown();
    }
}
