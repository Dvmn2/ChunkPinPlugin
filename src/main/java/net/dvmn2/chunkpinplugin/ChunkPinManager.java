package net.dvmn2.chunkpinplugin;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUnloadChunk;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateViewDistance;
import net.dvmn2.chunkpinplugin.api.ChunkPos;
import net.dvmn2.chunkpinplugin.api.PinResult;
import net.dvmn2.chunkpinplugin.model.PinSession;
import net.dvmn2.chunkpinplugin.nms.ChunkDelivery;
import net.dvmn2.chunkpinplugin.storage.PinStore;
import net.dvmn2.chunkpinplugin.storage.dto.PinFileDto;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;
import java.util.logging.Level;

/**
 * Owns the pins of all players and delivers pinned chunks to online players.
 *
 * <p>Every pin keeps its eight neighbours delivered as well: Sodium treats a chunk as ready only when the chunk and
 * all eight neighbours are present, and Voxy ingests chunks at that moment.
 *
 * <p>Threading: all methods except {@link #getSession(UUID)} MUST be called from the main thread.
 * {@link #getSession(UUID)} is safe from any thread. Disk writes run asynchronously from snapshots.
 */
public final class ChunkPinManager {

    private static final long TICKS_PER_SECOND = 20L;
    private static final long MILLIS_PER_SECOND = 1000L;
    /** Delay after a respawn or world change before delivery resumes, milliseconds. */
    private static final long RESET_GRACE_MS = 2000L;
    /** Delay before retrying a chunk that is not generated, milliseconds. */
    private static final long NOT_GENERATED_RETRY_MS = 60_000L;
    /** Delay before retrying a chunk whose send failed, milliseconds. */
    private static final long SEND_FAILURE_RETRY_MS = 10_000L;
    private static final int NEIGHBOUR_RING = 1;
    /** Shift that converts a block coordinate to a chunk coordinate. */
    private static final int BLOCK_TO_CHUNK_SHIFT = 4;
    /** Bit offset of the Z coordinate inside a packed chunk key. */
    private static final int KEY_Z_SHIFT = 32;

    private final JavaPlugin plugin;
    private final Supplier<ChunkPinSettings> settings;
    private final PinStore store;
    private final ChunkDelivery delivery;
    private final Map<UUID, Set<ChunkPos>> pins = new HashMap<>();
    private final ConcurrentMap<UUID, PinSession> sessions = new ConcurrentHashMap<>();

    private @Nullable BukkitTask deliveryTask;
    private @Nullable BukkitTask saveTask;
    private boolean dirty;

    public ChunkPinManager(JavaPlugin plugin, Supplier<ChunkPinSettings> settings, PinStore store,
            ChunkDelivery delivery) {
        this.plugin = plugin;
        this.settings = settings;
        this.store = store;
        this.delivery = delivery;
    }

    // ---------- Lifecycle ----------

    /** Loads pins and creates sessions for players that are already online. */
    public void load() {
        pins.putAll(store.load());
        for (Player player : Bukkit.getOnlinePlayers()) {
            onJoin(player);
        }
    }

    /** Starts the delivery and save tasks. */
    public void start() {
        scheduleTasks();
    }

    /** Cancels tasks and writes the pins synchronously. */
    public void shutdown() {
        cancelTasks();
        try {
            store.write(store.snapshot(pins));
        } catch (IOException ex) {
            plugin.getLogger().log(Level.SEVERE, "Cannot save pins.json", ex);
        }
        sessions.clear();
    }

    public void onSettingsReloaded() {
        scheduleTasks();
    }

    public void onJoin(Player player) {
        PinSession session = sessions.computeIfAbsent(player.getUniqueId(), PinSession::new);
        session.requestReset();
    }

    public void onQuit(Player player) {
        sessions.remove(player.getUniqueId());
    }

    /** Returns the session of an online player, or {@code null}. Safe from any thread. */
    public @Nullable PinSession getSession(UUID playerId) {
        return sessions.get(playerId);
    }

    // ---------- Pins ----------

    public PinResult pin(UUID player, UUID world, int chunkX, int chunkZ) {
        if (Bukkit.getWorld(world) == null) {
            return PinResult.WORLD_NOT_FOUND;
        }
        ChunkPos pos = new ChunkPos(world, chunkX, chunkZ);
        Set<ChunkPos> owned = pins.get(player);
        if (owned != null && owned.contains(pos)) {
            return PinResult.ALREADY_PINNED;
        }
        if (owned != null && owned.size() >= settings.get().maxPinsPerPlayer()) {
            return PinResult.LIMIT_REACHED;
        }
        pins.computeIfAbsent(player, key -> new LinkedHashSet<>()).add(pos);
        markChanged(player);
        return PinResult.SUCCESS;
    }

