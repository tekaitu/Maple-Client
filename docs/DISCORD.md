# Discord Rich Presence (Discord Status)

While Maple Client is open or running Minecraft, the player's Discord profile displays dynamic, player-specific Rich Presence:

- **In game:**
  - **Details:** `Playing as <Minecraft IGN>`
  - **State:** `Instance: <actual running instance name>`
  - **Large image:** Maple Client logo (`https://mapleclient.net/apple-touch-icon.png`)
  - **Large image tooltip:** `Maple Client`
  - **Small image:** The signed-in player's rendered Minecraft skin head/helm (`https://crafthead.net/helm/<uuid>/256.png`), updating automatically when the skin changes and omitted cleanly when unavailable or offline.
  - **Small image tooltip:** `<Minecraft IGN>`
- **In launcher:** Displays the active launcher screen with the Maple Client logo (`https://mapleclient.net/apple-touch-icon.png`), and resets cleanly when Minecraft closes or the launcher exits.

Discord's RPC `SET_ACTIVITY` payload only supports two image slots (`large_image` and `small_image`). Because Discord Rich Presence does not support a third image slot, the selected/launched instance is displayed in the **State** field (`Instance: <actual instance name>`).

Discord Rich Presence talks to the Discord desktop app through its local IPC pipe (`discord-rich-presence` in `src-tauri/src/discord.rs`): no bot login, no token in image URLs, and no extra backend server. If Discord is not running, every call quietly does nothing and the launcher works as usual. Players can switch it off in **Settings › Discord** (remembered on that PC).

## Application ID

Maple Client has its own Discord application built in: **`1571269169968840854`** (the ID is public, not a secret). Nothing needs to be configured for the status to work. To test with a different application, set `CIRRUS_DISCORD_APP_ID` (a build variable or a process environment variable); that value wins over the built-in one.

## Discord Developer Portal Setup

1. Open <https://discord.com/developers/applications>, choose the application with the ID above and make sure its **name** is `Maple Client` (Discord shows it as `Playing Maple Client`).
2. Image URLs are sent directly over Discord IPC (`large_image` uses `https://mapleclient.net/apple-touch-icon.png` and `small_image` uses the player's rendered Minecraft head URL), replacing the legacy `cirrus_logo` art asset.
