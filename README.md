# ChunkPinPlugin

Paper plugin that keeps chosen chunks delivered to chosen players, beyond the server view distance. Type: Paper plugin.
Companion client mod: none.

## Requirements

- Minecraft 1.21.11, Paper, Java 21
- PacketEvents (Spigot build `2.15.0`) installed as a plugin; `depend: [ packetevents ]`

## Build and run

```bash
./gradlew build      # build/libs/ChunkPinPlugin-<version>.jar
./gradlew runServer  # Paper 1.21.11 test server (install the PacketEvents plugin jar into run/plugins first)
```

If the Gradle wrapper is missing, create it once with `gradle wrapper`. The build uses `paperweight-userdev`
(Mojang-mapped output, see Conventions and constraints).

## Architecture

| Class | Responsibility |
|---|---|
| `ChunkPinPlugin` | composition root: wiring, enable/disable order, reload |
| `ChunkPinSettings` | immutable snapshot of `config.yml` |
| `ChunkPinManager` | owns pins and sessions; delivery and save tasks; main thread only |
| `ChunkPinListener` | creates and removes player sessions on join and quit |
| `ChunkPinApiImpl` | `ChunkPinApi` implementation, delegates to the manager |
| `Lang`, `Permissions` | localisation (RU/EN, MiniMessage) and permission constants |
| `api/` | public API: `ChunkPinApi`, `ChunkPos`, `PinResult` |
| `command/ChunkPinCommand` | Brigadier tree of `/chunkpin` |
| `model/PinSession` | per-player runtime state shared with Netty threads |
| `packet/ChunkPacketListener` | PacketEvents interceptor: keeps chunks, raises the radius, resets on respawn |
| `nms/ChunkDelivery` | the only class that touches Minecraft internals; builds and sends the chunk packet |
| `storage/PinStore`, `storage/dto/*` | `pins.json` reading and atomic writing |

Threading: all Bukkit API calls and NMS calls run on the main thread. `ChunkPacketListener` runs on Netty threads and
only reads volatile snapshots and concurrent maps of `PinSession`. Disk writes run asynchronously from a snapshot;
`onDisable` writes synchronously.

Lifecycle: `onEnable` saves the default config, parses settings, creates the store and manager, loads pins, registers
the packet listener, the Bukkit listener, the command and the API service, then starts the periodic tasks.
`onDisable` unregisters the packet listener, cancels tasks and writes `pins.json`.

How delivery works:

1. Every pin expands to a 3x3 block of chunks (the pin and its eight neighbours). Sodium treats a chunk as ready only
   when the chunk and all eight neighbours are present, and Voxy ingests a chunk at that moment, so a lone chunk would
   be neither rendered nor ingested.
2. A player with pins in the current world gets a larger view radius (`UPDATE_VIEW_DISTANCE`), so the client accepts
   chunks outside the server view distance. The client stores chunks within `radius + 3` of its centre.
3. Every `settings.delivery-interval-ticks` the manager picks due chunks within the radius, nearest first, loads them
   asynchronously without generating, and sends the vanilla chunk packet (`ChunkDelivery`).
4. `UNLOAD_CHUNK` packets for these chunks are cancelled, so the client keeps them.
5. `RESPAWN` and `JOIN_GAME` reset the session: the client loses its chunks, delivery resumes after a short grace
   period once the chunk the player stands in has been sent by Paper.
6. Chunks are sent again every `settings.refresh-interval-seconds` to pick up block changes.

## Public API

```java
ChunkPinApi api = Bukkit.getServicesManager().load(ChunkPinApi.class);
PinResult result = api.pin(playerId, worldId, chunkX, chunkZ);
```

| Method | Description |
|---|---|
| `PinResult pin(UUID player, UUID world, int chunkX, int chunkZ)` | pin a chunk |
| `boolean unpin(UUID player, UUID world, int chunkX, int chunkZ)` | remove a pin |
| `int clear(UUID player)` | remove all pins of a player, returns the count |
| `boolean isPinned(UUID player, UUID world, int chunkX, int chunkZ)` | check a pin |
| `Set<ChunkPos> getPins(UUID player)` | unmodifiable copy in insertion order |

All methods MUST be called from the main thread. Players do not have to be online. Events: None.

## Protocol

None. The plugin sends only vanilla packets and has no companion mod.

## Data and files

`plugins/ChunkPinPlugin/pins.json`, format version `1`:

```json
{
  "version": 1,
  "players": {
    "00000000-0000-0000-0000-000000000000": [
      { "world": "00000000-0000-0000-0000-000000000001", "x": 10, "z": -4 }
    ]
  }
}
```

Unknown fields are ignored. Invalid entries are skipped with a warning. A file that cannot be parsed is renamed to
`pins.json.damaged`. Writes are atomic (temporary file, then move).

## Conventions and constraints

- Exceptions to STYLE.md, accepted for this project: NMS in `nms/ChunkDelivery` (§1.1, §9.5) and the PacketEvents
  dependency (§1.1). The Paper API cannot send an arbitrary chunk to a player. NMS stays isolated in one class.
- `paperweight-userdev` replaces the plain `paper-api` dependency; `ReobfArtifactConfiguration.MOJANG_PRODUCTION`
  produces a Mojang-mapped jar, which is what Paper 1.21.11 runs.
- Chunk batch packets (`ChunkBatchStart/Finished`) are not sent on purpose: the client answers them and Paper's own
  chunk sender counts those answers for its pacing.
- A pinned chunk is only shown by a vanilla client within the client's render distance, because the effective render
  distance is `min(client setting, announced radius)`. Voxy keeps ingested chunks as LODs beyond that.
- Chunks are never generated. Pins on ungenerated chunks are retried every 60 seconds.
- Pins are not removed from the client's Voxy cache; `unpin` only sends `UNLOAD_CHUNK`.
- Entities in pinned chunks are not sent. Block changes arrive only with a refresh.
- The build was not compiled when this project was written (no Paper or PacketEvents jars were available); Java
  syntax was checked with `javac`, and the Paper, PacketEvents and Sodium behaviour was verified against decompiled
  sources only. Test on a real server and client before use.

## License

All rights reserved.
