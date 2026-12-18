package com.artillexstudios.axafkzone.sessions;

import com.artillexstudios.axafkzone.api.rewards.RewardOutcome;
import com.artillexstudios.axafkzone.api.sessions.AfkCycleResult;
import com.artillexstudios.axafkzone.api.sessions.AfkSessionEvent;
import com.artillexstudios.axafkzone.api.sessions.AfkSessionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SessionRegistryTest {
    private final SessionRegistry registry = SessionRegistry.get();

    @AfterEach void reset() { registry.shutdown(); }

    @Test void overlappingZonesShareOneClockAndReconnectStartsEmpty() {
        var events = new ArrayList<AfkSessionEvent>();
        try (var subscription = registry.subscribe(new AfkSessionService.Listener() {
            @Override public void onSession(AfkSessionEvent event) { events.add(event); }
        })) {
            UUID player = UUID.randomUUID();
            registry.enter(player,"Tester","a",180_000);
            registry.pulse();
            registry.pulse();
            var first = registry.session(player).orElseThrow();
            assertEquals(50,first.eligibleMillis());
            registry.enter(player,"Tester","b",30_000);
            registry.pulse();
            var overlap = registry.session(player).orElseThrow();
            assertEquals(first.sessionId(),overlap.sessionId());
            assertEquals(100,overlap.eligibleMillis());
            assertEquals(30_000,overlap.nextRewardMillis());
            registry.countdown(player,"b",20_000);
            registry.leave(player,"a",AfkSessionEvent.EndReason.INELIGIBLE);
            assertEquals(20_000,registry.session(player).orElseThrow().nextRewardMillis());
            registry.disconnect(player);
            assertTrue(registry.session(player).isEmpty());
            assertEquals(AfkSessionEvent.Kind.LEFT,events.getLast().kind());
            assertEquals(AfkSessionEvent.EndReason.DISCONNECTED,events.getLast().reason());
            registry.pulse();
            registry.enter(player,"Tester","a",180_000);
            var reconnected = registry.session(player).orElseThrow();
            assertNotEquals(first.sessionId(),reconnected.sessionId());
            assertEquals(0,reconnected.eligibleMillis());
        }
    }

    @Test void actualCyclesCarryStableSessionAndUniqueOperationIds() {
        UUID player = UUID.randomUUID(), operation = UUID.randomUUID();
        var cycles = new ArrayList<AfkCycleResult>();
        try (var subscription = registry.subscribe(new AfkSessionService.Listener() {
            @Override public void onCycle(AfkCycleResult result) { cycles.add(result); }
        })) {
            registry.enter(player,"Tester","spawn",180_000);
            registry.pulse();
            registry.pulse();
            var first = registry.beginCycle(player,"spawn");
            var second = registry.beginCycle(player,"spawn");
            assertNotEquals(first.cycleId(),second.cycleId());
            registry.disconnect(player);
            registry.completeCycle(first,List.of(new AfkCycleResult.Operation(operation,"marker","Marker",RewardOutcome.STORED)));
            registry.completeCycle(second,List.of());
            assertEquals(2,cycles.size());
            assertEquals(first.sessionId(),cycles.getFirst().sessionId());
            assertEquals(operation,cycles.getFirst().operations().getFirst().operationId());
            assertTrue(cycles.getLast().operations().isEmpty());
        }
    }
}
