package com.sparkynox.ariawhitelist.service;

/**
 * Result returned after attempting to whitelist a player from Discord.
 */
public record WhitelistResult(
        Status status,
        String playerName,
        String discordName,
        String existingPlayers,
        int usedCount,
        int maxAllowed
) {
    public enum Status {
        SUCCESS,
        INVALID_USERNAME,
        LIMIT_REACHED,
        ALREADY_WHITELISTED,
        PLAYER_NOT_FOUND,
        SERVER_ERROR
    }

    public boolean isSuccess() {
        return status == Status.SUCCESS;
    }

    public static WhitelistResult failure(Status status, String playerName, String discordName) {
        return new WhitelistResult(status, playerName, discordName, "", 0, 0);
    }

    public static WhitelistResult limitReached(String playerName, String discordName, String existing, int used, int max) {
        return new WhitelistResult(Status.LIMIT_REACHED, playerName, discordName, existing, used, max);
    }

    public static WhitelistResult success(String canonicalName, String discordName, int used, int max) {
        return new WhitelistResult(Status.SUCCESS, canonicalName, discordName, "", used, max);
    }
}
