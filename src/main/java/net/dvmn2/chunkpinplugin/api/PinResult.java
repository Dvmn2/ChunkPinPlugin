package net.dvmn2.chunkpinplugin.api;

/** Outcome of {@link ChunkPinApi#pin(java.util.UUID, java.util.UUID, int, int)}. */
public enum PinResult {
    /** The chunk was pinned. */
    SUCCESS,
    /** The chunk was already pinned for this player. */
    ALREADY_PINNED,
    /** The player already has the maximum number of pins. */
    LIMIT_REACHED,
    /** No loaded world has the given id. */
    WORLD_NOT_FOUND
}
