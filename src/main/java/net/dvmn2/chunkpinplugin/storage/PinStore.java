package net.dvmn2.chunkpinplugin.storage;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.dvmn2.chunkpinplugin.api.ChunkPos;
import net.dvmn2.chunkpinplugin.storage.dto.PinEntryDto;
import net.dvmn2.chunkpinplugin.storage.dto.PinFileDto;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Reads and writes {@code pins.json}.
 *
 * <p>Threading: {@link #load()} and {@link #snapshot(Map)} are called on the main thread; {@link #write} may run on
 * any thread and is serialised internally.
 */
public final class PinStore {

    private static final int FORMAT_VERSION = 1;
    private static final long MAX_FILE_BYTES = 64L * 1024L * 1024L;
    private static final int MAX_PINS_PER_PLAYER_IN_FILE = 65_536;

    private final Path file;
    private final Logger log;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();
    private final Object writeLock = new Object();

    public PinStore(Path dataFolder, Logger log) {
        this.file = dataFolder.resolve("pins.json");
        this.log = log;
    }

    /** Loads all pins; a missing or damaged file yields an empty map. */
    public Map<UUID, Set<ChunkPos>> load() {
        Map<UUID, Set<ChunkPos>> result = new LinkedHashMap<>();
        PinFileDto dto = read();
        if (dto == null || dto.players == null) {
            return result;
        }
        if (dto.version > FORMAT_VERSION) {
            log.warning(file.getFileName() + " has format version " + dto.version + ", newer than "
                    + FORMAT_VERSION + "; loading what is understood");
        }
        for (Map.Entry<String, List<PinEntryDto>> entry : dto.players.entrySet()) {
            UUID player = parseUuid(entry.getKey());
            if (player == null) {
                log.warning(file.getFileName() + ": invalid player UUID '" + entry.getKey() + "'; skipped");
                continue;
            }
            Set<ChunkPos> pins = parsePins(entry.getKey(), entry.getValue());
            if (!pins.isEmpty()) {
                result.put(player, pins);
            }
        }
        return result;
    }

    /** Copies the pins into a DTO that is safe to serialise on another thread. */
    public PinFileDto snapshot(Map<UUID, Set<ChunkPos>> pins) {
        PinFileDto dto = new PinFileDto();
        dto.version = FORMAT_VERSION;
        for (Map.Entry<UUID, Set<ChunkPos>> entry : pins.entrySet()) {
            List<PinEntryDto> list = new ArrayList<>(entry.getValue().size());
            for (ChunkPos pos : entry.getValue()) {
                PinEntryDto item = new PinEntryDto();
                item.world = pos.world().toString();
                item.x = pos.chunkX();
                item.z = pos.chunkZ();
                list.add(item);
            }
            dto.players.put(entry.getKey().toString(), list);
        }
        return dto;
    }

    /** Writes the DTO atomically. */
    public void write(PinFileDto dto) throws IOException {
        byte[] bytes = gson.toJson(dto).getBytes(StandardCharsets.UTF_8);
        synchronized (writeLock) {
            writeAtomically(file, bytes);
        }
    }

    private @Nullable PinFileDto read() {
        if (!Files.exists(file)) {
            return null;
        }
        try {
            if (Files.size(file) > MAX_FILE_BYTES) {
                log.warning(file.getFileName() + " is larger than " + MAX_FILE_BYTES + " bytes; ignored");
                return null;
            }
            String text = Files.readString(file, StandardCharsets.UTF_8);
            return gson.fromJson(text, PinFileDto.class);
        } catch (IOException ex) {
            log.warning("Cannot read " + file.getFileName() + ": " + ex.getMessage());
            return null;
        } catch (JsonParseException ex) {
            log.warning(file.getFileName() + " is damaged (" + ex.getMessage() + "); moving it aside");
            moveAside();
            return null;
        }
    }

    private Set<ChunkPos> parsePins(String playerKey, List<PinEntryDto> entries) {
        Set<ChunkPos> pins = new LinkedHashSet<>();
        if (entries == null) {
            return pins;
        }
        for (PinEntryDto item : entries) {
            if (pins.size() >= MAX_PINS_PER_PLAYER_IN_FILE) {
                log.warning(file.getFileName() + ": too many pins for " + playerKey + "; rest skipped");
                break;
            }
            UUID world = item == null ? null : parseUuid(item.world);
            if (world == null) {
                log.warning(file.getFileName() + ": invalid pin entry for " + playerKey + "; skipped");
                continue;
            }
            pins.add(new ChunkPos(world, item.x, item.z));
        }
        return pins;
    }

    private void moveAside() {
        Path damaged = file.resolveSibling(file.getFileName() + ".damaged");
        try {
            Files.move(file, damaged, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            log.warning("Cannot move " + file.getFileName() + " aside: " + ex.getMessage());
        }
    }

    private static @Nullable UUID parseUuid(@Nullable String text) {
        if (text == null) {
            return null;
        }
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static void writeAtomically(Path target, byte[] bytes) throws IOException {
        Files.createDirectories(target.getParent());
        Path tmp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.write(tmp, bytes);
        try {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException ex) {
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
