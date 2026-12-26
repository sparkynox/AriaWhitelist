package com.sparkynox.ariawhitelist.service;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.sparkynox.ariawhitelist.AriaWhitelistPlugin;
import com.sparkynox.ariawhitelist.storage.WhitelistEntry;
import com.sparkynox.ariawhitelist.storage.WhitelistStorage;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Handles username validation, per-Discord-account whitelist limits, Mojang/offline
 * profile resolution, Paper whitelist updates, and server-wide chat broadcasts.
 */
public class WhitelistService {

    private static final Pattern JAVA_USERNAME_PATTERN = Pattern.compile("^[A-Za-z0-9_]{3,16}$");
    private static final Pattern BEDROCK_NAME_PATTERN = Pattern.compile("^[A-Za-z0-9_ ]{3,16}$");

    private final AriaWhitelistPlugin plugin;
    private final WhitelistStorage storage;
    private final ConcurrentHashMap<String, ReentrantLock> userLocks = new ConcurrentHashMap<>();

    public WhitelistService(AriaWhitelistPlugin plugin, WhitelistStorage storage) {
        this.plugin = plugin;
        this.storage = storage;
    }

    public boolean isValidUsername(String raw) {
        if (raw == null) {
            return false;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return false;
        }

        boolean allowBedrock = plugin.getConfig().getBoolean("whitelist.allow-bedrock-prefix", false);
        if (allowBedrock) {
            String prefix = plugin.getConfig().getString("whitelist.bedrock-prefix", ".");
            if (!prefix.isEmpty() && trimmed.startsWith(prefix)) {
                String withoutPrefix = trimmed.substring(prefix.length());
                return BEDROCK_NAME_PATTERN.matcher(withoutPrefix).matches();
            }
        }
        return JAVA_USERNAME_PATTERN.matcher(trimmed).matches();
    }