    public boolean unpin(UUID player, UUID world, int chunkX, int chunkZ) {
        Set<ChunkPos> owned = pins.get(player);
        if (owned == null || !owned.remove(new ChunkPos(world, chunkX, chunkZ))) {
            return false;
        }
        if (owned.isEmpty()) {
            pins.remove(player);
        }
        markChanged(player);
        return true;
    }

    public int clear(UUID player) {
        Set<ChunkPos> owned = pins.remove(player);
        if (owned == null) {
            return 0;
        }
        markChanged(player);
        return owned.size();
    }

    public boolean isPinned(UUID player, UUID world, int chunkX, int chunkZ) {
        Set<ChunkPos> owned = pins.get(player);
        return owned != null && owned.contains(new ChunkPos(world, chunkX, chunkZ));
    }

    public Set<ChunkPos> getPins(UUID player) {
        Set<ChunkPos> owned = pins.get(player);
        if (owned == null) {
            return Set.of();
        }
        return Collections.unmodifiableSet(new LinkedHashSet<>(owned));
    }

    public int maxPinsPerPlayer() {
        return settings.get().maxPinsPerPlayer();
    }

    /** Returns the number of pins of all players. */
    public int totalPins() {
        int total = 0;
        for (Set<ChunkPos> owned : pins.values()) {
            total += owned.size();
        }
        return total;
    }

    // ---------- Delivery ----------

    private void runDelivery() {
        ChunkPinSettings cfg = settings.get();
        long now = System.currentTimeMillis();
        for (PinSession session : sessions.values()) {
            Player player = Bukkit.getPlayer(session.playerId());
            if (player != null && player.isOnline()) {
                deliver(player, session, cfg, now);
            }
        }
    }

    private void deliver(Player player, PinSession session, ChunkPinSettings cfg, long now) {
        session.setRefreshMs(cfg.refreshIntervalSeconds() * MILLIS_PER_SECOND);
        if (session.consumeResetRequest()) {
            session.beginReset(now + RESET_GRACE_MS);
        }
        UUID worldId = player.getWorld().getUID();
        if (session.consumeRebuildRequest() || !worldId.equals(session.worldId())) {
            rebuildEffective(player, session, worldId);
        }
        if (now < session.readyAtMs()) {
            return;
        }
        Set<Long> effective = session.effective();
        if (effective.isEmpty()) {
            restoreRadius(player, session);
            return;
        }
        int radius = Math.max(cfg.maxViewRadiusChunks(), player.getSendViewDistance());
        announceRadius(player, session, radius);
        Location location = player.getLocation();
        int centerX = location.getBlockX() >> BLOCK_TO_CHUNK_SHIFT;
        int centerZ = location.getBlockZ() >> BLOCK_TO_CHUNK_SHIFT;
        if (!player.isChunkSent(Chunk.getChunkKey(centerX, centerZ))) {
            return;
        }
        List<Candidate> due = collectDue(player, session, effective, centerX, centerZ, radius, now);
        int budget = cfg.maxChunksPerRun();
        for (Candidate candidate : due) {
            if (budget-- <= 0) {
                break;
            }
            request(player, session, worldId, candidate.key());
        }
    }

    private List<Candidate> collectDue(Player player, PinSession session, Set<Long> effective, int centerX,
            int centerZ, int radius, long now) {
        List<Candidate> due = new ArrayList<>();
        for (long key : effective) {
            int distance = Math.max(Math.abs(chunkX(key) - centerX), Math.abs(chunkZ(key) - centerZ));
            if (distance > radius || !session.isDue(key, now) || player.isChunkSent(key)) {
                continue;
            }
            due.add(new Candidate(key, distance));
        }
        due.sort(Comparator.comparingInt(Candidate::distance));
        return due;
    }

    private void request(Player player, PinSession session, UUID worldId, long key) {
        World world = player.getWorld();
        UUID playerId = player.getUniqueId();
        int chunkX = chunkX(key);
        int chunkZ = chunkZ(key);
        session.putDelivery(key, Long.MAX_VALUE);
        world.getChunkAtAsync(chunkX, chunkZ, false).whenComplete((chunk, error) ->
                runOnMain(() -> complete(playerId, worldId, key, chunk != null, error == null)));
    }

