package com.sparkynox.ariawhitelist.storage;

/**
 * Represents a single player whitelist record created via AriaWhitelist.
 */
public record WhitelistEntry(
        String username,
        String uuid,
        String discordId,
        String discordName,
        long timestamp
) {
}