    public CompletableFuture<WhitelistResult> whitelistPlayer(
            String rawUsername,
            String discordId,
            String discordNormalName,
            boolean isAdmin
    ) {
        String requestedName = rawUsername == null ? "" : rawUsername.trim();
        if (!isValidUsername(requestedName)) {
            return CompletableFuture.completedFuture(
                    WhitelistResult.failure(WhitelistResult.Status.INVALID_USERNAME, requestedName, discordNormalName)
            );
        }

        return CompletableFuture.supplyAsync(() -> {
            ReentrantLock lock = userLocks.computeIfAbsent(discordId, k -> new ReentrantLock());
            lock.lock();
            try {
                boolean adminUnlimited = plugin.getConfig().getBoolean("whitelist.admin-unlimited", true);
                int maxPerUser = Math.max(1, plugin.getConfig().getInt("whitelist.max-per-user", 1));
                boolean unlimited = isAdmin && adminUnlimited;

                // 1. Check per-account limit before making network lookups
                if (!unlimited) {
                    List<WhitelistEntry> existingEntries = storage.getEntriesByDiscordId(discordId);
                    if (existingEntries.size() >= maxPerUser) {
                        String existingNames = existingEntries.stream()
                                .map(WhitelistEntry::username)
                                .collect(Collectors.joining(", "));
                        return WhitelistResult.limitReached(
                                requestedName, discordNormalName, existingNames, existingEntries.size(), maxPerUser
                        );
                    }
                }

                // 2. Check if already recorded in AriaWhitelist storage (case-insensitive)
                Optional<WhitelistEntry> stored = storage.getByUsername(requestedName);
                if (stored.isPresent()) {
                    return WhitelistResult.failure(
                            WhitelistResult.Status.ALREADY_WHITELISTED, stored.get().username(), discordNormalName
                    );
                }

                // 3. Resolve player profile (Mojang async lookup when online-mode check is active)
                boolean bedrockName = isBedrockName(requestedName);
                boolean useOnlineLookup = !bedrockName && shouldUseOnlineLookup();

                String canonicalName = requestedName;
                UUID resolvedUuid;

                if (useOnlineLookup) {
                    PlayerProfile profile = Bukkit.createProfile(requestedName);
                    boolean completed = profile.complete(false);
                    if (!completed || profile.getId() == null) {
                        return WhitelistResult.failure(
                                WhitelistResult.Status.PLAYER_NOT_FOUND, requestedName, discordNormalName
                        );
                    }
                    resolvedUuid = profile.getId();
                    if (profile.getName() != null && !profile.getName().isBlank()) {
                        canonicalName = profile.getName();
                    }
                } else {
                    resolvedUuid = offlineUuid(requestedName);
                }

                final String finalName = canonicalName;
                final UUID finalUuid = resolvedUuid;

                // 4. Perform Paper whitelist mutation & chat broadcast on the main server thread
                WhitelistResult.Status syncStatus = Bukkit.getScheduler().callSyncMethod(plugin, () -> {
                    // Check Paper's current whitelist case-insensitively and by UUID
                    for (OfflinePlayer wlPlayer : Bukkit.getWhitelistedPlayers()) {
                        if (wlPlayer.getUniqueId().equals(finalUuid)) {
                            return WhitelistResult.Status.ALREADY_WHITELISTED;
                        }
                        if (wlPlayer.getName() != null && wlPlayer.getName().equalsIgnoreCase(finalName)) {
                            return WhitelistResult.Status.ALREADY_WHITELISTED;
                        }
                    }

                    boolean added;
                    OfflinePlayer existingOffline = Bukkit.getOfflinePlayer(finalUuid);
                    if (existingOffline.getName() != null) {
                        existingOffline.setWhitelisted(true);
                        added = existingOffline.isWhitelisted();
                    } else if (!finalName.contains(" ")) {
                        // Dispatch console command so Paper writes both UUID and username into whitelist.json
                        added = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "whitelist add " + finalName);
                        if (!added) {
                            existingOffline.setWhitelisted(true);
                            added = existingOffline.isWhitelisted();
                        }
                    } else {
                        // Bedrock names with spaces cannot be passed unquoted to vanilla /whitelist add
                        existingOffline.setWhitelisted(true);
                        added = existingOffline.isWhitelisted();
                    }

                    if (!added) {
                        return WhitelistResult.Status.SERVER_ERROR;
                    }

                    if (plugin.getConfig().getBoolean("whitelist.auto-enable-server-whitelist", false)
                            && !Bukkit.hasWhitelist()) {
                        Bukkit.setWhitelist(true);
                    }

                    Bukkit.reloadWhitelist();
                    return WhitelistResult.Status.SUCCESS;
                }).get();

                if (syncStatus != WhitelistResult.Status.SUCCESS) {
                    return WhitelistResult.failure(syncStatus, finalName, discordNormalName);
                }

                // 5. Persist record and broadcast to every player on the server
                WhitelistEntry entry = new WhitelistEntry(
                        finalName,
                        finalUuid.toString(),
                        discordId,
                        discordNormalName,
                        System.currentTimeMillis()
                );
                storage.addEntry(entry);

                plugin.broadcastWhitelistAdded(finalName, discordNormalName, discordId);

                int usedAfter = storage.getCountByDiscordId(discordId);
                return WhitelistResult.success(finalName, discordNormalName, usedAfter, unlimited ? -1 : maxPerUser);
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "Error while whitelisting player '" + requestedName + "'", e);
                return WhitelistResult.failure(WhitelistResult.Status.SERVER_ERROR, requestedName, discordNormalName);
            } finally {
                lock.unlock();
            }
        });
    }

    /**
     * Removes a player from both Paper's whitelist and AriaWhitelist storage.
     */
    public CompletableFuture<Optional<String>> unwhitelistPlayer(String rawUsername) {
        String targetName = rawUsername == null ? "" : rawUsername.trim();
        if (targetName.isEmpty()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }

        return CompletableFuture.supplyAsync(() -> {
            Optional<WhitelistEntry> removedStored = storage.removeByUsername(targetName);
            String resolvedName = removedStored.map(WhitelistEntry::username).orElse(targetName);

            try {
                boolean removedFromServer = Bukkit.getScheduler().callSyncMethod(plugin, () -> {
                    boolean found = false;
                    for (OfflinePlayer wlPlayer : Bukkit.getWhitelistedPlayers()) {
                        if (wlPlayer.getName() != null && wlPlayer.getName().equalsIgnoreCase(resolvedName)) {
                            wlPlayer.setWhitelisted(false);
                            found = true;
                        } else if (removedStored.isPresent() && !removedStored.get().uuid().isEmpty()) {
                            if (wlPlayer.getUniqueId().toString().equalsIgnoreCase(removedStored.get().uuid())) {
                                wlPlayer.setWhitelisted(false);
                                found = true;
                            }
                        }
                    }
                    if (found) {
                        Bukkit.reloadWhitelist();
                    }
                    return found;
                }).get();

                if (removedStored.isPresent() || removedFromServer) {
                    return Optional.of(resolvedName);
                }
                return Optional.empty();
            } catch (Exception e) {
                plugin.getLogger().log(Level.SEVERE, "Error while unwhitelisting player '" + resolvedName + "'", e);
                return Optional.empty();
            }
        });
    }

    private boolean isBedrockName(String username) {
        if (!plugin.getConfig().getBoolean("whitelist.allow-bedrock-prefix", false)) {
            return false;
        }
        String prefix = plugin.getConfig().getString("whitelist.bedrock-prefix", ".");
        return !prefix.isEmpty() && username.startsWith(prefix);
    }

    private boolean shouldUseOnlineLookup() {
        String mode = plugin.getConfig().getString("whitelist.online-mode-check", "auto")
                .trim()
                .toLowerCase(Locale.ROOT);
        return switch (mode) {
            case "true", "online", "yes" -> true;
            case "false", "offline", "no" -> false;
            default -> Bukkit.getOnlineMode();
        };
    }

    private static UUID offlineUuid(String username) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes(StandardCharsets.UTF_8));
    }
}
