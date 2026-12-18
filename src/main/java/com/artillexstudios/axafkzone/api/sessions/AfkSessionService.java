package com.artillexstudios.axafkzone.api.sessions;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Authoritative, data-only view of eligibility and timed reward cycles. Obtain through Bukkit ServicesManager.
 * Reads are thread-safe; listeners run on producer threads and must return promptly without accessing Bukkit
 * entities or blocking on storage. Subscribe before reading the initial snapshot; reconcile by session identity.
 */
public interface AfkSessionService {
    List<AfkSessionSnapshot> activeSessions();

    Optional<AfkSessionSnapshot> session(UUID playerId);

    Subscription subscribe(Listener listener);

    interface Listener {
        default void onSession(AfkSessionEvent event) {}
        default void onCycle(AfkCycleResult cycle) {}
    }

    @FunctionalInterface
    interface Subscription extends AutoCloseable {
        @Override void close();
    }
}
