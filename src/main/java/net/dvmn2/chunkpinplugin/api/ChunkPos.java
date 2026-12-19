package net.dvmn2.chunkpinplugin.api;

import org.bukkit.Chunk;

import java.util.Objects;
import java.util.UUID;

/**
 * Position of a chunk in a world.
 *
 * @param world  unique id of the world
 * @param chunkX chunk X coordinate (block X shifted right by 4)
 * @param chunkZ chunk Z coordinate (block Z shifted right by 4)
 */
public record ChunkPos(UUID world, int chunkX, int chunkZ) {

    public ChunkPos {
        Objects.requireNonNull(world, "world");
    }

    /** Returns the packed key of this chunk, as produced by {@link Chunk#getChunkKey(int, int)}. */
    public long key() {
        return Chunk.getChunkKey(chunkX, chunkZ);
    }
}
