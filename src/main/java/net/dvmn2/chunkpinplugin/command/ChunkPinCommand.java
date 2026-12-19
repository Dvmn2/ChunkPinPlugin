package net.dvmn2.chunkpinplugin.command;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.PlayerProfileListResolver;
import net.dvmn2.chunkpinplugin.ChunkPinManager;
import net.dvmn2.chunkpinplugin.ChunkPinPlugin;
import net.dvmn2.chunkpinplugin.Lang;
import net.dvmn2.chunkpinplugin.Permissions;
import net.dvmn2.chunkpinplugin.api.ChunkPos;
import net.dvmn2.chunkpinplugin.api.PinResult;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * The {@code /chunkpin} command.
 *
 * <pre>
 * /chunkpin add &lt;player&gt; [&lt;chunkX&gt; &lt;chunkZ&gt; [&lt;world&gt;]]
 * /chunkpin addarea &lt;player&gt; &lt;chunkX1&gt; &lt;chunkZ1&gt; &lt;chunkX2&gt; &lt;chunkZ2&gt; [&lt;world&gt;]
 * /chunkpin remove &lt;player&gt; [&lt;chunkX&gt; &lt;chunkZ&gt; [&lt;world&gt;]]
 * /chunkpin list &lt;player&gt;
 * /chunkpin clear &lt;player&gt;
 * /chunkpin reload
 * </pre>
 *
 * <p>Without coordinates the chunk of the executing player is used. Coordinates are chunk coordinates. From the
 * console the coordinates and the world are mandatory.
 */
public final class ChunkPinCommand {

    private static final String ARG_PLAYER = "player";
    private static final String ARG_X = "chunk-x";
    private static final String ARG_Z = "chunk-z";
    private static final String ARG_X2 = "chunk-x2";
    private static final String ARG_Z2 = "chunk-z2";
    private static final String ARG_WORLD = "world";
    private static final int MAX_LIST_LINES = 20;
    /** Shift that converts a block coordinate to a chunk coordinate. */
    private static final int BLOCK_TO_CHUNK_SHIFT = 4;

    private final ChunkPinPlugin plugin;
    private final ChunkPinManager manager;

    public ChunkPinCommand(ChunkPinPlugin plugin, ChunkPinManager manager) {
        this.plugin = plugin;
        this.manager = manager;
    }

    public LiteralCommandNode<CommandSourceStack> build() {
        return Commands.literal("chunkpin")
                .requires(src -> src.getSender().hasPermission(Permissions.MANAGE)
                        || src.getSender().hasPermission(Permissions.RELOAD))
                .then(Commands.literal("reload")
                        .requires(src -> src.getSender().hasPermission(Permissions.RELOAD))
                        .executes(this::reload))
                .then(Commands.literal("add")
                        .requires(ChunkPinCommand::canManage)
                        .then(Commands.argument(ARG_PLAYER, ArgumentTypes.playerProfiles())
                                .executes(ctx -> add(ctx, here(ctx)))
                                .then(Commands.argument(ARG_X, IntegerArgumentType.integer())
                                        .then(Commands.argument(ARG_Z, IntegerArgumentType.integer())
                                                .executes(ctx -> add(ctx, at(ctx, false)))
                                                .then(Commands.argument(ARG_WORLD, ArgumentTypes.world())
                                                        .executes(ctx -> add(ctx, at(ctx, true))))))))
                .then(Commands.literal("addarea")
                        .requires(ChunkPinCommand::canManage)
                        .then(Commands.argument(ARG_PLAYER, ArgumentTypes.playerProfiles())
                                .then(Commands.argument(ARG_X, IntegerArgumentType.integer())
                                        .then(Commands.argument(ARG_Z, IntegerArgumentType.integer())
                                                .then(Commands.argument(ARG_X2, IntegerArgumentType.integer())
                                                        .then(Commands.argument(ARG_Z2, IntegerArgumentType.integer())
                                                                .executes(ctx -> addArea(ctx, false))
                                                                .then(Commands.argument(ARG_WORLD,
                                                                                ArgumentTypes.world())
                                                                        .executes(ctx -> addArea(ctx, true)))))))))
                .then(Commands.literal("remove")
                        .requires(ChunkPinCommand::canManage)
                        .then(Commands.argument(ARG_PLAYER, ArgumentTypes.playerProfiles())
                                .executes(ctx -> remove(ctx, here(ctx)))
                                .then(Commands.argument(ARG_X, IntegerArgumentType.integer())
                                        .then(Commands.argument(ARG_Z, IntegerArgumentType.integer())
                                                .executes(ctx -> remove(ctx, at(ctx, false)))
                                                .then(Commands.argument(ARG_WORLD, ArgumentTypes.world())
                                                        .executes(ctx -> remove(ctx, at(ctx, true))))))))
                .then(Commands.literal("list")
                        .requires(ChunkPinCommand::canManage)
                        .then(Commands.argument(ARG_PLAYER, ArgumentTypes.playerProfiles())
                                .executes(this::list)))
                .then(Commands.literal("clear")
                        .requires(ChunkPinCommand::canManage)
                        .then(Commands.argument(ARG_PLAYER, ArgumentTypes.playerProfiles())
                                .executes(this::clear)))
                .build();
    }

