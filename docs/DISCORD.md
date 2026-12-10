# Discord Rich Presence (Discord Status)

While Maple Client is open or running Minecraft, the player's Discord profile displays dynamic, player-and-server-aware Rich Presence:

- **Multiplayer (recognized server):**
  - **Details:** `Playing on <Server Name>`
  - **State:** `Server: <actual address>`
  - **Large image:** Recognized server's verified logo/icon (`servermappings.lunarclientcdn.com` or `api.mcstatus.io/v2/icon/<host>`), falling back to Maple's generic multiplayer image (`https://api.mcstatus.io/v2/icon?format=png`) if the server has no usable icon
  - **Large image tooltip:** `<Server Name>`
  - **Small image:** Maple Client logo (`https://mapleclient.net/apple-touch-icon.png`)
  - **Small image tooltip:** `Maple Client`
- **Multiplayer (unknown / private server):**
  - **Details:** `Playing Multiplayer`
  - **State:** `Server: <actual address>`
  - **Large image:** Maple's generic multiplayer image (`https://api.mcstatus.io/v2/icon?format=png`)
  - **Large image tooltip:** `Minecraft Multiplayer`
  - **Small image:** Maple Client logo (`https://mapleclient.net/apple-touch-icon.png`)
  - **Small image tooltip:** `Maple Client`
- **Singleplayer / main menu:**
  - **Details:** `Playing as <Minecraft IGN>`
  - **State:** `Instance: <actual running instance name>`
  - **Large image:** Maple Client logo (`https://mapleclient.net/apple-touch-icon.png`)
  - **Large image tooltip:** `Maple Client`
  - **Small image:** The signed-in player's rendered Minecraft skin head/helm (`https://crafthead.net/helm/<uuid>/256.png`), updating automatically when the skin changes and omitted cleanly when unavailable or offline
  - **Small image tooltip:** `<Minecraft IGN>`
- **In launcher:** Displays the active launcher screen with the Maple Client logo (`https://mapleclient.net/apple-touch-icon.png`), and resets cleanly when Minecraft closes or the launcher exits.

## Dynamic Server Recognition

Maple Client detects the actual connected server address across quick-play launches, live in-game client bridge updates (`MapleBridgeClient`), and Minecraft log transitions, normalizes hostnames, IPv4/IPv6 addresses, SRV records (`_minecraft._tcp`), and custom ports, and resolves metadata asynchronously without blocking gameplay:

1. Direct Java Server List Ping (`servers::query`) for live status, MOTD, version, and local server favicon preview.
2. Verified community server directory (`https://servermappings.lunarclientcdn.com/servers.json`), cached in memory and on disk (`server-directory.json`).
3. Documented public metadata APIs (`api.mcstatus.io/v2` with `api.mcsrvstat.us/3` fallback), using single-flight deduplication, result/negative caching, and `429 Retry-After` rate-limit backoff (without API keys or HTML scraping).

To prevent spoofing and host collisions, MOTD text or saved server-list names alone never mark a server as recognized, shared hosting domains (`*.aternos.me`, `*.minehut.gg`, etc.) never match root wildcard entries, and raw data-URI favicons are never pushed into official Discord asset slots.

Discord Rich Presence talks to the Discord desktop app through its local IPC pipe (`discord-rich-presence` in `src-tauri/src/discord.rs`): no bot login, no token in image URLs, and no extra backend server. If Discord is not running, every call quietly does nothing and the launcher works as usual. Players can switch it off in **Settings › Discord** (remembered on that PC).

## Application ID

Maple Client has its own Discord application built in: **`1571269169968840854`** (the ID is public, not a secret). Nothing needs to be configured for the status to work. To test with a different application, set `CIRRUS_DISCORD_APP_ID` (a build variable or a process environment variable); that value wins over the built-in one.

## Discord Developer Portal Setup

1. Open <https://discord.com/developers/applications>, choose the application with the ID above and make sure its **name** is `Maple Client` (Discord shows it as `Playing Maple Client`).
2. Image URLs are sent directly over Discord IPC (`large_image` and `small_image` use HTTPS URLs for the server icon / generic multiplayer image, Maple Client logo `https://mapleclient.net/apple-touch-icon.png`, and player head renders), replacing the legacy `cirrus_logo` art asset.
