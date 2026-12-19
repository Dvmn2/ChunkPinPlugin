package net.dvmn2.chunkpinplugin.api;

import java.util.Set;
import java.util.UUID;

/**
 * API for other plugins. Obtain with:
 * <pre>
 * ChunkPinApi api = Bukkit.getServicesManager().load(ChunkPinApi.class);
 * </pre>
 * All methods MUST be called from the server main thread. Players are identified by UUID and do not have to be
 * online: pins are stored and delivered when the player joins.
 */
public interface ChunkPinApi {

    /**
     * Pins a chunk for a player.
     *
     * @param player unique id of the player
     * @param world  unique id of the world that contains the chunk
     * @param chunkX chunk X coordinate
     * @param chunkZ chunk Z coordinate
     * @return the outcome; never {@code null}
     */
    PinResult pin(UUID player, UUID world, int chunkX, int chunkZ);

    /**
     * Removes a pin.
     *
     * @param player unique id of the player
     * @param world  unique id of the world that contains the chunk
     * @param chunkX chunk X coordinate
     * @param chunkZ chunk Z coordinate
     * @return {@code true} if the chunk was pinned and is not any more
     */
    boolean unpin(UUID player, UUID world, int chunkX, int chunkZ);

    /**
     * Removes all pins of a player.
     *
     * @param player unique id of the player
     * @return the number of removed pins
     */
    int clear(UUID player);

    /**
     * Checks whether a chunk is pinned for a player.
     *
     * @param player unique id of the player
     * @param world  unique id of the world that contains the chunk
     * @param chunkX chunk X coordinate
     * @param chunkZ chunk Z coordinate
     * @return {@code true} if the chunk is pinned
     */
    boolean isPinned(UUID player, UUID world, int chunkX, int chunkZ);

    /**
     * Returns the pins of a player in the order they were added.
     *
     * @param player unique id of the player
     * @return an unmodifiable copy; empty if the player has no pins
     */
    Set<ChunkPos> getPins(UUID player);
}