    private int reload(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        plugin.reloadAll();
        sender.sendMessage(Lang.get(Lang.Key.RELOADED, sender));
        return Command.SINGLE_SUCCESS;
    }

    private int add(CommandContext<CommandSourceStack> ctx, @Nullable ChunkPos pos) {
        CommandSender sender = ctx.getSource().getSender();
        if (pos == null) {
            sender.sendMessage(Lang.get(Lang.Key.NEED_LOCATION, sender));
            return 0;
        }
        int done = 0;
        for (PlayerProfile profile : resolveProfiles(ctx, sender)) {
            UUID id = profile.getId();
            if (id == null) {
                continue;
            }
            PinResult result = manager.pin(id, pos.world(), pos.chunkX(), pos.chunkZ());
            sender.sendMessage(pinMessage(result, sender, profile, pos));
            if (result == PinResult.SUCCESS) {
                done++;
            }
        }
        return done;
    }

    private int addArea(CommandContext<CommandSourceStack> ctx, boolean withWorld) {
        CommandSender sender = ctx.getSource().getSender();
        UUID world = withWorld ? ctx.getArgument(ARG_WORLD, World.class).getUID() : executorWorld(ctx);
        if (world == null) {
            sender.sendMessage(Lang.get(Lang.Key.NEED_LOCATION, sender));
            return 0;
        }
        int x1 = IntegerArgumentType.getInteger(ctx, ARG_X);
        int z1 = IntegerArgumentType.getInteger(ctx, ARG_Z);
        int x2 = IntegerArgumentType.getInteger(ctx, ARG_X2);
        int z2 = IntegerArgumentType.getInteger(ctx, ARG_Z2);
        int minX = Math.min(x1, x2);
        int minZ = Math.min(z1, z2);
        int maxX = Math.max(x1, x2);
        int maxZ = Math.max(z1, z2);
        long cells = ((long) maxX - minX + 1L) * ((long) maxZ - minZ + 1L);
        int total = 0;
        for (PlayerProfile profile : resolveProfiles(ctx, sender)) {
            UUID id = profile.getId();
            if (id == null) {
                continue;
            }
            if (cells > manager.maxPinsPerPlayer()) {
                sender.sendMessage(limitMessage(sender, profile));
                continue;
            }
            AreaOutcome outcome = pinArea(id, world, minX, minZ, maxX, maxZ);
            sender.sendMessage(Lang.get(Lang.Key.AREA_ADDED, sender,
                    Placeholder.unparsed("player", profileName(profile)),
                    Placeholder.unparsed("count", String.valueOf(outcome.added()))));
            if (outcome.stop() == PinResult.LIMIT_REACHED) {
                sender.sendMessage(limitMessage(sender, profile));
            }
            total += outcome.added();
        }
        return total;
    }

    private int remove(CommandContext<CommandSourceStack> ctx, @Nullable ChunkPos pos) {
        CommandSender sender = ctx.getSource().getSender();
        if (pos == null) {
            sender.sendMessage(Lang.get(Lang.Key.NEED_LOCATION, sender));
            return 0;
        }
        int done = 0;
        for (PlayerProfile profile : resolveProfiles(ctx, sender)) {
            UUID id = profile.getId();
            if (id == null) {
                continue;
            }
            boolean removed = manager.unpin(id, pos.world(), pos.chunkX(), pos.chunkZ());
            Lang.Key key = removed ? Lang.Key.PIN_REMOVED : Lang.Key.PIN_NOT_FOUND;
            sender.sendMessage(Lang.get(key, sender, positionResolvers(profile, pos)));
            if (removed) {
                done++;
            }
        }
        return done;
    }

    private int list(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        int shown = 0;
        for (PlayerProfile profile : resolveProfiles(ctx, sender)) {
            UUID id = profile.getId();
            if (id == null) {
                continue;
            }
            sendList(sender, profile, List.copyOf(manager.getPins(id)));
            shown++;
        }
        return shown;
    }

    private int clear(CommandContext<CommandSourceStack> ctx) {
        CommandSender sender = ctx.getSource().getSender();
        int done = 0;
        for (PlayerProfile profile : resolveProfiles(ctx, sender)) {
            UUID id = profile.getId();
            if (id == null) {
                continue;
            }
            int removed = manager.clear(id);
            sender.sendMessage(Lang.get(Lang.Key.CLEARED, sender,
                    Placeholder.unparsed("player", profileName(profile)),
                    Placeholder.unparsed("count", String.valueOf(removed))));
            done++;
        }
        return done;
    }

