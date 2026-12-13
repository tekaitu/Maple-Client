# Maple Fabric companion (`maple_core`)

Maple Fabric (`dev.mapleclient` / mod ID `maple_core`) targets Minecraft Java 1.21.11 with Fabric and Java 21. See [../docs/maple-core.md](../docs/maple-core.md) for the pure-Java Core split and architecture boundaries.

## Available features

- Maple title and pause screens with Singleplayer, Multiplayer (including partner server tiles), Options, Wardrobe, Social, and Quit actions.
- First-launch theme selection (`Classic`, `Glass`, `Light`) and persistent appearance palettes.
- A Right Shift GUI keybind (rebindable in Minecraft Controls) that opens the Maple Click GUI from gameplay and closes it when pressed again.
- A responsive, registry-backed Mods library with category filters, search, favorites, enable controls, and feature settings.
- A registry-driven HUD editor with per-element enable controls, snapping, and drag positioning in-game.
- Per-instance settings saved in `config/maple-client/settings.properties`; legacy `config/cirrus-client/` settings and `CIRRUS1:` profile codes are migrated/imported automatically on first load.
- Verified asset packs (`assets/maple_core/`) and companion launcher bridge integration (`MapleBridgeClient` / `MapleSocialClient`).

## Build

Install JDK 21 or newer and run:

```powershell
./gradlew.bat build
```

The distributable mod is `build/libs/maple-client-fabric-0.1.0.jar` (embedded by Maple Launcher as `maple-core.jar`, automatically replacing legacy `cirrus-client-fabric.jar`). Use the shortest named JAR, not the `-sources` JAR. Review and accept Minecraft's EULA yourself if prompted; Maple never edits `eula.txt`.
