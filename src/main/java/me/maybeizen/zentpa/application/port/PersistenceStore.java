package me.maybeizen.zentpa.application.port;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import me.maybeizen.zentpa.domain.RequestJournal;
import me.maybeizen.zentpa.domain.TpaRequest;

public interface PersistenceStore extends RequestJournal, AutoCloseable {
  record Snapshot(List<TpaRequest> requests, Map<UUID, Boolean> preferences) {
    public Snapshot {
      requests = List.copyOf(requests);
      preferences = Map.copyOf(preferences);
    }
  }

  Snapshot load();

  void setPreference(UUID player, boolean accepting);

  @Override
  void close();
}
