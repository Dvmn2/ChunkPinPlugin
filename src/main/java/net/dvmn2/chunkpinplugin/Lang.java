package net.dvmn2.chunkpinplugin;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/** Localised player-visible messages (MiniMessage). Safe to use from any thread. */
public final class Lang {

    public enum Key {
        NEED_LOCATION,
        NO_PROFILE,
        RELOADED,
        PIN_ADDED,
        PIN_ALREADY,
        PIN_LIMIT,
        WORLD_MISSING,
        AREA_ADDED,
        PIN_REMOVED,
        PIN_NOT_FOUND,
        CLEARED,
        LIST_HEADER,
        LIST_ENTRY,
        LIST_MORE,
        LIST_EMPTY
    }

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static final Map<Key, String> RU = new EnumMap<>(Key.class);
    private static final Map<Key, String> EN = new EnumMap<>(Key.class);

    private static volatile String language = "auto";

    static {
        put(Key.NEED_LOCATION,
                "<red>Укажите координаты чанка и мир: из консоли позиция не определяется.",
                "<red>Specify the chunk coordinates and the world: the console has no position.");
        put(Key.NO_PROFILE,
                "<red>Игрок не найден.",
                "<red>No matching player found.");
        put(Key.RELOADED,
                "<green>Конфигурация перезагружена.",
                "<green>Configuration reloaded.");
        put(Key.PIN_ADDED,
                "<green>Чанк <x>, <z> (<world>) закреплён для <player>.",
                "<green>Pinned chunk <x>, <z> (<world>) for <player>.");
        put(Key.PIN_ALREADY,
                "<gray>Чанк <x>, <z> (<world>) уже закреплён для <player>.",
                "<gray>Chunk <x>, <z> (<world>) is already pinned for <player>.");
        put(Key.PIN_LIMIT,
                "<red>У <player> достигнут лимит закреплённых чанков: <limit>.",
                "<red><player> reached the limit of <limit> pinned chunks.");
        put(Key.WORLD_MISSING,
                "<red>Мир не найден.",
                "<red>World not found.");
        put(Key.AREA_ADDED,
                "<green>Закреплено новых чанков для <player>: <count>.",
                "<green>Pinned <count> new chunk(s) for <player>.");
        put(Key.PIN_REMOVED,
                "<green>Чанк <x>, <z> (<world>) откреплён у <player>.",
                "<green>Unpinned chunk <x>, <z> (<world>) for <player>.");
        put(Key.PIN_NOT_FOUND,
                "<gray>Чанк <x>, <z> (<world>) не закреплён у <player>.",
                "<gray>Chunk <x>, <z> (<world>) is not pinned for <player>.");
        put(Key.CLEARED,
                "<green>Откреплено чанков у <player>: <count>.",
                "<green>Removed <count> pinned chunk(s) of <player>.");
        put(Key.LIST_HEADER,
                "<gold>Закреплённые чанки <player> (<count>):",
                "<gold>Pinned chunks of <player> (<count>):");
        put(Key.LIST_ENTRY,
                "<gray>- <world>: <x>, <z>",
                "<gray>- <world>: <x>, <z>");
        put(Key.LIST_MORE,
                "<gray>... и ещё <count>",
                "<gray>... and <count> more");
        put(Key.LIST_EMPTY,
                "<gray>У <player> нет закреплённых чанков.",
                "<gray><player> has no pinned chunks.");
        verify();
    }

    private Lang() {
    }

    public static void setLanguage(String value) {
        language = value == null || value.isBlank() ? "auto" : value.toLowerCase(Locale.ROOT);
    }

    public static Component get(Key key, CommandSender sender, TagResolver... resolvers) {
        return MM.deserialize(table(sender).get(key), resolvers);
    }

    private static void put(Key key, String ru, String en) {
        RU.put(key, ru);
        EN.put(key, en);
    }

    private static void verify() {
        for (Key key : Key.values()) {
            if (!RU.containsKey(key) || !EN.containsKey(key)) {
                throw new IllegalStateException("Missing translation for " + key);
            }
        }
    }

    private static Map<Key, String> table(CommandSender sender) {
        return switch (language) {
            case "ru" -> RU;
            case "en" -> EN;
            default -> sender instanceof Player player
                    && "ru".equalsIgnoreCase(player.locale().getLanguage()) ? RU : EN;
        };
    }
}