    private void complete(UUID playerId, UUID worldId, long key, boolean generated, boolean succeeded) {
        Player player = Bukkit.getPlayer(playerId);
        PinSession session = sessions.get(playerId);
        if (player == null || session == null) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean stale = !session.isEffective(key) || !worldId.equals(player.getWorld().getUID())
                || session.isResetPending() || now < session.readyAtMs();
        if (stale) {
            session.removeDelivery(key);
            return;
        }
        if (!succeeded || !generated) {
            session.putDelivery(key, now + (succeeded ? NOT_GENERATED_RETRY_MS : SEND_FAILURE_RETRY_MS));
            return;
        }
        boolean sent = delivery.send(player, player.getWorld(), chunkX(key), chunkZ(key));
        session.putDelivery(key, sent ? session.nextRefreshAt(now) : now + SEND_FAILURE_RETRY_MS);
    }

    private void rebuildEffective(Player player, PinSession session, UUID worldId) {
        Set<Long> previous = session.effective();
        Set<Long> next = new HashSet<>();
        Set<ChunkPos> owned = pins.get(player.getUniqueId());
        if (owned != null) {
            for (ChunkPos pos : owned) {
                if (pos.world().equals(worldId)) {
                    addWithNeighbours(next, pos);
                }
            }
        }
        session.setWorldId(worldId);
        session.setEffective(Set.copyOf(next));
        for (long key : previous) {
            if (!next.contains(key)) {
                forget(player, session, key);
            }
        }
    }

    private void forget(Player player, PinSession session, long key) {
        if (!session.removeDelivery(key) || player.isChunkSent(key)) {
            return;
        }
        PacketEvents.getAPI().getPlayerManager()
                .sendPacket(player, new WrapperPlayServerUnloadChunk(chunkX(key), chunkZ(key)));
    }

    private void announceRadius(Player player, PinSession session, int radius) {
        session.setTargetRadius(radius);
        if (session.lastSentRadius() == radius) {
            return;
        }
        PacketEvents.getAPI().getPlayerManager().sendPacket(player, new WrapperPlayServerUpdateViewDistance(radius));
        session.setLastSentRadius(radius);
    }

    private void restoreRadius(Player player, PinSession session) {
        session.setTargetRadius(0);
        if (session.lastSentRadius() == 0) {
            return;
        }
        PacketEvents.getAPI().getPlayerManager()
                .sendPacket(player, new WrapperPlayServerUpdateViewDistance(player.getSendViewDistance()));
        session.setLastSentRadius(0);
    }

    // ---------- Persistence and tasks ----------

    private void markChanged(UUID player) {
        dirty = true;
        PinSession session = sessions.get(player);
        if (session != null) {
            session.requestRebuild();
        }
    }

    private void saveIfDirty() {
        if (!dirty) {
            return;
        }
        dirty = false;
        PinFileDto snapshot = store.snapshot(pins);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                store.write(snapshot);
            } catch (IOException ex) {
                plugin.getLogger().log(Level.SEVERE, "Cannot save pins.json", ex);
            }
        });
    }

    private void scheduleTasks() {
        cancelTasks();
        ChunkPinSettings cfg = settings.get();
        long deliveryPeriod = cfg.deliveryIntervalTicks();
        long savePeriod = cfg.saveIntervalSeconds() * TICKS_PER_SECOND;
        deliveryTask = Bukkit.getScheduler().runTaskTimer(plugin, this::runDelivery, deliveryPeriod, deliveryPeriod);
        saveTask = Bukkit.getScheduler().runTaskTimer(plugin, this::saveIfDirty, savePeriod, savePeriod);
    }

    private void cancelTasks() {
        if (deliveryTask != null) {
            deliveryTask.cancel();
            deliveryTask = null;
        }
        if (saveTask != null) {
            saveTask.cancel();
            saveTask = null;
        }
    }

    private void runOnMain(Runnable task) {
        if (Bukkit.isPrimaryThread()) {
            task.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, task);
        }
    }

    private static void addWithNeighbours(Set<Long> target, ChunkPos pos) {
        for (int dx = -NEIGHBOUR_RING; dx <= NEIGHBOUR_RING; dx++) {
            for (int dz = -NEIGHBOUR_RING; dz <= NEIGHBOUR_RING; dz++) {
                target.add(Chunk.getChunkKey(pos.chunkX() + dx, pos.chunkZ() + dz));
            }
        }
    }

    private static int chunkX(long key) {
        return (int) key;
    }

    private static int chunkZ(long key) {
        return (int) (key >> KEY_Z_SHIFT);
    }

    private record Candidate(long key, int distance) {
    }
}
