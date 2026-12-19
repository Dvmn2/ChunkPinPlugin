package net.dvmn2.chunkpinplugin;

import org.bukkit.configuration.ConfigurationSection;

import java.util.logging.Logger;

/**
 * Immutable snapshot of {@code config.yml}.
 *
 * @param language               message language: {@code ru}, {@code en} or {@code auto}
 * @param maxPinsPerPlayer       maximum number of pins per player
 * @param maxViewRadiusChunks    view radius announced to players that have pins, chunks
 * @param deliveryIntervalTicks  period of the delivery task, ticks
 * @param maxChunksPerRun        maximum chunks started per player on one delivery run
 * @param refreshIntervalSeconds period between repeated sends of one chunk, seconds; 0 disables refreshing
 * @param saveIntervalSeconds    period between writes of modified pins, seconds
 */
public record ChunkPinSettings(
        String language,
        int maxPinsPerPlayer,
        int maxViewRadiusChunks,
        int deliveryIntervalTicks,
        int maxChunksPerRun,
        int refreshIntervalSeconds,
        int saveIntervalSeconds) {

    private static final String ROOT = "settings.";

    private static final int DEFAULT_MAX_PINS = 256;
    private static final int MAX_PINS_LIMIT = 4096;
    private static final int DEFAULT_VIEW_RADIUS = 64;
    private static final int MIN_VIEW_RADIUS = 2;
    private static final int MAX_VIEW_RADIUS = 127;
    private static final int DEFAULT_INTERVAL_TICKS = 5;
    private static final int MAX_INTERVAL_TICKS = 100;
    private static final int DEFAULT_CHUNKS_PER_RUN = 2;
    private static final int MAX_CHUNKS_PER_RUN = 32;
    private static final int DEFAULT_REFRESH_SECONDS = 60;
    private static final int MAX_REFRESH_SECONDS = 86_400;
    private static final int DEFAULT_SAVE_SECONDS = 30;
    private static final int MIN_SAVE_SECONDS = 5;
    private static final int MAX_SAVE_SECONDS = 3600;

    public static ChunkPinSettings parse(ConfigurationSection config, Logger log) {
        return new ChunkPinSettings(
                config.getString(ROOT + "language", "auto"),
                readInt(config, log, "max-pins-per-player", DEFAULT_MAX_PINS, 1, MAX_PINS_LIMIT),
                readInt(config, log, "max-view-radius-chunks", DEFAULT_VIEW_RADIUS, MIN_VIEW_RADIUS,
                        MAX_VIEW_RADIUS),
                readInt(config, log, "delivery-interval-ticks", DEFAULT_INTERVAL_TICKS, 1, MAX_INTERVAL_TICKS),
                readInt(config, log, "max-chunks-per-run", DEFAULT_CHUNKS_PER_RUN, 1, MAX_CHUNKS_PER_RUN),
                readInt(config, log, "refresh-interval-seconds", DEFAULT_REFRESH_SECONDS, 0,
                        MAX_REFRESH_SECONDS),
                readInt(config, log, "save-interval-seconds", DEFAULT_SAVE_SECONDS, MIN_SAVE_SECONDS,
                        MAX_SAVE_SECONDS));
    }

    private static int readInt(ConfigurationSection config, Logger log, String key, int fallback, int min, int max) {
        int value = config.getInt(ROOT + key, fallback);
        if (value < min || value > max) {
            log.warning("settings." + key + " must be in " + min + ".." + max + ", got " + value
                    + "; using " + fallback);
            return fallback;
        }
        return value;
    }
}
