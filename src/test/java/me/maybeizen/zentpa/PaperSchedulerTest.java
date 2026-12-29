package me.maybeizen.zentpa;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.papermc.paper.threadedregions.scheduler.EntityScheduler;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import me.maybeizen.zentpa.paper.PaperScheduler;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.plugin.IllegalPluginAccessException;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PaperSchedulerTest {
  Plugin plugin;
  Server server;
  Player player;
  EntityScheduler scheduler;
  PaperScheduler adapter;
  UUID id;

  @BeforeEach
  void setup() {
    plugin = mock(Plugin.class);
    server = mock(Server.class);
    player = mock(Player.class);
    scheduler = mock(EntityScheduler.class);
    id = UUID.randomUUID();
    when(plugin.getServer()).thenReturn(server);
    when(plugin.isEnabled()).thenReturn(true);
    when(server.getPlayer(id)).thenReturn(player);
    when(player.isOnline()).thenReturn(true);
    when(player.getScheduler()).thenReturn(scheduler);
    adapter = new PaperScheduler(plugin);
  }

  @Test
  void owningThreadExecutesImmediately() {
    when(server.isOwnedByCurrentRegion(player)).thenReturn(true);
    Runnable action = mock(Runnable.class), retired = mock(Runnable.class);
    adapter.player(id, action, retired);
    verify(action).run();
    verifyNoInteractions(scheduler, retired);
  }

  @Test
  void rejectedAndRetiredEntitiesCleanUpExactlyOnce() {
    Runnable action = mock(Runnable.class), retired = mock(Runnable.class);
    when(scheduler.execute(eq(plugin), any(), any(), eq(1L)))
        .thenAnswer(
            call -> {
              ((Runnable) call.getArgument(2)).run();
              return false;
            });
    adapter.player(id, action, retired);
    verify(retired, times(1)).run();
    verifyNoInteractions(action);
  }

  @Test
  void deferredWorkCannotRunTwiceOrAfterRetirement() {
    Runnable action = mock(Runnable.class), retired = mock(Runnable.class);
    AtomicReference<Runnable> queued = new AtomicReference<>(), cleanup = new AtomicReference<>();
    when(scheduler.execute(eq(plugin), any(), any(), eq(1L)))
        .thenAnswer(
            call -> {
              queued.set(call.getArgument(1));
              cleanup.set(call.getArgument(2));
              return true;
            });
    adapter.player(id, action, retired);
    queued.get().run();
    queued.get().run();
    cleanup.get().run();
    verify(action, times(1)).run();
    verifyNoInteractions(retired);
    reset(action, retired);
    adapter.player(id, action, retired);
    cleanup.get().run();
    queued.get().run();
    verify(retired, times(1)).run();
    verifyNoInteractions(action);
  }

  @Test
  void disconnectAndDisableRacesRetireWithoutPlayerAccess() {
    Runnable action = mock(Runnable.class), retired = mock(Runnable.class);
    when(server.getPlayer(id)).thenReturn(null);
    adapter.player(id, action, retired);
    verify(retired).run();
    reset(retired);
    when(server.getPlayer(id)).thenReturn(player);
    when(scheduler.execute(eq(plugin), any(), any(), eq(1L)))
        .thenAnswer(
            call -> {
              when(plugin.isEnabled()).thenReturn(false);
              throw new IllegalPluginAccessException("disabled");
            });
    adapter.player(id, action, retired);
    verify(retired).run();
    verifyNoInteractions(action);
  }

  @Test
  void unexpectedSchedulingErrorsPropagate() {
    when(scheduler.execute(eq(plugin), any(), any(), eq(1L)))
        .thenThrow(new IllegalPluginAccessException("unexpected"));
    assertThrows(IllegalPluginAccessException.class, () -> adapter.player(id, () -> {}, () -> {}));
  }
}
