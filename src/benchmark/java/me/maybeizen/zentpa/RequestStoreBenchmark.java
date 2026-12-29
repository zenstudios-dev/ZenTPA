package me.maybeizen.zentpa;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import me.maybeizen.zentpa.domain.RequestJournal;
import me.maybeizen.zentpa.domain.RequestStore;
import me.maybeizen.zentpa.domain.RequestType;
import me.maybeizen.zentpa.domain.TpaRequest;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;

@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
@State(Scope.Thread)
public class RequestStoreBenchmark {
  @Param({"100", "1000", "10000"})
  public int size;

  private RequestStore indexed;
  private List<TpaRequest> scanned;
  private UUID target;
  private UUID sender;

  @Setup
  public void setup() {
    indexed =
        new RequestStore(
            new RequestJournal() {
              @Override
              public void insertRequest(TpaRequest request) {}

              @Override
              public void deleteRequest(String id) {}
            },
            Clock.fixed(Instant.ofEpochMilli(1000), ZoneOffset.UTC));
    scanned = new ArrayList<>();
    target = UUID.randomUUID();
    for (int i = 0; i < size; i++) {
      TpaRequest request =
          new TpaRequest(
              UUID.randomUUID().toString(),
              UUID.randomUUID(),
              "Sender",
              i == 0 ? target : UUID.randomUUID(),
              "Target",
              RequestType.TPA,
              0,
              10000);
      indexed.add(request, true);
      scanned.add(request);
    }
    sender = scanned.getFirst().senderId();
  }

  @Benchmark
  public int indexedIncomingCount() {
    return indexed.incomingCount(target);
  }

  @Benchmark
  public long scannedIncomingCount() {
    return scanned.stream().filter(request -> request.targetId().equals(target)).count();
  }

  @Benchmark
  public Object indexedExpiryNoDueRequests() {
    return indexed.expire(512);
  }

  @Benchmark
  public Object scannedExpiryNoDueRequests() {
    return scanned.stream().filter(request -> request.expiresAt() <= 1000).toList();
  }

  @Benchmark
  public Object indexedOutgoingLookup() {
    return indexed.outgoing(sender);
  }

  @Benchmark
  public Object scannedOutgoingLookup() {
    return scanned.stream().filter(request -> request.senderId().equals(sender)).findFirst();
  }
}
