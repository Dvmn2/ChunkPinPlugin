package net.dvmn2.chunkpinplugin;

import com.github.retrooper.packetevents.PacketEvents;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.dvmn2.chunkpinplugin.api.ChunkPinApi;
import net.dvmn2.chunkpinplugin.command.ChunkPinCommand;
import net.dvmn2.chunkpinplugin.nms.ChunkDelivery;
import net.dvmn2.chunkpinplugin.packet.ChunkPacketListener;
import net.dvmn2.chunkpinplugin.storage.PinStore;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

/** Composition root of ChunkPinPlugin: wiring, enable and disable order. */
public final class ChunkPinPlugin extends JavaPlugin {

    private volatile ChunkPinSettings settings;
    private ChunkPinManager manager;
    private ChunkPacketListener packetListener;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        reloadSettings();

        PinStore store = new PinStore(getDataFolder().toPath(), getLogger());
        manager = new ChunkPinManager(this, () -> settings, store, new ChunkDelivery());
        manager.load();

        packetListener = new ChunkPacketListener(manager::getSession);
        PacketEvents.getAPI().getEventManager().registerListener(packetListener);
        getServer().getPluginManager().registerEvents(new ChunkPinListener(manager), this);

        ChunkPinCommand command = new ChunkPinCommand(this, manager);
        getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event ->
                event.registrar().register(command.build(), "Manage chunks pinned to players"));

        getServer().getServicesManager()
                .register(ChunkPinApi.class, new ChunkPinApiImpl(manager), this, ServicePriority.Normal);

        manager.start();
        getLogger().info("Enabled with " + manager.totalPins() + " pin(s).");
    }

    @Override
    public void onDisable() {
        if (packetListener != null) {
            PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
        }
        if (manager != null) {
            manager.shutdown();
        }
    }

    /** Re-reads config.yml and rebuilds everything derived from it. */
    public void reloadAll() {
        reloadConfig();
        reloadSettings();
        manager.onSettingsReloaded();
    }

    private void reloadSettings() {
        settings = ChunkPinSettings.parse(getConfig(), getLogger());
        Lang.setLanguage(settings.language());
    }
}
