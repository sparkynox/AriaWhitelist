package com.sparkynox.ariawhitelist.command;

import com.sparkynox.ariawhitelist.AriaWhitelistPlugin;
import com.sparkynox.ariawhitelist.service.WhitelistService;
import com.sparkynox.ariawhitelist.storage.WhitelistEntry;
import com.sparkynox.ariawhitelist.storage.WhitelistStorage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * In-game and console administration command (/ariawl) for AriaWhitelist.
 */
public class AriaWLCommand implements CommandExecutor, TabCompleter {

    private static final List<String> SUBCOMMANDS = List.of("status", "reload", "list", "info", "remove", "setchannel");
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());

    private final AriaWhitelistPlugin plugin;
    private final WhitelistStorage storage;
    private final WhitelistService whitelistService;

    public AriaWLCommand(AriaWhitelistPlugin plugin, WhitelistStorage storage, WhitelistService whitelistService) {
        this.plugin = plugin;
        this.storage = storage;
        this.whitelistService = whitelistService;
    }

    @Override
    public boolean onCommand(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String label,
            @NotNull String[] args
    ) {
        if (!sender.hasPermission("ariawhitelist.admin")) {
            sender.sendMessage(prefix().append(Component.text("You do not have permission to use this command.", NamedTextColor.RED)));
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender, label);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "status" -> handleStatus(sender);
            case "reload" -> handleReload(sender);
            case "list" -> handleList(sender);
            case "info" -> handleInfo(sender, args);
            case "remove" -> handleRemove(sender, args);
            case "setchannel" -> handleSetChannel(sender, args);
            default -> sendHelp(sender, label);
        }
        return true;
    }

    private void handleStatus(CommandSender sender) {
        String channelId = storage.getChannelId();
        int maxPerUser = Math.max(1, plugin.getConfig().getInt("whitelist.max-per-user", 1));
        boolean adminUnlimited = plugin.getConfig().getBoolean("whitelist.admin-unlimited", true);

        sender.sendMessage(prefix().append(Component.text("Status Summary:", NamedTextColor.AQUA)));
        sender.sendMessage(Component.text("  Bot: ", NamedTextColor.GRAY)
                .append(Component.text(plugin.getDiscordBotService().getStatusText(),
                        plugin.getDiscordBotService().isConnected() ? NamedTextColor.GREEN : NamedTextColor.YELLOW)));
        sender.sendMessage(Component.text("  Selected Channel ID: ", NamedTextColor.GRAY)
                .append(Component.text(channelId.isEmpty() ? "Not set (use /setchannel in Discord)" : channelId, NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("  Whitelisted Entries: ", NamedTextColor.GRAY)
                .append(Component.text(String.valueOf(storage.getTotalCount()), NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("  Limits: ", NamedTextColor.GRAY)
                .append(Component.text("Members=" + maxPerUser + ", Admins=" + (adminUnlimited ? "Unlimited" : maxPerUser), NamedTextColor.WHITE)));
    }

    private void handleReload(CommandSender sender) {
        plugin.reloadPlugin();
        sender.sendMessage(prefix().append(Component.text("Configuration and data reloaded successfully.", NamedTextColor.GREEN)));
    }

    private void handleList(CommandSender sender) {
        List<WhitelistEntry> entries = storage.getAllEntries();
        if (entries.isEmpty()) {
            sender.sendMessage(prefix().append(Component.text("No players have been whitelisted through AriaWhitelist yet.", NamedTextColor.YELLOW)));
            return;
        }

        sender.sendMessage(prefix().append(Component.text("Whitelisted Players (" + entries.size() + "):", NamedTextColor.AQUA)));
        int limit = Math.min(entries.size(), 25);
        for (int i = 0; i < limit; i++) {
            WhitelistEntry entry = entries.get(i);
            sender.sendMessage(Component.text("  - ", NamedTextColor.DARK_GRAY)
                    .append(Component.text(entry.username(), NamedTextColor.WHITE))
                    .append(Component.text(" by ", NamedTextColor.GRAY))
                    .append(Component.text(entry.discordName(), NamedTextColor.AQUA)));
        }
        if (entries.size() > limit) {
            sender.sendMessage(Component.text("  ... and " + (entries.size() - limit) + " more.", NamedTextColor.GRAY));
        }
    }

    private void handleInfo(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(prefix().append(Component.text("Usage: /ariawl info <player>", NamedTextColor.RED)));
            return;
        }
        String playerName = args[1];
        Optional<WhitelistEntry> entryOpt = storage.getByUsername(playerName);
        if (entryOpt.isEmpty()) {
            sender.sendMessage(prefix().append(Component.text("No AriaWhitelist record found for '" + playerName + "'.", NamedTextColor.YELLOW)));
            return;
        }

        WhitelistEntry entry = entryOpt.get();
        String when = entry.timestamp() > 0 ? TIME_FORMAT.format(Instant.ofEpochMilli(entry.timestamp())) : "Unknown";
        sender.sendMessage(prefix().append(Component.text("Info for " + entry.username() + ":", NamedTextColor.AQUA)));
        sender.sendMessage(Component.text("  Added by: ", NamedTextColor.GRAY)
                .append(Component.text(entry.discordName() + " (" + entry.discordId() + ")", NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("  UUID: ", NamedTextColor.GRAY)
                .append(Component.text(entry.uuid(), NamedTextColor.WHITE)));
        sender.sendMessage(Component.text("  Date: ", NamedTextColor.GRAY)
                .append(Component.text(when, NamedTextColor.WHITE)));
    }

    private void handleRemove(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(prefix().append(Component.text("Usage: /ariawl remove <player>", NamedTextColor.RED)));
            return;
        }
        String playerName = args[1];
        whitelistService.unwhitelistPlayer(playerName).whenComplete((removedOpt, err) -> {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (err != null) {
                    sender.sendMessage(prefix().append(Component.text("Failed to remove '" + playerName + "' due to a server error.", NamedTextColor.RED)));
                } else if (removedOpt.isPresent()) {
                    sender.sendMessage(prefix().append(Component.text("Removed '" + removedOpt.get() + "' from the whitelist.", NamedTextColor.GREEN)));
                } else {
                    sender.sendMessage(prefix().append(Component.text("Player '" + playerName + "' was not found on the whitelist.", NamedTextColor.YELLOW)));
                }
            });
        });
    }

    private void handleSetChannel(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(prefix().append(Component.text("Usage: /ariawl setchannel <discordChannelId>", NamedTextColor.RED)));
            return;
        }
        String channelId = args[1].trim();
        if (!channelId.matches("\\d{15,22}")) {
            sender.sendMessage(prefix().append(Component.text("Invalid Discord channel ID. It should be a numeric ID.", NamedTextColor.RED)));
            return;
        }
        storage.setChannel(channelId, storage.getGuildId());
        sender.sendMessage(prefix().append(Component.text("Whitelist channel ID set to " + channelId + ".", NamedTextColor.GREEN)));
    }

    private void sendHelp(CommandSender sender, String label) {
        sender.sendMessage(prefix().append(Component.text("Commands:", NamedTextColor.AQUA)));
        sender.sendMessage(Component.text("  /" + label + " status - Show bot and whitelist status", NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  /" + label + " reload - Reload config and reconnect bot", NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  /" + label + " list - List players added via Discord", NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  /" + label + " info <player> - Show who whitelisted a player", NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  /" + label + " remove <player> - Remove a player from whitelist", NamedTextColor.GRAY));
        sender.sendMessage(Component.text("  /" + label + " setchannel <id> - Set the Discord channel ID", NamedTextColor.GRAY));
    }

    private Component prefix() {
        return Component.text("[", NamedTextColor.DARK_GRAY)
                .append(Component.text("AriaWL", NamedTextColor.AQUA))
                .append(Component.text("] ", NamedTextColor.DARK_GRAY));
    }

    @Override
    public @Nullable List<String> onTabComplete(
            @NotNull CommandSender sender,
            @NotNull Command command,
            @NotNull String alias,
            @NotNull String[] args
    ) {
        if (!sender.hasPermission("ariawhitelist.admin")) {
            return List.of();
        }
        if (args.length == 1) {
            String input = args[0].toLowerCase(Locale.ROOT);
            List<String> matches = new ArrayList<>();
            for (String sub : SUBCOMMANDS) {
                if (sub.startsWith(input)) {
                    matches.add(sub);
                }
            }
            return matches;
        }
        if (args.length == 2 && (args[0].equalsIgnoreCase("info") || args[0].equalsIgnoreCase("remove"))) {
            String input = args[1].toLowerCase(Locale.ROOT);
            List<String> matches = new ArrayList<>();
            for (WhitelistEntry entry : storage.getAllEntries()) {
                if (entry.username().toLowerCase(Locale.ROOT).startsWith(input)) {
                    matches.add(entry.username());
                }
            }
            return matches;
        }
        return List.of();
    }
}
