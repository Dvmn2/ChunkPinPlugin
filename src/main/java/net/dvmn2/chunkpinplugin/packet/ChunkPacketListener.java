package net.dvmn2.chunkpinplugin.packet;

import com.github.retrooper.packetevents.event.PacketListenerAbstract;
import com.github.retrooper.packetevents.event.PacketListenerPriority;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUnloadChunk;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerUpdateViewDistance;
import net.dvmn2.chunkpinplugin.model.PinSession;
import org.bukkit.Chunk;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.function.Function;

/**
 * Outgoing packet interceptor.
 *
 * <ul>
 *   <li>{@code UNLOAD_CHUNK}: cancelled for chunks that are kept delivered, so the client keeps them.</li>
 *   <li>{@code UPDATE_VIEW_DISTANCE}: the radius is raised to the session's target radius, so the client accepts
 *       chunks outside the server view distance.</li>
 *   <li>{@code RESPAWN} and {@code JOIN_GAME}: the client is about to drop its chunks, so the session is reset.</li>
 * </ul>
 *
 * <p>Threading: runs on Netty threads. It only reads volatile snapshots and concurrent collections of
 * {@link PinSession} and never calls the Bukkit API.
 */
public final class ChunkPacketListener extends PacketListenerAbstract {

    /** Session lookup by player id; returns {@code null} when the player has no session. */
    private final Function<UUID, PinSession> sessions;

    public ChunkPacketListener(Function<UUID, PinSession> sessions) {
        super(PacketListenerPriority.NORMAL);
        this.sessions = sessions;
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        PacketTypeCommon type = event.getPacketType();
        if (type == PacketType.Play.Server.UNLOAD_CHUNK) {
            handleUnload(event);
        } else if (type == PacketType.Play.Server.UPDATE_VIEW_DISTANCE) {
            handleViewDistance(event);
        } else if (type == PacketType.Play.Server.RESPAWN || type == PacketType.Play.Server.JOIN_GAME) {
            handleWorldPacket(event);
        }
    }

    private void handleUnload(PacketSendEvent event) {
        PinSession session = sessionOf(event);
        if (session == null) {
            return;
        }
        WrapperPlayServerUnloadChunk packet = new WrapperPlayServerUnloadChunk(event);
        long key = Chunk.getChunkKey(packet.getChunkX(), packet.getChunkZ());
        if (!session.isEffective(key)) {
            return;
        }
        event.setCancelled(true);
        session.noteHeld(key, System.currentTimeMillis());
    }

    private void handleViewDistance(PacketSendEvent event) {
        PinSession session = sessionOf(event);
        if (session == null) {
            return;
        }
        int target = session.targetRadius();
        if (target <= 0) {
            return;
        }
        WrapperPlayServerUpdateViewDistance packet = new WrapperPlayServerUpdateViewDistance(event);
        if (packet.getViewDistance() < target) {
            packet.setViewDistance(target);
            event.markForReEncode(true);
        }
    }

    private void handleWorldPacket(PacketSendEvent event) {
        PinSession session = sessionOf(event);
        if (session != null) {
            session.onWorldPacket();
        }
    }

    private @Nullable PinSession sessionOf(PacketSendEvent event) {
        UUID id = event.getUser().getUUID();
        return id == null ? null : sessions.apply(id);
    }
}
