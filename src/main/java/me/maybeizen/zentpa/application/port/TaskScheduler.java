package me.maybeizen.zentpa.application.port;

import java.util.UUID;
import java.util.function.Consumer;

public interface TaskScheduler {
  void player(UUID player, Runnable action, Runnable retired);

  TaskHandle repeatPlayer(UUID player, Consumer<TaskHandle> action, Runnable retired, long ticks);

  TaskHandle repeatAsync(Runnable action, long seconds);

  void global(Runnable action);
}
