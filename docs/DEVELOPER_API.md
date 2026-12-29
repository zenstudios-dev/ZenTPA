# ZenTPA Developer API

ZenTPA exposes `com.zenstudios.zentpa.api.ZenTpaApi` via Bukkit's `ServicesManager` and ZenLib's `ServiceRegistry`.

## Lookup

```java
ZenTpaApi tpa = Bukkit.getServicesManager().load(ZenTpaApi.class);
if (tpa != null) {
  Collection<TeleportRequestView> incoming = tpa.getIncomingRequests(player.getUniqueId());
  PlayerPreferencesView prefs = tpa.getPreferences(player.getUniqueId());
}
```

## Public Operations

- `sendRequest(Player sender, Player target, RequestDirection direction)`
- `acceptRequest(Player recipient, String senderOrRequestId)`
- `denyRequest(Player recipient, String senderOrRequestId)`
- `cancelRequest(Player sender, String targetOrRequestId)`
- `getIncomingRequests(UUID playerId)` / `getOutgoingRequests(UUID playerId)` (unmodifiable snapshots)
- `getPreferences(UUID playerId)` (immutable view)

## Lifecycle Events (`com.zenstudios.zentpa.api.event`)

- `TeleportRequestCreateEvent` (cancellable)
- `TeleportRequestAcceptEvent` (cancellable)
- `TeleportRequestDenyEvent`
- `TeleportRequestCancelEvent`
- `TeleportRequestExpireEvent`
- `TeleportRequestCompleteEvent`

> **Folia note:** On regionized servers, events may fire from an owning entity or async thread (`event.isAsynchronous()`). Always schedule Bukkit world/entity access through ZenLib's `ZenScheduler`.
