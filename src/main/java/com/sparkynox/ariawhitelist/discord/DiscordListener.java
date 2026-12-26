package com.sparkynox.ariawhitelist.discord;

import com.sparkynox.ariawhitelist.AriaWhitelistPlugin;
import com.sparkynox.ariawhitelist.service.WhitelistResult;
import com.sparkynox.ariawhitelist.service.WhitelistService;
import com.sparkynox.ariawhitelist.storage.WhitelistEntry;
import com.sparkynox.ariawhitelist.storage.WhitelistStorage;
import com.sparkynox.ariawhitelist.util.DiscordNameNormalizer;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Listens for Discord slash commands (/setchannel, /unwhitelist, /wlinfo)
 * and whitelist username submissions in the selected channel.
 */
public class DiscordListener extends ListenerAdapter {

    private static final Emoji SUCCESS_EMOJI = Emoji.fromUnicode("✅");
    private static final Emoji ERROR_EMOJI = Emoji.fromUnicode("❌");

    private final AriaWhitelistPlugin plugin;
    private final WhitelistStorage storage;
    private final WhitelistService whitelistService;

    public DiscordListener(
            AriaWhitelistPlugin plugin,
            WhitelistStorage storage,
            WhitelistService whitelistService
    ) {
        this.plugin = plugin;
        this.storage = storage;
        this.whitelistService = whitelistService;
    }

    @Override
    public void onSlashCommandInteraction(@NotNull SlashCommandInteractionEvent event) {
        if (!event.isFromGuild()) {
            event.reply("This command can only be used inside a Discord server.")
                    .setEphemeral(true)
                    .queue();
            return;
        }

        switch (event.getName()) {
            case "setchannel" -> handleSetChannel(event);
            case "unwhitelist" -> handleUnwhitelist(event);
            case "wlinfo" -> handleInfo(event);
            default -> event.reply("Unknown command.").setEphemeral(true).queue();
        }
    }

    private void handleSetChannel(SlashCommandInteractionEvent event) {
        Member member = event.getMember();
        if (member == null || !isAdmin(member)) {
            event.reply(getMessage("discord-no-permission", "You do not have permission to use this command."))
                    .setEphemeral(true)
                    .queue();
            return;
        }

        OptionMapping channelOption = event.getOption("channel");
        if (channelOption == null) {
            event.reply("Please specify a valid text channel.").setEphemeral(true).queue();
            return;
        }

        GuildChannel targetChannel = channelOption.getAsChannel();
        if (targetChannel.getType() != ChannelType.TEXT && targetChannel.getType() != ChannelType.NEWS) {
            event.reply("Please select a standard text channel for whitelisting.")
                    .setEphemeral(true)
                    .queue();
            return;
        }

        String guildId = event.getGuild() != null ? event.getGuild().getId() : "";
        storage.setChannel(targetChannel.getId(), guildId);

        String reply = getMessage(
                "discord-channel-set",
                "Whitelist channel has been set to {channel}. Members can now send their Minecraft username in that channel to get whitelisted."
        ).replace("{channel}", targetChannel.getAsMention());

        plugin.getLogger().info("Whitelist channel updated to #" + targetChannel.getName()
                + " (" + targetChannel.getId() + ") by " + member.getUser().getAsTag());

        event.reply(reply).setEphemeral(true).queue();
    }

    private void handleUnwhitelist(SlashCommandInteractionEvent event) {
        Member member = event.getMember();
        if (member == null || !isAdmin(member)) {
            event.reply(getMessage("discord-no-permission", "You do not have permission to use this command."))
                    .setEphemeral(true)
                    .queue();
            return;
        }

        OptionMapping option = event.getOption("username");
        if (option == null || option.getAsString().isBlank()) {
            event.reply("Please provide a Minecraft username to remove.").setEphemeral(true).queue();
            return;
        }

        String username = option.getAsString().trim();
        event.deferReply(true).queue();

        whitelistService.unwhitelistPlayer(username).whenComplete((removedOpt, err) -> {
            if (err != null) {
                event.getHook().sendMessage("Failed to remove **" + username + "** due to a server error.").queue();
                return;
            }
            if (removedOpt.isPresent()) {
                event.getHook().sendMessage("Removed **" + removedOpt.get() + "** from the server whitelist.").queue();
            } else {
                event.getHook().sendMessage("Player **" + username + "** was not found on the whitelist.").queue();
            }
        });
    }

    private void handleInfo(SlashCommandInteractionEvent event) {
        Member caller = event.getMember();
        if (caller == null) {
            event.reply("Unable to load member information.").setEphemeral(true).queue();
            return;
        }

        OptionMapping userOption = event.getOption("user");
        User targetUser;
        boolean targetIsAdmin;

        if (userOption != null && !userOption.getAsUser().getId().equals(caller.getId())) {
            if (!isAdmin(caller)) {
                event.reply("Only admins can check another member's whitelist status.")
                        .setEphemeral(true)
                        .queue();
                return;
            }
            targetUser = userOption.getAsUser();
            Member targetMember = userOption.getAsMember();
            targetIsAdmin = targetMember != null && isAdmin(targetMember);
        } else {
            targetUser = caller.getUser();
            targetIsAdmin = isAdmin(caller);
        }

        List<WhitelistEntry> entries = storage.getEntriesByDiscordId(targetUser.getId());
        boolean adminUnlimited = plugin.getConfig().getBoolean("whitelist.admin-unlimited", true);
        int maxPerUser = Math.max(1, plugin.getConfig().getInt("whitelist.max-per-user", 1));
        String limitLabel = (targetIsAdmin && adminUnlimited) ? "Unlimited" : String.valueOf(maxPerUser);

        String names = entries.isEmpty()
                ? "None"
                : entries.stream().map(WhitelistEntry::username).collect(Collectors.joining(", "));

        String message = "**Whitelist Info for " + targetUser.getName() + "**\n"
                + "Used slots: `" + entries.size() + " / " + limitLabel + "`\n"
                + "Whitelisted account(s): **" + names + "**";

        event.reply(message).setEphemeral(true).queue();
    }

