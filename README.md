# AriaWhitelist

A lightweight **Paper** plugin (`1.21` – `1.21.11+`) by **SparkyNox** that connects your Minecraft server directly to a **Discord Bot**. Players send their Minecraft username in the selected Discord channel and are automatically whitelisted on the server!

## Features

- **Slash Command Setup:** Use `/setchannel #channel` in Discord (Admin / Manage Server only) to choose the whitelist channel.
- **Channel Locked:** Only messages sent in the selected channel trigger whitelisting.
- **Smart Reactions & English Replies:** Bot reacts with `✅` when a player is whitelisted or `❌` if something fails (invalid username, already whitelisted, limit reached, account not found, etc.). All error and status messages are in English.
- **In-Game Broadcast:** Announces every whitelist to all online players:
  ```
  [AriaWL] Added Whitelist SparkyNox by SparkyNox
  ```
- **Normal Font Conversion:** Automatically converts fancy Unicode Discord display names (bold, script, italic, small caps, fullwidth, Zalgo) into clean normal font for Minecraft chat, falling back to the plain Discord `@username` when needed.
- **Per-Account Limits:**
  - **Normal members:** `1` whitelist per Discord account (configurable in `config.yml`).
  - **Admins:** **Unlimited** whitelists (`Administrator`, `Manage Server`, or any role ID listed in `discord.admin-role-ids`).
- **Online & Offline Mode Support:** Works automatically on both premium (Mojang UUID verified) and offline/cracked servers. Optional Bedrock/Geyser prefix support.
- **GitHub Actions CI:** Automatically compiles, tests, and publishes the ready-to-use plugin JAR as an artifact on every push (and as a Release on `v*` tags).

## Discord Bot Setup

1. Go to the [Discord Developer Portal](https://discord.com/developers/applications) and create a new application.
2. Open the **Bot** tab, copy your **Bot Token**, and **enable `MESSAGE CONTENT INTENT`**.
3. Invite the bot to your Discord server with scopes `bot` and `applications.commands` and these permissions:
   - View Channels
   - Send Messages
   - Add Reactions
   - Read Message History
   - Use Application Commands

## Installation

1. Download `AriaWhitelist-1.0.0.jar` from the **GitHub Actions** run artifacts (or from Releases).
2. Drop the JAR into your Paper server's `plugins/` folder.
3. Start the server once to generate `plugins/AriaWhitelist/config.yml`.
4. Open `plugins/AriaWhitelist/config.yml` and set `discord.bot-token` (and optionally `discord.guild-id` for instant slash command registration).
5. Run `/ariawl reload` or restart your server.
6. In Discord, run `/setchannel #your-whitelist-channel`.
7. Members can now type their Minecraft username (e.g., `SparkyNox`) in that channel!

## Commands & Permissions

### Discord Slash Commands
| Command | Access | Description |
| --- | --- | --- |
| `/setchannel <channel>` | Admin / Manage Server | Select the text channel used for whitelisting. |
| `/unwhitelist <username>` | Admin / Manage Server | Remove a player from the whitelist and free the member's slot. |
| `/wlinfo [user]` | Everyone (other users: Admin) | Check whitelisted account(s) and remaining slots. |

### Minecraft Commands (`/ariawl`, aliases: `/ariawhitelist`, `/awl`)
Permission: `ariawhitelist.admin` (default: `op`)
- `/ariawl status` — Show Discord bot status, selected channel ID, entry count, and limits.
- `/ariawl reload` — Reload `config.yml`, `data.yml`, and reconnect the bot if needed.
- `/ariawl list` — List players whitelisted via AriaWhitelist.
- `/ariawl info <player>` — Show who whitelisted a player (Discord name, ID, UUID, date).
- `/ariawl remove <player>` — Remove a player from the server whitelist and `data.yml`.
- `/ariawl setchannel <channelId>` — Set the Discord channel ID manually from console or in-game.

## Building Locally

Requires **Java 21** and **Maven 3.9+**:

```bash
mvn -B clean package
```

The shaded plugin JAR will be generated at `target/AriaWhitelist-1.0.0.jar`.

## Compatibility

- **Server:** Paper `1.21` – `1.21.11`+ (compatible with newer Paper releases running Java 21+)
- **Java:** Java 21+
- **Author:** SparkyNox
