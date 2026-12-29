package me.maybeizen.zentpa;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;
import me.maybeizen.zentpa.application.Settings;
import me.maybeizen.zentpa.application.port.EconomyBridge;
import me.maybeizen.zentpa.application.port.PersistenceStore;
import me.maybeizen.zentpa.application.port.PlayerGateway;
import me.maybeizen.zentpa.application.port.Presentation;
import me.maybeizen.zentpa.application.port.TaskHandle;
import me.maybeizen.zentpa.application.port.TaskScheduler;
import me.maybeizen.zentpa.domain.TpaRequest;

final class Fakes {
  static final class Time extends Clock {
    long now = 1000;

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return Instant.ofEpochMilli(now);
    }

    @Override
    public long millis() {
      return now;
    }
  }

  static Settings settings(int warmup) {
    return new Settings(
        60, 0, true, true, warmup, true, 2, 3, 5, true, 0, 0, 0, 0, true, 1, 1, 1, true, Map.of(),
        false);
  }

  static final class Store implements PersistenceStore {
    final List<String> writes = new ArrayList<>();
    final Map<UUID, Boolean> preferences = new HashMap<>();

    @Override
    public Snapshot load() {
      return new Snapshot(List.of(), preferences);
    }

    @Override
    public void insertRequest(TpaRequest request) {
      writes.add("insert:" + request.id());
    }

    @Override
    public void deleteRequest(String id) {
      writes.add("delete:" + id);
    }

    @Override
    public void setPreference(UUID player, boolean accepting) {
      preferences.put(player, accepting);
    }

    @Override
    public void close() {}
  }

  static final class Scheduler implements TaskScheduler {
    final List<Job> repeated = new ArrayList<>();
    final Queue<Runnable> queued = new ArrayDeque<>();
    final Map<UUID, Runnable> retired = new HashMap<>();
    boolean defer;
    boolean reject;
    Runnable expiry = () -> {};

    static final class Job implements TaskHandle {
      Consumer<TaskHandle> callback;
      Runnable retired;
      boolean cancelled;

      @Override
      public void cancel() {
        cancelled = true;
      }

      void tick() {
        if (!cancelled) callback.accept(this);
      }
    }

    @Override
    public void player(UUID player, Runnable action, Runnable cleanup) {
      retired.put(player, cleanup);
      if (reject) cleanup.run();
      else if (defer) queued.add(action);
      else action.run();
    }

    @Override
    public TaskHandle repeatPlayer(
        UUID player, Consumer<TaskHandle> callback, Runnable cleanup, long ticks) {
      if (reject) {
        cleanup.run();
        return null;
      }
      Job job = new Job();
      job.callback = callback;
      job.retired = cleanup;
      repeated.add(job);
      return job;
    }

    @Override
    public TaskHandle repeatAsync(Runnable action, long seconds) {
      expiry = action;
      return () -> expiry = () -> {};
    }

    @Override
    public void global(Runnable action) {
      action.run();
    }

    void tick() {
      List.copyOf(repeated).forEach(Job::tick);
    }

    void drain() {
      while (!queued.isEmpty()) queued.remove().run();
    }
  }

  static final class Players implements PlayerGateway {
    final UUID alice = UUID.randomUUID(), bob = UUID.randomUUID();
    final Map<UUID, PlayerRef> online = new HashMap<>();
    final Map<UUID, Integer> hunger = new HashMap<>(), xp = new HashMap<>();
    final Map<UUID, Destination> locations = new HashMap<>();
    CompletableFuture<Boolean> teleport = new CompletableFuture<>();
    int teleports, effects;
    boolean bypass;
    RuntimeException failure;

    Players() {
      online.put(alice, new PlayerRef(alice, "Alice"));
      online.put(bob, new PlayerRef(bob, "Bob"));
      for (UUID id : online.keySet()) {
        hunger.put(id, 20);
        xp.put(id, 10);
        locations.put(id, new Destination(UUID.randomUUID(), 1, 64, 1, 0, 0));
      }
    }

    @Override
    public PlayerRef find(UUID id) {
      return online.get(id);
    }

    @Override
    public Destination location(UUID id) {
      return locations.get(id);
    }

    @Override
    public CompletionStage<Boolean> teleport(UUID id, Destination destination) {
      teleports++;
      if (failure != null) throw failure;
      return teleport;
    }

    @Override
    public boolean permission(UUID id, String permission) {
      return bypass;
    }

    @Override
    public int hunger(UUID id) {
      return hunger.get(id);
    }

    @Override
    public int levels(UUID id) {
      return xp.get(id);
    }

    @Override
    public void hunger(UUID id, int value) {
      hunger.put(id, value);
    }

    @Override
    public void levels(UUID id, int value) {
      xp.put(id, value);
    }

    @Override
    public void arrivalEffects(UUID id, Settings settings) {
      effects++;
    }
  }

  static final class Economy implements EconomyBridge {
    int withdrawals;
    boolean affordable = true, successful = true, failCheck, failWithdrawal;

    @Override
    public boolean has(UUID player, double amount) {
      if (failCheck) throw new IllegalStateException("offline");
      return affordable;
    }

    @Override
    public boolean withdraw(UUID player, double amount) {
      withdrawals++;
      if (failWithdrawal) throw new IllegalStateException("offline");
      return successful;
    }
  }

  static final class Messages implements Presentation {
    final List<String> entries = new ArrayList<>();

    @Override
    public void message(UUID player, String key, Map<String, String> values) {
      entries.add(player + ":" + key);
    }

    @Override
    public void raw(UUID player, String key, Map<String, String> values) {
      message(player, key, values);
    }

    @Override
    public void sound(UUID player, String key) {}

    @Override
    public void title(UUID player, TitleKind kind) {}

    boolean contains(String key) {
      return entries.stream().anyMatch(value -> value.endsWith(":" + key));
    }
  }
}
