package net.dvmn2.chunkpinplugin;

import net.dvmn2.chunkpinplugin.api.ChunkPinApi;
import net.dvmn2.chunkpinplugin.api.ChunkPos;
import net.dvmn2.chunkpinplugin.api.PinResult;

import java.util.Set;
import java.util.UUID;

/** Implementation of {@link ChunkPinApi} that delegates to {@link ChunkPinManager}. Main thread only. */
public final class ChunkPinApiImpl implements ChunkPinApi {

    private final ChunkPinManager manager;

    public ChunkPinApiImpl(ChunkPinManager manager) {
        this.manager = manager;
    }

    @Override
    public PinResult pin(UUID player, UUID world, int chunkX, int chunkZ) {
        return manager.pin(player, world, chunkX, chunkZ);
    }

    @Override
    public boolean unpin(UUID player, UUID world, int chunkX, int chunkZ) {
        return manager.unpin(player, world, chunkX, chunkZ);
    }

    @Override
    public int clear(UUID player) {
        return manager.clear(player);
    }

    @Override
    public boolean isPinned(UUID player, UUID world, int chunkX, int chunkZ) {
        return manager.isPinned(player, world, chunkX, chunkZ);
    }

    @Override
    public Set<ChunkPos> getPins(UUID player) {
        return manager.getPins(player);
    }
}
