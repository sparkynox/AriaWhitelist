package com.sparkynox.ariawhitelist;

import com.sparkynox.ariawhitelist.command.AriaWLCommand;
import com.sparkynox.ariawhitelist.discord.DiscordBotService;
import com.sparkynox.ariawhitelist.service.WhitelistService;
import com.sparkynox.ariawhitelist.storage.WhitelistStorage;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Main entry point for the AriaWhitelist Paper plugin.
 * Author: SparkyNox
 */
public final class AriaWhitelistPlugin extends JavaPlugin {

    private static final String DEFAULT_BROADCAST =
            "<dark_gray>[<aqua>AriaWL<dark_gray>] <green>Added Whitelist <white>{player} <green>by <aqua>{discord_name}";

    private final MiniMessage miniMessage = MiniMessage.miniMessage();

    private WhitelistStorage storage;
    private WhitelistService whitelistService;
    private DiscordBotService discordBotService;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        storage = new WhitelistStorage(this);
        storage.load();

        whitelistService = new WhitelistService(this, storage);
        discordBotService = new DiscordBotService(this, storage, whitelistService);

        PluginCommand command = getCommand("ariawl");
        if (command != null) {
            AriaWLCommand executor = new AriaWLCommand(this, storage, whitelistService);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }

        discordBotService.start();
        getLogger().info("AriaWhitelist v" + getPluginMeta().getVersion() + " by SparkyNox enabled.");
    }

    @Override
    public void onDisable() {
        if (discordBotService != null) {
            discordBotService.shutdown();
        }
        if (storage != null) {
            storage.save();
        }
        getLogger().info("AriaWhitelist disabled.");
    }

    public void reloadPlugin() {
        String previousToken = discordBotService != null ? discordBotService.getActiveToken() : "";
        reloadConfig();
        storage.load();

        String newToken = getConfig().getString("discord.bot-token", "").trim();
        if (discordBotService != null && (!newToken.equals(previousToken) || !discordBotService.isConnected())) {
            discordBotService.start();
        }
    }

    /**
     * Broadcasts the whitelist addition message to every player on the server and console.
     */
    public void broadcastWhitelistAdded(String playerName, String discordNormalName, String discordId) {
        String template = getConfig().getString("messages.broadcast", DEFAULT_BROADCAST);
        // Support both {placeholder} and <placeholder> safely without allowing user input injection
        String safeTemplate = template
                .replace("{player}", "<player>")
                .replace("{discord_name}", "<discord_name>")
                .replace("{discord_id}", "<discord_id>");

        Component message = miniMessage.deserialize(
                safeTemplate,
                Placeholder.unparsed("player", playerName),
                Placeholder.unparsed("discord_name", discordNormalName),
                Placeholder.unparsed("discord_id", discordId)
        );

        Bukkit.getScheduler().runTask(this, () -> Bukkit.getServer().broadcast(message));
    }

    public WhitelistStorage getStorage() {
        return storage;
    }

    public WhitelistService getWhitelistService() {
        return whitelistService;
    }

    public DiscordBotService getDiscordBotService() {
        return discordBotService;
    }
}
