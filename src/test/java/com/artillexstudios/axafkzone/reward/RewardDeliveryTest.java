package com.artillexstudios.axafkzone.reward;

import com.artillexstudios.axafkzone.api.events.PlayerPreRewardEvent;
import com.artillexstudios.axafkzone.api.events.PlayerRewardEvent;
import com.artillexstudios.axafkzone.api.rewards.RewardDecision;
import com.artillexstudios.axafkzone.api.rewards.RewardGrant;
import com.artillexstudios.axafkzone.api.rewards.RewardInterceptor;
import com.artillexstudios.axafkzone.api.rewards.RewardOutcome;
import com.artillexstudios.axapi.scheduler.Scheduler;
import com.artillexstudios.axapi.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class RewardDeliveryTest {
    private final Player player = mock(Player.class);
    private final PlayerInventory inventory = mock(PlayerInventory.class);
    private final World world = mock(World.class);
    private final Scheduler scheduler = mock(Scheduler.class);
    private final ServicesManager services = mock(ServicesManager.class);
    private final PluginManager plugins = mock(PluginManager.class);
    private final ConsoleCommandSender console = mock(ConsoleCommandSender.class);
    private final List<Event> events = new ArrayList<>();
    private final Queue<Runnable> global = new ArrayDeque<>();
    private final Queue<Runnable> entity = new ArrayDeque<>();
    private final Queue<Runnable> retired = new ArrayDeque<>();
    private MockedStatic<Bukkit> bukkit;
    private MockedStatic<Scheduler> scheduling;

    @BeforeEach
    void setup() {
        bukkit = mockStatic(Bukkit.class);
        scheduling = mockStatic(Scheduler.class);
        bukkit.when(Bukkit::getServicesManager).thenReturn(services);
        bukkit.when(Bukkit::getPluginManager).thenReturn(plugins);
        bukkit.when(Bukkit::getConsoleSender).thenReturn(console);
        bukkit.when(Bukkit::getLogger).thenReturn(Logger.getLogger("RewardDeliveryTest"));
        scheduling.when(Scheduler::get).thenReturn(scheduler);
        when(player.isOnline()).thenReturn(true);
        when(player.getInventory()).thenReturn(inventory);
        when(player.getLocation()).thenReturn(new Location(world, 0, 64, 0));
        when(inventory.addItem(any(ItemStack.class))).thenReturn(new HashMap<>());
        doAnswer(call -> {
            Consumer<ScheduledTask> action = call.getArgument(0);
            global.add(() -> action.accept(null));
            return null;
        }).when(scheduler).run(any(Consumer.class));
        doAnswer(call -> {
            Consumer<ScheduledTask> action = call.getArgument(1);
            entity.add(() -> action.accept(null));
            retired.add(call.getArgument(2));
            return null;
        }).when(scheduler).run(eq(player), any(), any());
        doAnswer(call -> {
            events.add(call.getArgument(0));
            return null;
        }).when(plugins).callEvent(any(Event.class));
    }

    @AfterEach
    void teardown() {
        if (scheduling != null) scheduling.close();
        if (bukkit != null) bukkit.close();
    }

    private RewardGrant grant(List<String> commands) {
        return new RewardGrant(UUID.randomUUID(), UUID.randomUUID(), "Test", "afk", "diamond",
                "Diamond", Instant.now(), List.of(new ItemStack(Material.DIAMOND, 2)), commands);
    }

    private void advanceEntity() {
        Runnable step = entity.remove();
        retired.remove();
        step.run();
    }

    @Test
    void defaultDeliveryRunsAfterPreEventAndReportsOverflow() {
        RewardGrant grant = grant(List.of("reward %player%"));
        ItemStack overflow = new ItemStack(Material.DIAMOND);
        when(inventory.addItem(any(ItemStack.class))).thenReturn(new HashMap<>(Map.of(0, overflow)));
        bukkit.when(() -> Bukkit.dispatchCommand(console, "reward Test")).thenReturn(true);
        var result = new RewardDelivery(player, grant).start();
        assertFalse(result.isDone());
        advanceEntity();
        assertInstanceOf(PlayerPreRewardEvent.class, events.getFirst());
        verifyNoInteractions(inventory);
        global.remove().run();
        verifyNoInteractions(inventory);
        advanceEntity();
        verify(inventory).addItem(any(ItemStack.class));
        verify(world).dropItem(any(Location.class), eq(overflow));
        assertEquals(RewardOutcome.DELIVERED, result.join());
        PlayerRewardEvent after = assertInstanceOf(PlayerRewardEvent.class, events.getLast());
        assertEquals(grant.operationId(), after.getGrant().operationId());
        assertEquals(RewardOutcome.DELIVERED, after.getOutcome());
    }

    @Test
    void cancellationPreventsAllDelivery() {
        doAnswer(call -> {
            Event event = call.getArgument(0);
            if (event instanceof PlayerPreRewardEvent pre) pre.setCancelled(true);
            events.add(event);
            return null;
        }).when(plugins).callEvent(any(Event.class));
        var result = new RewardDelivery(player, grant(List.of("reward %player%"))).start();
        advanceEntity();
        assertEquals(RewardOutcome.CANCELLED, result.join());
        assertTrue(global.isEmpty());
        verifyNoInteractions(inventory);
        verifyNoInteractions(services);
    }

    @Test
    void durableDelegationWaitsForAcknowledgementAndNeverDeliversTwice() {
        CompletableFuture<RewardDecision> acknowledgement = new CompletableFuture<>();
        RewardInterceptor interceptor = ignored -> acknowledgement;
        when(services.load(RewardInterceptor.class)).thenReturn(interceptor);
        var result = new RewardDelivery(player, grant(List.of("reward %player%"))).start();
        advanceEntity();
        assertFalse(result.isDone());
        assertTrue(global.isEmpty());
        verifyNoInteractions(inventory);
        acknowledgement.complete(RewardDecision.STORED);
        advanceEntity();
        assertEquals(RewardOutcome.STORED, result.join());
        assertTrue(global.isEmpty());
        verifyNoInteractions(inventory);
    }

    @Test
    void knownRefusalDoesNotFallBackOrBecomeUncertain() {
        when(services.load(RewardInterceptor.class)).thenReturn(ignored ->
                CompletableFuture.completedFuture(RewardDecision.REJECTED));
        var result = new RewardDelivery(player, grant(List.of("reward %player%"))).start();
        advanceEntity();
        advanceEntity();
        assertEquals(RewardOutcome.REJECTED, result.join());
        assertTrue(global.isEmpty());
        verifyNoInteractions(inventory);
        assertEquals(RewardOutcome.REJECTED, assertInstanceOf(PlayerRewardEvent.class, events.getLast()).getOutcome());
    }

    @Test
    void explicitPassAllowsDefaultButFailureDoesNot() {
        when(services.load(RewardInterceptor.class)).thenReturn(ignored -> CompletableFuture.completedFuture(RewardDecision.PASS));
        var passed = new RewardDelivery(player, grant(List.of())).start();
        advanceEntity();
        advanceEntity();
        assertEquals(RewardOutcome.DELIVERED, passed.join());
        verify(inventory, times(1)).addItem(any(ItemStack.class));

        when(services.load(RewardInterceptor.class)).thenReturn(ignored ->
                CompletableFuture.failedFuture(new IllegalStateException("uncertain")));
        var failed = new RewardDelivery(player, grant(List.of())).start();
        advanceEntity();
        advanceEntity();
        assertEquals(RewardOutcome.UNCERTAIN, failed.join());
        verify(inventory, times(1)).addItem(any(ItemStack.class));
    }

    @Test
    void retiredBeforeDeliveryCompletesWithNoEffects() {
        var result = new RewardDelivery(player, grant(List.of("command"))).start();
        entity.remove();
        retired.remove().run();
        assertEquals(RewardOutcome.NOT_DELIVERED, result.join());
        assertTrue(events.isEmpty());
        verifyNoInteractions(inventory);
    }

    @Test
    void rejectedExternalCommandIsNotReportedAsConfirmed() {
        var result = new RewardDelivery(player, grant(List.of("unknown"))).start();
        advanceEntity();
        global.remove().run();
        advanceEntity();
        assertEquals(RewardOutcome.UNCERTAIN, result.join());
    }
}

