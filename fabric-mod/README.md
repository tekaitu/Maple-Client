# Maple Core Fabric companion

Maple Core targets Minecraft Java 1.21.11 with Fabric and Java 21.

## Available now

- A Maple button on the Minecraft title and pause screens.
- A Maple title screen with working Singleplayer, Multiplayer, Cosmetics, Screenshots, Options and Quit actions.
- First-launch theme selection and persistent Maple/Graphite/Midnight/Glass palettes.
- A Right Shift GUI keybind (also rebindable in Minecraft Controls) that opens Maple from gameplay and closes it from the Maple GUI.
- A responsive, registry-backed Mods library with category filters, search, favorites, enable controls and feature settings.
- A registry-driven HUD editor with per-element enable controls and drag positioning in-game.
- Per-instance settings saved in `config/maple-client/settings.properties`; legacy HUD preferences and `config/cirrus-client` directories are migrated on first load.

It does not claim or grant ownership, change the player profile, or contact an unconfigured backend. The existing desktop mod browser remains a separate launcher feature.

## Build

Install JDK 21 or newer and run:

```powershell
./gradlew.bat build
```

The distributable mod is `build/libs/maple-client-fabric-0.1.0.jar`. Use the shortest named JAR, not the `-sources` JAR.

Review and accept Minecraft's EULA yourself if prompted; Maple Client never edits `eula.txt`.
