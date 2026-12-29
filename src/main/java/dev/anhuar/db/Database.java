package dev.anhuar.db;

import dev.anhuar.model.AttributeModifierData;
import dev.anhuar.model.PlayerData;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

// Plain async storage. No caching here: the managers already hold everything
// about online players in memory.
//
// Contract for implementations:
//   - Operations for one player run in the order they were submitted.
//   - A failure completes the future exceptionally. It must never look like
//     "no data", or the caller would overwrite a real record with defaults.
public interface Database {

    CompletableFuture<Boolean> connect();

    // Waits (bounded) for queued operations before closing.
    void disconnect();

    // Completes with null if the player has no record.
    CompletableFuture<PlayerData> loadPlayer(UUID uuid);

    CompletableFuture<Void> savePlayer(PlayerData playerData);

    // Completes with an empty list if the player has no record.
    CompletableFuture<List<AttributeModifierData>> loadAttributes(UUID uuid);

    CompletableFuture<Void> saveAttributes(UUID uuid, String name, List<AttributeModifierData> modifiers);
}