    @Override
    public void onMessageReceived(@NotNull MessageReceivedEvent event) {
        if (!event.isFromGuild() || event.isWebhookMessage() || event.getAuthor().isBot()) {
            return;
        }

        String configuredChannelId = storage.getChannelId();
        if (configuredChannelId == null || configuredChannelId.isBlank()) {
            return;
        }

        // Strictly only process messages in the selected whitelist channel
        if (!event.getChannel().getId().equals(configuredChannelId)) {
            return;
        }

        Member member = event.getMember();
        if (member == null) {
            return;
        }

        Message message = event.getMessage();
        String rawContent = message.getContentRaw().trim();
        boolean useUsernameOnly = plugin.getConfig().getBoolean("discord.use-username-only", false);
        String displayName = member.getEffectiveName();
        String normalizedDiscordName = DiscordNameNormalizer.normalize(
                displayName,
                member.getUser().getName(),
                useUsernameOnly
        );

        if (rawContent.isEmpty() || !whitelistService.isValidUsername(rawContent)) {
            react(message, ERROR_EMOJI);
            sendReplyIfEnabled(message, getMessage(
                    "discord-invalid-username",
                    "Invalid Minecraft username. Please send only a valid username (3-16 characters: letters, numbers, or underscores)."
            ));
            return;
        }

        boolean admin = isAdmin(member);
        whitelistService.whitelistPlayer(rawContent, member.getId(), normalizedDiscordName, admin)
                .whenComplete((result, throwable) -> {
                    if (throwable != null || result == null) {
                        react(message, ERROR_EMOJI);
                        sendReplyIfEnabled(message, formatMessage(
                                getMessage("discord-error", "Failed to whitelist **{player}** due to a server error. Please try again later or contact an admin."),
                                rawContent, normalizedDiscordName, "", 0, 0
                        ));
                        return;
                    }

                    if (result.isSuccess()) {
                        react(message, SUCCESS_EMOJI);
                        sendReplyIfEnabled(message, formatMessage(
                                getMessage("discord-success", "**{player}** has been added to the server whitelist by **{discord_name}**."),
                                result.playerName(), result.discordName(), "", result.usedCount(), result.maxAllowed()
                        ));
                        return;
                    }

                    react(message, ERROR_EMOJI);
                    String replyTemplate = switch (result.status()) {
                        case INVALID_USERNAME -> getMessage(
                                "discord-invalid-username",
                                "Invalid Minecraft username. Please send only a valid username (3-16 characters: letters, numbers, or underscores)."
                        );
                        case ALREADY_WHITELISTED -> getMessage(
                                "discord-already-whitelisted",
                                "**{player}** is already whitelisted on the server."
                        );
                        case LIMIT_REACHED -> getMessage(
                                "discord-limit-reached",
                                "You have already reached your whitelist limit ({used}/{limit}). Your whitelisted account: **{existing}**."
                        );
                        case PLAYER_NOT_FOUND -> getMessage(
                                "discord-player-not-found",
                                "Could not find a valid Minecraft Java account named **{player}**."
                        );
                        default -> getMessage(
                                "discord-error",
                                "Failed to whitelist **{player}** due to a server error. Please try again later or contact an admin."
                        );
                    };

                    sendReplyIfEnabled(message, formatMessage(
                            replyTemplate,
                            result.playerName(),
                            result.discordName(),
                            result.existingPlayers(),
                            result.usedCount(),
                            result.maxAllowed()
                    ));
                });
    }

    private boolean isAdmin(Member member) {
        if (member.hasPermission(Permission.ADMINISTRATOR) || member.hasPermission(Permission.MANAGE_SERVER)) {
            return true;
        }
        List<String> adminRoleIds = plugin.getConfig().getStringList("discord.admin-role-ids");
        if (adminRoleIds.isEmpty()) {
            return false;
        }
        for (Role role : member.getRoles()) {
            if (adminRoleIds.contains(role.getId())) {
                return true;
            }
        }
        return false;
    }

    private void react(Message message, Emoji emoji) {
        message.addReaction(emoji).queue(
                null,
                err -> plugin.getLogger().warning("Could not add reaction in Discord channel: " + err.getMessage())
        );
    }

    private void sendReplyIfEnabled(Message message, String text) {
        if (!plugin.getConfig().getBoolean("discord.reply-enabled", true)) {
            return;
        }
        if (text == null || text.isBlank()) {
            return;
        }
        message.reply(text).mentionRepliedUser(false).queue(
                null,
                err -> plugin.getLogger().warning("Could not send reply in Discord channel: " + err.getMessage())
        );
    }

    private String getMessage(String key, String fallback) {
        return plugin.getConfig().getString("messages." + key, fallback);
    }

    private String formatMessage(
            String template,
            String player,
            String discordName,
            String existing,
            int used,
            int limit
    ) {
        return template
                .replace("{player}", player == null ? "" : player)
                .replace("{discord_name}", discordName == null ? "" : discordName)
                .replace("{existing}", existing == null ? "" : existing)
                .replace("{used}", String.valueOf(used))
                .replace("{limit}", limit < 0 ? "Unlimited" : String.valueOf(limit));
    }
}
