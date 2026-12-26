package com.sparkynox.ariawhitelist.storage;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;

/**
 * Thread-safe YAML storage for the selected Discord whitelist channel and per-user entries.
 */
public class WhitelistStorage {

    private final JavaPlugin plugin;
    private final File file;

    private volatile String channelId = "";
    private volatile String guildId = "";

    // Guarded by this
    private final Map<String, List<WhitelistEntry>> byDiscordId = new LinkedHashMap<>();
    private final Map<String, WhitelistEntry> byLowerUsername = new LinkedHashMap<>();

    public WhitelistStorage(JavaPlugin plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
    }

    public synchronized void load() {
        byDiscordId.clear();
        byLowerUsername.clear();

        if (!file.exists()) {
            channelId = "";
            guildId = "";
            save();
            return;
        }

        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        channelId = yaml.getString("channel-id", "");
        guildId = yaml.getString("guild-id", "");

        ConfigurationSection usersSection = yaml.getConfigurationSection("users");
        if (usersSection == null) {
            return;
        }

        for (String discordId : usersSection.getKeys(false)) {
            List<Map<?, ?>> rawList = usersSection.getMapList(discordId);
            List<WhitelistEntry> entries = new ArrayList<>();
            for (Map<?, ?> map : rawList) {
                Object rawName = map.get("username");
                if (rawName == null) {
                    continue;
                }
                String username = String.valueOf(rawName).trim();
                if (username.isEmpty()) {
                    continue;
                }
                String uuid = map.get("uuid") != null ? String.valueOf(map.get("uuid")) : "";
                String discordName = map.get("discord-name") != null ? String.valueOf(map.get("discord-name")) : "Unknown";
                long timestamp = 0L;
                Object rawTs = map.get("timestamp");
                if (rawTs instanceof Number number) {
                    timestamp = number.longValue();
                }

                WhitelistEntry entry = new WhitelistEntry(username, uuid, discordId, discordName, timestamp);
                entries.add(entry);
                byLowerUsername.put(username.toLowerCase(Locale.ROOT), entry);
            }
            if (!entries.isEmpty()) {
                byDiscordId.put(discordId, entries);
            }
        }
    }

    public synchronized void save() {
        if (!plugin.getDataFolder().exists() && !plugin.getDataFolder().mkdirs()) {
            plugin.getLogger().warning("Could not create plugin data folder.");
        }

        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("channel-id", channelId == null ? "" : channelId);
        yaml.set("guild-id", guildId == null ? "" : guildId);

        for (Map.Entry<String, List<WhitelistEntry>> userEntry : byDiscordId.entrySet()) {
            List<Map<String, Object>> serialized = new ArrayList<>();
            for (WhitelistEntry entry : userEntry.getValue()) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("username", entry.username());
                item.put("uuid", entry.uuid());
                item.put("discord-name", entry.discordName());
                item.put("timestamp", entry.timestamp());
                serialized.add(item);
            }
            yaml.set("users." + userEntry.getKey(), serialized);
        }

        try {
            yaml.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to save data.yml", e);
        }
    }

    public String getChannelId() {
        return channelId;
    }

    public String getGuildId() {
        return guildId;
    }

    public synchronized void setChannel(String channelId, String guildId) {
        this.channelId = channelId == null ? "" : channelId.trim();
        this.guildId = guildId == null ? "" : guildId.trim();
        save();
    }

    public synchronized List<WhitelistEntry> getEntriesByDiscordId(String discordId) {
        List<WhitelistEntry> list = byDiscordId.get(discordId);
        if (list == null || list.isEmpty()) {
            return Collections.emptyList();
        }
        return List.copyOf(list);
    }

    public synchronized int getCountByDiscordId(String discordId) {
        List<WhitelistEntry> list = byDiscordId.get(discordId);
        return list == null ? 0 : list.size();
    }

    public synchronized Optional<WhitelistEntry> getByUsername(String username) {
        if (username == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byLowerUsername.get(username.toLowerCase(Locale.ROOT)));
    }

    public synchronized List<WhitelistEntry> getAllEntries() {
        return List.copyOf(byLowerUsername.values());
    }

    public synchronized int getTotalCount() {
        return byLowerUsername.size();
    }

    public synchronized void addEntry(WhitelistEntry entry) {
        String key = entry.username().toLowerCase(Locale.ROOT);
        WhitelistEntry previous = byLowerUsername.put(key, entry);
        if (previous != null) {
            List<WhitelistEntry> prevList = byDiscordId.get(previous.discordId());
            if (prevList != null) {
                prevList.removeIf(e -> e.username().equalsIgnoreCase(previous.username()));
                if (prevList.isEmpty()) {
                    byDiscordId.remove(previous.discordId());
                }
            }
        }
        byDiscordId.computeIfAbsent(entry.discordId(), k -> new ArrayList<>()).add(entry);
        save();
    }

    public synchronized Optional<WhitelistEntry> removeByUsername(String username) {
        if (username == null) {
            return Optional.empty();
        }
        WhitelistEntry removed = byLowerUsername.remove(username.toLowerCase(Locale.ROOT));
        if (removed == null) {
            return Optional.empty();
        }
        List<WhitelistEntry> list = byDiscordId.get(removed.discordId());
        if (list != null) {
            list.removeIf(e -> e.username().equalsIgnoreCase(removed.username()));
            if (list.isEmpty()) {
                byDiscordId.remove(removed.discordId());
            }
        }
        save();
        return Optional.of(removed);
    }
}
