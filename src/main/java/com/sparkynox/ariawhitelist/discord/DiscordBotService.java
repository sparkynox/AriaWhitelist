package com.sparkynox.ariawhitelist.discord;

import com.sparkynox.ariawhitelist.AriaWhitelistPlugin;
import com.sparkynox.ariawhitelist.service.WhitelistService;
import com.sparkynox.ariawhitelist.storage.WhitelistStorage;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Activity;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.CommandData;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.cache.CacheFlag;

import java.util.List;
import java.util.logging.Level;

/**
 * Manages the lifecycle of the embedded JDA Discord bot and registers slash commands.
 */
public class DiscordBotService {

    private static final String PLACEHOLDER_TOKEN = "PUT_YOUR_BOT_TOKEN_HERE";

    private final AriaWhitelistPlugin plugin;
    private final WhitelistStorage storage;
    private final WhitelistService whitelistService;

    private volatile JDA jda;
    private volatile String activeToken = "";
    private volatile String lastStatus = "Not started";

    public DiscordBotService(AriaWhitelistPlugin plugin, WhitelistStorage storage, WhitelistService whitelistService) {
        this.plugin = plugin;
        this.storage = storage;
        this.whitelistService = whitelistService;
    }

    public synchronized void start() {
        String token = plugin.getConfig().getString("discord.bot-token", "").trim();
        if (token.isEmpty() || token.equals(PLACEHOLDER_TOKEN)) {
            lastStatus = "Missing bot token in config.yml";
            plugin.getLogger().warning("Discord bot token is not configured in config.yml.");
            plugin.getLogger().warning("Set 'discord.bot-token' and run /ariawl reload (or restart the server).");
            return;
        }

        shutdown();

        activeToken = token;
        lastStatus = "Connecting...";
        String activityText = plugin.getConfig().getString("discord.activity", "AriaWhitelist SMP").trim();

        Thread starter = new Thread(() -> {
            try {
                JDABuilder builder = JDABuilder.createLight(
                                token,
                                GatewayIntent.GUILD_MESSAGES,
                                GatewayIntent.MESSAGE_CONTENT
                        )
                        .disableCache(
                                CacheFlag.VOICE_STATE,
                                CacheFlag.EMOJI,
                                CacheFlag.STICKER,
                                CacheFlag.SCHEDULED_EVENTS
                        )
                        .addEventListeners(new DiscordListener(plugin, storage, whitelistService));

                if (!activityText.isEmpty()) {
                    builder.setActivity(Activity.watching(activityText));
                }

                JDA built = builder.build();
                built.awaitReady();
                this.jda = built;
                this.lastStatus = "Connected as " + built.getSelfUser().getAsTag();
                plugin.getLogger().info("Discord bot connected as " + built.getSelfUser().getAsTag() + "!");

                registerCommands(built);
            } catch (Exception e) {
                this.lastStatus = "Connection failed: " + e.getMessage();
                plugin.getLogger().log(Level.SEVERE, "Failed to start Discord bot. Please check your bot token and intents (MESSAGE CONTENT INTENT).", e);
            }
        }, "AriaWhitelist-Discord-Start");
        starter.setDaemon(true);
        starter.start();
    }

    private void registerCommands(JDA instance) {
        List<CommandData> commandList = List.of(
                Commands.slash("setchannel", "Select the channel where members send their Minecraft username to get whitelisted.")
                        .addOption(OptionType.CHANNEL, "channel", "The text channel to use for whitelisting", true)
                        .setDefaultPermissions(DefaultMemberPermissions.enabledFor(Permission.MANAGE_SERVER))
                        .setGuildOnly(true),
                Commands.slash("unwhitelist", "Remove a player from the Minecraft whitelist (Admin only).")
                        .addOption(OptionType.STRING, "username", "The Minecraft username to remove", true)
                        .setDefaultPermissions(DefaultMemberPermissions.enabledFor(Permission.MANAGE_SERVER))
                        .setGuildOnly(true),
                Commands.slash("wlinfo", "Check your whitelisted Minecraft account(s) and remaining slots.")
                        .addOption(OptionType.USER, "user", "Optional user to inspect (Admin only)", false)
                        .setGuildOnly(true)
        );

        String configuredGuildId = plugin.getConfig().getString("discord.guild-id", "").trim();
        if (!configuredGuildId.isEmpty()) {
            Guild guild = instance.getGuildById(configuredGuildId);
            if (guild != null) {
                guild.updateCommands().addCommands(commandList).queue(
                        ok -> plugin.getLogger().info("Registered slash commands in guild: " + guild.getName() + " (" + guild.getId() + ")"),
                        err -> plugin.getLogger().warning("Failed to register guild slash commands: " + err.getMessage())
                );
                return;
            }
            plugin.getLogger().warning("Configured guild-id '" + configuredGuildId + "' was not found. Falling back to global slash command registration.");
        }

        instance.updateCommands().addCommands(commandList).queue(
                ok -> plugin.getLogger().info("Registered global slash commands (/setchannel, /unwhitelist, /wlinfo)."),
                err -> plugin.getLogger().warning("Failed to register global slash commands: " + err.getMessage())
        );
    }

    public synchronized void shutdown() {
        JDA current = this.jda;
        this.jda = null;
        if (current != null) {
            try {
                current.shutdownNow();
            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "Error while shutting down Discord bot", e);
            }
            lastStatus = "Disconnected";
        }
    }

    public boolean isConnected() {
        JDA current = this.jda;
        return current != null && current.getStatus() == JDA.Status.CONNECTED;
    }

    public String getStatusText() {
        return lastStatus;
    }

    public String getActiveToken() {
        return activeToken;
    }
}
