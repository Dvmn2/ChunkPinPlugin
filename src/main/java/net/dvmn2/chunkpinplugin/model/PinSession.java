package net.dvmn2.chunkpinplugin.model;

import org.jetbrains.annotations.Nullable;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Runtime delivery state of one online player.
 *
 * <p>Threading: fields marked as shared are written by the main thread and read by Netty threads (the packet
 * listener), or the other way round, so they are {@code volatile} immutable snapshots or concurrent collections.
 * Fields marked as main-thread-only MUST NOT be touched from Netty threads.
 *
 * <p>The delivery map stores, per packed chunk key, the epoch millisecond from which the chunk is due for
 * (re)sending. {@link Long#MAX_VALUE} means "in flight or never refresh".
 */
public final class PinSession {

    private final UUID playerId;

    // Shared between the main thread and Netty threads.
    private final ConcurrentMap<Long, Long> deliveries = new ConcurrentHashMap<>();
    private volatile Set<Long> effective = Set.of();
    private volatile int targetRadius;
    private volatile boolean resetRequested;
    private volatile long refreshMs;

    // Main thread only.
    private boolean rebuildRequested = true;
    private @Nullable UUID worldId;
    private int lastSentRadius;
    private long readyAtMs;

    public PinSession(UUID playerId) {
        this.playerId = playerId;
        this.resetRequested = true;
    }

    public UUID playerId() {
        return playerId;
    }

    // ---------- Shared state ----------

    /** Returns the packed keys of every chunk kept delivered: pins plus their eight neighbours. */
    public Set<Long> effective() {
        return effective;
    }

    public void setEffective(Set<Long> keys) {
        this.effective = keys;
    }

    public boolean isEffective(long key) {
        return effective.contains(key);
    }

    /** Returns the view radius to announce to the client, in chunks; 0 means "do not touch the radius". */
    public int targetRadius() {
        return targetRadius;
    }

    public void setTargetRadius(int radius) {
        this.targetRadius = radius;
    }

    /** Called when the client is about to lose its chunks (respawn, world change, join). Any thread. */
    public void onWorldPacket() {
        effective = Set.of();
        deliveries.clear();
        resetRequested = true;
    }

    public void requestReset() {
        resetRequested = true;
    }

    public boolean isResetPending() {
        return resetRequested;
    }

    /** Returns true once per request and clears it. */
    public boolean consumeResetRequest() {
        if (!resetRequested) {
            return false;
        }
        resetRequested = false;
        return true;
    }

    public void setRefreshMs(long refreshMs) {
        this.refreshMs = refreshMs;
    }

    /** Returns the epoch millisecond from which a chunk sent at {@code nowMs} is due again. */
    public long nextRefreshAt(long nowMs) {
        return refreshMs > 0L ? nowMs + refreshMs : Long.MAX_VALUE;
    }

    public boolean isDue(long key, long nowMs) {
        Long next = deliveries.get(key);
        return next == null || next <= nowMs;
    }

    public void putDelivery(long key, long dueAtMs) {
        deliveries.put(key, dueAtMs);
    }

    /** Removes the entry; returns true if one existed. */
    public boolean removeDelivery(long key) {
        return deliveries.remove(key) != null;
    }

    /** Records that the client keeps a chunk the server wanted to forget. Any thread. */
    public void noteHeld(long key, long nowMs) {
        deliveries.put(key, nextRefreshAt(nowMs));
    }

    // ---------- Main-thread state ----------

    public void requestRebuild() {
        rebuildRequested = true;
    }

    /** Returns true once per request and clears it. */
    public boolean consumeRebuildRequest() {
        if (!rebuildRequested) {
            return false;
        }
        rebuildRequested = false;
        return true;
    }

    public @Nullable UUID worldId() {
        return worldId;
    }

    public void setWorldId(@Nullable UUID worldId) {
        this.worldId = worldId;
    }

    /**
     * Returns the radius last announced to the client; {@code 0} if the client radius is not modified. The client
     * keeps its radius across respawns, so a reset does not clear this value.
     */
    public int lastSentRadius() {
        return lastSentRadius;
    }

    public void setLastSentRadius(int radius) {
        this.lastSentRadius = radius;
    }

    public long readyAtMs() {
        return readyAtMs;
    }

    /** Forgets every chunk the client may have lost and delays delivery until {@code readyAtMs}. */
    public void beginReset(long readyAtMs) {
        deliveries.clear();
        worldId = null;
        rebuildRequested = true;
        this.readyAtMs = readyAtMs;
    }
}
