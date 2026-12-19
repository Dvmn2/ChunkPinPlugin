package net.dvmn2.chunkpinplugin.nms;

import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.chunk.LevelChunk;
import org.bukkit.World;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;

/**
 * Builds and sends vanilla chunk packets to a single player.
 *
 * <p>This is the only class that touches Minecraft internals. It exists because the Paper API cannot send an
 * arbitrary chunk to a player; the exception to the "no NMS" rule is documented in README.md. The packet is built
 * exactly like {@code PlayerChunkSender#sendChunk} does, including the anti-xray decision.
 *
 * <p>Threading: main thread only.
 */
public final class ChunkDelivery {

    /**
     * Sends a loaded chunk to a player without batch framing.
     *
     * <p>Batch start/finish packets are deliberately not sent: the client answers them, and Paper's own chunk sender
     * counts those answers for its pacing.
     *
     * @param player the receiver
     * @param world  the world that contains the chunk
     * @param chunkX chunk X coordinate
     * @param chunkZ chunk Z coordinate
     * @return {@code true} if a packet was sent, {@code false} if the chunk is not loaded
     */
    public boolean send(Player player, World world, int chunkX, int chunkZ) {
        ServerLevel level = ((CraftWorld) world).getHandle();
        LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
        if (chunk == null) {
            return false;
        }
        ServerPlayer handle = ((CraftPlayer) player).getHandle();
        boolean shouldModify = level.chunkPacketBlockController.shouldModify(handle, chunk);
        handle.connection.send(
                new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null, shouldModify));
        return true;
    }
}
