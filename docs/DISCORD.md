# Discord Rich Presence (Discord Status)

While Maple Client is open or running Minecraft, the player's Discord profile displays dynamic, player-specific Rich Presence:

- **In game:**
  - **Details:** `Playing as <Minecraft IGN>`
  - **State:** `Instance: <actual running instance name>`
  - **Large image:** The signed-in player's rendered Minecraft skin head/helm (`https://crafthead.net/helm/<uuid>/256.png`), updating automatically when the skin changes and falling back to `cirrus_logo` if unavailable or offline.
  - **Large image tooltip:** `Playing as <Minecraft IGN>`
  - **Small image:** `cirrus_logo`
  - **Small image tooltip:** `Maple Client`
- **In launcher:** Displays the active launcher screen and resets cleanly when Minecraft closes or the launcher exits.

Discord Rich Presence talks to the Discord desktop app through its local IPC pipe (`discord-rich-presence` in `src-tauri/src/discord.rs`): no bot login, no token in image URLs, and no extra backend server. If Discord is not running, every call quietly does nothing and the launcher works as usual. Players can switch it off in **Settings › Discord** (remembered on that PC).

## Application ID

Maple Client has its own Discord application built in: **`1571269169968840854`** (the ID is public, not a secret). Nothing needs to be configured for the status to work. To test with a different application, set `CIRRUS_DISCORD_APP_ID` (a build variable or a process environment variable); that value wins over the built-in one.

## Discord Developer Portal Art Assets

1. Open <https://discord.com/developers/applications>, choose the application with the ID above and make sure its **name** is `Maple Client` (Discord shows it as `Playing Maple Client`).
2. Under **Rich Presence > Art Assets**, upload the Maple logo with the key `cirrus_logo` (used for the overlapping small logo and the fallback large image).