    private void sendList(CommandSender sender, PlayerProfile profile, List<ChunkPos> pins) {
        String name = profileName(profile);
        if (pins.isEmpty()) {
            sender.sendMessage(Lang.get(Lang.Key.LIST_EMPTY, sender, Placeholder.unparsed("player", name)));
            return;
        }
        sender.sendMessage(Lang.get(Lang.Key.LIST_HEADER, sender,
                Placeholder.unparsed("player", name),
                Placeholder.unparsed("count", String.valueOf(pins.size()))));
        for (ChunkPos pos : pins.subList(0, Math.min(MAX_LIST_LINES, pins.size()))) {
            sender.sendMessage(Lang.get(Lang.Key.LIST_ENTRY, sender,
                    Placeholder.unparsed("world", worldName(pos.world())),
                    Placeholder.unparsed("x", String.valueOf(pos.chunkX())),
                    Placeholder.unparsed("z", String.valueOf(pos.chunkZ()))));
        }
        if (pins.size() > MAX_LIST_LINES) {
            sender.sendMessage(Lang.get(Lang.Key.LIST_MORE, sender,
                    Placeholder.unparsed("count", String.valueOf(pins.size() - MAX_LIST_LINES))));
        }
    }

    private AreaOutcome pinArea(UUID player, UUID world, int minX, int minZ, int maxX, int maxZ) {
        int added = 0;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                PinResult result = manager.pin(player, world, x, z);
                if (result == PinResult.LIMIT_REACHED || result == PinResult.WORLD_NOT_FOUND) {
                    return new AreaOutcome(added, result);
                }
                if (result == PinResult.SUCCESS) {
                    added++;
                }
            }
        }
        return new AreaOutcome(added, PinResult.SUCCESS);
    }

    private Component pinMessage(PinResult result, CommandSender sender, PlayerProfile profile, ChunkPos pos) {
        return switch (result) {
            case SUCCESS -> Lang.get(Lang.Key.PIN_ADDED, sender, positionResolvers(profile, pos));
            case ALREADY_PINNED -> Lang.get(Lang.Key.PIN_ALREADY, sender, positionResolvers(profile, pos));
            case LIMIT_REACHED -> limitMessage(sender, profile);
            case WORLD_NOT_FOUND -> Lang.get(Lang.Key.WORLD_MISSING, sender);
        };
    }

    private Component limitMessage(CommandSender sender, PlayerProfile profile) {
        return Lang.get(Lang.Key.PIN_LIMIT, sender,
                Placeholder.unparsed("player", profileName(profile)),
                Placeholder.unparsed("limit", String.valueOf(manager.maxPinsPerPlayer())));
    }

    private static TagResolver positionResolvers(PlayerProfile profile, ChunkPos pos) {
        return TagResolver.resolver(
                Placeholder.unparsed("player", profileName(profile)),
                Placeholder.unparsed("world", worldName(pos.world())),
                Placeholder.unparsed("x", String.valueOf(pos.chunkX())),
                Placeholder.unparsed("z", String.valueOf(pos.chunkZ())));
    }

    private static boolean canManage(CommandSourceStack src) {
        return src.getSender().hasPermission(Permissions.MANAGE);
    }

    private static @Nullable ChunkPos here(CommandContext<CommandSourceStack> ctx) {
        if (!(ctx.getSource().getExecutor() instanceof Player player)) {
            return null;
        }
        Location location = player.getLocation();
        return new ChunkPos(player.getWorld().getUID(), location.getBlockX() >> BLOCK_TO_CHUNK_SHIFT,
                location.getBlockZ() >> BLOCK_TO_CHUNK_SHIFT);
    }

    private static @Nullable ChunkPos at(CommandContext<CommandSourceStack> ctx, boolean withWorld) {
        UUID world = withWorld ? ctx.getArgument(ARG_WORLD, World.class).getUID() : executorWorld(ctx);
        if (world == null) {
            return null;
        }
        return new ChunkPos(world, IntegerArgumentType.getInteger(ctx, ARG_X),
                IntegerArgumentType.getInteger(ctx, ARG_Z));
    }

    private static @Nullable UUID executorWorld(CommandContext<CommandSourceStack> ctx) {
        return ctx.getSource().getExecutor() instanceof Player player ? player.getWorld().getUID() : null;
    }

    private static List<PlayerProfile> resolveProfiles(CommandContext<CommandSourceStack> ctx, CommandSender sender) {
        try {
            List<PlayerProfile> profiles = List.copyOf(
                    ctx.getArgument(ARG_PLAYER, PlayerProfileListResolver.class).resolve(ctx.getSource()));
            if (profiles.isEmpty()) {
                sender.sendMessage(Lang.get(Lang.Key.NO_PROFILE, sender));
            }
            return profiles;
        } catch (CommandSyntaxException ex) {
            sender.sendMessage(Lang.get(Lang.Key.NO_PROFILE, sender));
            return List.of();
        }
    }

    private static String profileName(PlayerProfile profile) {
        String name = profile.getName();
        return name != null ? name : String.valueOf(profile.getId());
    }

    private static String worldName(UUID id) {
        World world = Bukkit.getWorld(id);
        return world != null ? world.getName() : id.toString();
    }

    private record AreaOutcome(int added, PinResult stop) {
    }
}
