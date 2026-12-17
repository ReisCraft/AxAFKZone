package com.artillexstudios.axafkzone.reward;

import com.artillexstudios.axafkzone.api.rewards.RewardGrant;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RewardIdentityTest {
    @Test
    void explicitIdSurvivesPayloadChanges() {
        assertEquals("iron", RewardIdentity.from(Map.of("id", "iron", "commands", List.of("old"))));
        assertEquals("iron", RewardIdentity.from(Map.of("id", "iron", "commands", List.of("new"))));
        assertThrows(IllegalArgumentException.class, () -> RewardIdentity.from(Map.of("id", "invalid id")));
        assertThrows(IllegalArgumentException.class, () -> RewardIdentity.from(Map.of("id", "legacy-forged")));
    }

    @Test
    void legacyIdsIgnoreDisplayAndMapOrderingButDistinguishPayload() {
        Map<Object, Object> first = new LinkedHashMap<>();
        first.put("material", "diamond");
        first.put("amount", 1);
        Map<Object, Object> second = new LinkedHashMap<>();
        second.put("amount", 1);
        second.put("material", "diamond");
        String id = RewardIdentity.from(Map.of("items", List.of(first), "display", "First"));
        assertEquals(id, RewardIdentity.from(Map.of("items", List.of(second), "display", "Second", "chance", 42)));
        assertNotEquals(id, RewardIdentity.from(Map.of("items", List.of(Map.of("material", "diamond", "amount", 2)))));
        assertTrue(id.startsWith("legacy-"));
    }

    @Test
    void rejectsDuplicateExplicitIdsButKeepsEquivalentLegacyEntries() {
        assertThrows(IllegalArgumentException.class, () -> Reward.loadAll(List.of(
                Map.of("id", "coins", "commands", List.of("first")),
                Map.of("id", "coins", "commands", List.of("second")))));
        assertEquals(2, Reward.loadAll(List.of(Map.of("commands", List.of("same")),
                Map.of("commands", List.of("same")))).size());
    }

    @Test
    void snapshotDoesNotExposeMutableRewardItems() {
        ItemStack original = new ItemStack(Material.DIAMOND, 2);
        List<String> commands = new ArrayList<>(List.of("example"));
        RewardGrant grant = new RewardGrant(UUID.randomUUID(), UUID.randomUUID(), "Test", "afk",
                "diamonds", null, Instant.now(), List.of(original), commands);
        original.setAmount(64);
        commands.clear();
        grant.items().getFirst().setAmount(20);
        assertEquals(2, grant.items().getFirst().getAmount());
        assertEquals(List.of("example"), grant.commands());
        assertThrows(UnsupportedOperationException.class, () -> grant.commands().clear());
    }
}
