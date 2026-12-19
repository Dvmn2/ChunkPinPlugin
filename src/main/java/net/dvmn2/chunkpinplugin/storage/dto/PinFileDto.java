package net.dvmn2.chunkpinplugin.storage.dto;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Root of {@code pins.json}.
 *
 * <pre>
 * {
 *   "version": 1,
 *   "players": {
 *     "&lt;player uuid&gt;": [ { "world": "&lt;world uuid&gt;", "x": 0, "z": 0 } ]
 *   }
 * }
 * </pre>
 */
public final class PinFileDto {

    public int version;
    public Map<String, List<PinEntryDto>> players = new LinkedHashMap<>();
}
