package com.artillexstudios.axafkzone.sessions;

import com.artillexstudios.axafkzone.api.sessions.*;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Tracks only accepted membership reported by Zone and ticks from the existing producer scheduler. */
public final class SessionRegistry implements AfkSessionService {
    private static final SessionRegistry INSTANCE = new SessionRegistry();
    private static final Logger LOGGER = Logger.getLogger(SessionRegistry.class.getName());
    private final Map<UUID, Active> active = new HashMap<>();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final ArrayDeque<AfkSessionEvent> events = new ArrayDeque<>();
    private boolean draining;

    private SessionRegistry() {}

    public static SessionRegistry get() { return INSTANCE; }

    private static final class ZoneClock {
        long nextRewardMillis;
        long lastCycleAt;
        ZoneClock(long nextRewardMillis, long lastCycleAt) {
            this.nextRewardMillis = nextRewardMillis;
            this.lastCycleAt = lastCycleAt;
        }
    }

    private static final class Active {
        final UUID sessionId = UUID.randomUUID();
        final UUID playerId;
        final String playerName;
        final Instant startedAt = Instant.now();
        final Map<String, ZoneClock> zones = new HashMap<>();
        long eligibleMillis;
        boolean observed;

        Active(UUID playerId, String playerName) {
            this.playerId = playerId;
            this.playerName = playerName;
        }

        AfkSessionSnapshot snapshot() {
            Map<String, Long> countdowns = new HashMap<>();
            zones.forEach((zone, clock) -> countdowns.put(zone, clock.nextRewardMillis));
            return new AfkSessionSnapshot(sessionId, playerId, playerName, startedAt, eligibleMillis, countdowns);
        }
    }

    @Override
    public synchronized List<AfkSessionSnapshot> activeSessions() {
        return active.values().stream().map(Active::snapshot).toList();
    }

    @Override
    public synchronized Optional<AfkSessionSnapshot> session(UUID playerId) {
        return Optional.ofNullable(active.get(playerId)).map(Active::snapshot);
    }

    @Override
    public Subscription subscribe(Listener listener) {
        Objects.requireNonNull(listener);
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    public void enter(UUID playerId, String playerName, String zone, long nextRewardMillis) {
        synchronized (this) {
            Active state = active.computeIfAbsent(playerId, id -> new Active(id, playerName));
            if (state.zones.containsKey(zone)) return;
            boolean first = state.zones.isEmpty();
            state.zones.put(zone, new ZoneClock(nextRewardMillis, state.eligibleMillis));
            events.addLast(new AfkSessionEvent(first ? AfkSessionEvent.Kind.ENTERED : AfkSessionEvent.Kind.ZONE_ENTERED,
                    state.snapshot(), zone, null));
        }
        drainEvents();
    }

    public synchronized void countdown(UUID playerId, String zone, long nextRewardMillis) {
        Active state = active.get(playerId);
        if (state != null && state.zones.containsKey(zone)) state.zones.get(zone).nextRewardMillis = nextRewardMillis;
    }

    public void leave(UUID playerId, String zone, AfkSessionEvent.EndReason reason) {
        synchronized (this) { leaveLocked(playerId, zone, reason); }
        drainEvents();
    }

    private void leaveLocked(UUID playerId, String zone, AfkSessionEvent.EndReason reason) {
        Active state = active.get(playerId);
        if (state == null || state.zones.remove(zone) == null) return;
        boolean last = state.zones.isEmpty();
        if (last) active.remove(playerId);
        events.addLast(new AfkSessionEvent(last ? AfkSessionEvent.Kind.LEFT : AfkSessionEvent.Kind.ZONE_LEFT,
                state.snapshot(), zone, reason));
    }

    public void disconnect(UUID playerId) {
        synchronized (this) {
            Active state = active.get(playerId);
            if (state == null) return;
            for (String zone : List.copyOf(state.zones.keySet())) {
                leaveLocked(playerId, zone, AfkSessionEvent.EndReason.DISCONNECTED);
            }
        }
        drainEvents();
    }

    /** Once after all zones inspect eligibility, not once per zone. New sessions begin at zero. */
    public synchronized void pulse() {
        for (Active state : active.values()) {
            if (state.observed) state.eligibleMillis += 50;
            else state.observed = true;
        }
    }

    public record Cycle(UUID cycleId, UUID sessionId, UUID playerId, String zone, long elapsedMillis) {}

    public synchronized Cycle beginCycle(UUID playerId, String zone) {
        Active state = active.get(playerId);
        if (state == null) return null;
        ZoneClock clock = state.zones.get(zone);
        if (clock == null) return null;
        long elapsed = state.eligibleMillis - clock.lastCycleAt;
        clock.lastCycleAt = state.eligibleMillis;
        return new Cycle(UUID.randomUUID(), state.sessionId, playerId, zone, elapsed);
    }

    public void completeCycle(Cycle cycle, List<AfkCycleResult.Operation> operations) {
        if (cycle == null) return;
        var result = new AfkCycleResult(cycle.cycleId(), cycle.sessionId(), cycle.playerId(), cycle.zone(),
                cycle.elapsedMillis(), operations);
        notifyListeners(listener -> listener.onCycle(result));
    }

    public void shutdown() {
        synchronized (this) {
            for (UUID id : List.copyOf(active.keySet())) {
                Active state = active.get(id);
                for (String zone : List.copyOf(state.zones.keySet()))
                    leaveLocked(id, zone, AfkSessionEvent.EndReason.SHUTDOWN);
            }
        }
        drainEvents();
        listeners.clear();
    }

    /** Membership transitions are ordered, and subscriber code never runs under the registry lock. */
    private void drainEvents() {
        synchronized (this) {
            if (draining) return;
            draining = true;
        }
        while (true) {
            AfkSessionEvent event;
            synchronized (this) {
                event = events.pollFirst();
                if (event == null) {
                    draining = false;
                    return;
                }
            }
            notifyListeners(listener -> listener.onSession(event));
        }
    }

    private void notifyListeners(Consumer<Listener> callback) {
        for (Listener listener : listeners) {
            try { callback.accept(listener); }
            catch (RuntimeException failure) {
                LOGGER.log(Level.WARNING, "AFK session subscriber failed.", failure);
            }
        }
    }
}
