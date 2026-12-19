# ChunkPinPlugin

Paper plugin that keeps chosen chunks permanently delivered to chosen players, even far beyond the server view
distance.

## Features

- Pin single chunks or rectangular areas to a player; pins are saved and survive restarts.
- Pinned chunks stay on the player's screen when they walk away, up to their own render distance.
- Players with the Voxy client mod keep pinned chunks as distant LODs beyond their render distance.
- Works for offline players: pins are delivered when they join.
- Public API for other plugins.

## Requirements

- Paper 1.21.11, Java 21
- PacketEvents plugin (Spigot build `2.15.0`), required
- Optional on the client: Sodium and Voxy for distant rendering

## Installation

1. Install the PacketEvents plugin and `ChunkPinPlugin-<version>.jar` into the `plugins` folder.
2. Start the server; `plugins/ChunkPinPlugin/config.yml` is created.

## Commands

| Command | Permission | Description |
|---|---|---|
| `/chunkpin add <player> [<chunkX> <chunkZ> [<world>]]` | `chunkpin.manage` | Pin a chunk; without coordinates, your current chunk |
| `/chunkpin addarea <player> <chunkX1> <chunkZ1> <chunkX2> <chunkZ2> [<world>]` | `chunkpin.manage` | Pin a rectangle of chunks |
| `/chunkpin remove <player> [<chunkX> <chunkZ> [<world>]]` | `chunkpin.manage` | Remove a pin |
| `/chunkpin list <player>` | `chunkpin.manage` | List the pins of a player |
| `/chunkpin clear <player>` | `chunkpin.manage` | Remove all pins of a player |
| `/chunkpin reload` | `chunkpin.reload` | Reload `config.yml` |

Coordinates are chunk coordinates (block coordinate divided by 16, rounded down). From the console, coordinates and
the world are required.

## Permissions

| Permission | Default | Description |
|---|---|---|
| `chunkpin.manage` | op | Use `/chunkpin add`, `addarea`, `remove`, `list` and `clear` |
| `chunkpin.reload` | op | Use `/chunkpin reload` |
| `chunkpin.admin` | op | All administrative ChunkPin permissions |

## Configuration

File: `plugins/ChunkPinPlugin/config.yml`

| Key | Type | Default | Range | Description |
|---|---|---|---|---|
| `settings.language` | string | `auto` | `ru`, `en`, `auto` | Message language |
| `settings.max-pins-per-player` | int | `256` | `1..4096` | Maximum pins per player |
| `settings.max-view-radius-chunks` | int | `64` | `2..127` | View radius announced to players with pins, chunks |
| `settings.delivery-interval-ticks` | int | `5` | `1..100` | How often the delivery task runs, ticks |
| `settings.max-chunks-per-run` | int | `2` | `1..32` | Chunks started per player on one run |
| `settings.refresh-interval-seconds` | int | `60` | `0..86400` | Period of repeated sends, seconds; `0` disables |
| `settings.save-interval-seconds` | int | `30` | `5..3600` | How often modified pins are saved, seconds |

Typical setup for a few far-away landmarks:

```yaml
settings:
  language: auto
  max-pins-per-player: 64
  max-view-radius-chunks: 48
  refresh-interval-seconds: 120
```

Every pinned chunk also keeps its eight neighbours delivered, so one pin can mean up to nine chunks sent. A refresh
sends every delivered chunk again, so large pin sets with a short refresh interval cost bandwidth and server time.

## Data

The plugin creates `plugins/ChunkPinPlugin/pins.json`. Back it up by copying the file while the server is stopped
or idle. To reset all pins, stop the server and delete the file.

## Companion mod

None.

## Troubleshooting

- **A pinned chunk is not visible.** Without Voxy it is only visible within the player's own render distance. The
  chunk must also be generated; the plugin never generates chunks.
- **Pinned chunks look outdated.** Block changes arrive with the next refresh. Lower
  `settings.refresh-interval-seconds` or accept the delay.
- **A removed pin still shows as a distant LOD.** Voxy stores what it has seen on the player's computer; the player
  has to clear that world's Voxy data.
- **The plugin does not start.** Check that the PacketEvents plugin is installed and supports Minecraft 1.21.11.
- **The fog is farther than usual for players with pins.** The view radius announced to them is raised on purpose.

## License

All rights reserved.
