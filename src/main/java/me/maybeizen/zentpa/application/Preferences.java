package me.maybeizen.zentpa.application;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import me.maybeizen.zentpa.application.port.PersistenceStore;

public final class Preferences {
  private final Map<UUID, Boolean> values = new ConcurrentHashMap<>();
  private final Supplier<Settings> settings;

  @SuppressFBWarnings(
      value = "EI_EXPOSE_REP2",
      justification =
          "Intentional constructor injection of a shared lifecycle-owned service; no mutable representation is returned.")
  private final PersistenceStore persistence;

  private boolean closed;

  public Preferences(Supplier<Settings> settings, PersistenceStore persistence) {
    this.settings = settings;
    this.persistence = persistence;
  }

  public void restore(Map<UUID, Boolean> stored) {
    values.putAll(stored);
  }

  public boolean accepting(UUID player) {
    return values.getOrDefault(player, settings.get().defaultAccepting());
  }

  public synchronized boolean toggle(UUID player) {
    if (closed) return accepting(player);
    boolean accepting = !accepting(player);
    values.put(player, accepting);
    persistence.setPreference(player, accepting);
    return accepting;
  }

  public synchronized void close() {
    closed = true;
  }
}
