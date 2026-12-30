# Compatibility matrix

Every stable Minecraft release from 1.8.9 to 26.4.1: 68 releases, 36 mod files. Snapshots and older releases are not supported. The list itself is [`releases.json`](../../fabric-mod/versions/releases.json); how the builds work is in [the ports' README](../../fabric-mod/versions/ports/README.md).

Last tested: 2026-12-30, on Linux with software OpenGL.

## What the columns mean

- **Mod file**: the build that players of this release get. It was tested on each release it covers, not only on the one it was compiled for.
- **Java**: what the launcher starts it with.
- **Hooks**: the real game started with the finished file, every hook found its place, and every class, method and field of the game that Maple uses exists there (`checkHooks`).
- **Launcher**: the launcher's own code installed the release, put Maple in and started it to Maple's first screen. Fabric's version list was a local copy, and Fabric API was put in by hand, because those two servers can't be reached from the test machine. On Linux; the class path separator and the native libraries were changed for that.
- **Played**: joined a local server with all mods switched on, and looked at pictures of the HUD, a fight, blocking, the player list, both third-person views, the inventory, a screenshot, Maple's menu and the pause menu.

The starts through the launcher came last and showed a few faults (title and welcome screens on 1.9 to 1.13.2, the player's face on 1.20 to 1.21.1, the light on the player figure on 1.14 to 1.16.5). They were fixed and looked at again on one or more releases of each group; the worlds were not played again after these fixes.

| Minecraft | Mod file | Java | Loader | Hooks | Launcher | Played | Limits |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 26.4.1 | 26.4 | 25 | Fabric | yes | yes | yes | A, V |
| 26.4 | 26.4 | 25 | Fabric | yes | yes | yes | A, V |
| 26.3 | 26.3 | 25 | Fabric | yes | yes | yes | A, V |
| 26.2 | 26.2 | 25 | Fabric | yes | yes | yes | V |
| 26.1.2 | 26.1 | 25 | Fabric | yes | yes | yes | - |
| 26.1.1 | 26.1 | 25 | Fabric | yes | yes | yes | - |
| 26.1 | 26.1 | 25 | Fabric | yes | yes | yes | - |
| 1.21.11 | 1.21.11 | 21 | Fabric | yes | yes | yes | - |
| 1.21.10 | 1.21.10 | 21 | Fabric | yes | yes | yes | - |
| 1.21.9 | 1.21.10 | 21 | Fabric | yes | yes | yes | - |
| 1.21.8 | 1.21.8 | 21 | Fabric | yes | yes | yes | - |
| 1.21.7 | 1.21.8 | 21 | Fabric | yes | yes | yes | - |
| 1.21.6 | 1.21.8 | 21 | Fabric | yes | yes | yes | - |
| 1.21.5 | 1.21.5 | 21 | Fabric | yes | yes | yes | - |
| 1.21.4 | 1.21.4 | 21 | Fabric | yes | yes | yes | - |
| 1.21.3 | 1.21.3 | 21 | Fabric | yes | yes | yes | - |
| 1.21.2 | 1.21.3 | 21 | Fabric | yes | yes | yes | - |
| 1.21.1 | 1.21.1 | 21 | Fabric | yes | yes | yes | - |
| 1.21 | 1.21.1 | 21 | Fabric | yes | yes | yes | - |
| 1.20.6 | 1.20.6 | 21 | Fabric | yes | yes | yes | - |
| 1.20.5 | 1.20.6 | 21 | Fabric | yes | yes | yes | - |
| 1.20.4 | 1.20.4 | 17 | Fabric | yes | yes | yes | - |
| 1.20.3 | 1.20.4 | 17 | Fabric | yes | yes | yes | - |
| 1.20.2 | 1.20.2 | 17 | Fabric | yes | yes | yes | - |
| 1.20.1 | 1.20.1 | 17 | Fabric | yes | yes | yes | - |
| 1.20 | 1.20.1 | 17 | Fabric | yes | yes | yes | - |
| 1.19.4 | 1.19.4 | 17 | Fabric | yes | yes | yes | - |
| 1.19.3 | 1.19.3 | 17 | Fabric | yes | yes | yes | - |
| 1.19.2 | 1.19.2 | 17 | Fabric | yes | yes | yes | - |
| 1.19.1 | 1.19.2 | 17 | Fabric | yes | yes | yes | - |
| 1.19 | 1.19 | 17 | Fabric | yes | yes | yes | - |
| 1.18.2 | 1.18.2 | 17 | Fabric | yes | yes | yes | - |
| 1.18.1 | 1.18.1 | 17 | Fabric | yes | yes | yes | - |
| 1.18 | 1.18.1 | 17 | Fabric | yes | yes | yes | - |
| 1.17.1 | 1.17.1 | 17 | Fabric | yes | yes | yes | - |
| 1.17 | 1.17.1 | 17 | Fabric | yes | yes | yes | - |
| 1.16.5 | 1.16.5 | 17 | Fabric | yes | yes | yes | - |
| 1.16.4 | 1.16.5 | 17 | Fabric | yes | yes | yes | - |
| 1.16.3 | 1.16.5 | 17 | Fabric | yes | yes | yes | - |
| 1.16.2 | 1.16.5 | 17 | Fabric | yes | yes | yes | - |
| 1.16.1 | 1.16.1 | 17 | Fabric | yes | yes | yes | - |
| 1.16 | 1.16.1 | 17 | Fabric | yes | yes | yes | - |
| 1.15.2 | 1.15.2 | 17 | Fabric | yes | yes | yes | - |
| 1.15.1 | 1.15.1 | 17 | Fabric | yes | yes | yes | - |
| 1.15 | 1.15.1 | 17 | Fabric | yes | yes | yes | - |
| 1.14.4 | 1.14.4 | 17 | Fabric | yes | yes | yes | - |
| 1.14.3 | 1.14.3 | 17 | Fabric | yes | yes | yes | A |
| 1.14.2 | 1.14.3 | 17 | Fabric | yes | yes | yes | A |
| 1.14.1 | 1.14.3 | 17 | Fabric | yes | yes | yes | A |
| 1.14 | 1.14.3 | 17 | Fabric | yes | yes | yes | A |
| 1.13.2 | 1.13.2 | 8 | Legacy Fabric | yes | yes | yes | A, B, C, D |
| 1.13.1 | 1.13.2 | 8 | Legacy Fabric | yes | yes | yes | A, B, C, D |
| 1.13 | 1.13 | 8 | Legacy Fabric | yes | yes | yes | A, B, C, D |
| 1.12.2 | 1.12.2 | 8 | Legacy Fabric | yes | yes | yes | A2, D |
| 1.12.1 | 1.12.2 | 8 | Legacy Fabric | yes | yes | yes | A2, D |
| 1.12 | 1.12.2 | 8 | Legacy Fabric | yes | yes | yes | A2, D |
| 1.11.2 | 1.11.2 | 8 | Legacy Fabric | yes | yes | yes | A2, D |
| 1.11.1 | 1.11.2 | 8 | Legacy Fabric | yes | yes | yes | A2, D |
| 1.11 | 1.11.2 | 8 | Legacy Fabric | yes | yes | yes | A2, D |
| 1.10.2 | 1.10.2 | 8 | Legacy Fabric | yes | yes | yes | A2, D |
| 1.10.1 | 1.10.2 | 8 | Legacy Fabric | yes | yes | yes | A2, D |
| 1.10 | 1.10.2 | 8 | Legacy Fabric | yes | yes | yes | A2, D |
| 1.9.4 | 1.9.4 | 8 | Legacy Fabric | yes | yes | yes | A2, D |
| 1.9.3 | 1.9.4 | 8 | Legacy Fabric | yes | yes | yes | A2, D |
| 1.9.2 | 1.9.2 | 8 | Legacy Fabric | yes | yes | yes | A2, D |
| 1.9.1 | 1.9.2 | 8 | Legacy Fabric | yes | yes | yes | A2, D |
| 1.9 | 1.9.2 | 8 | Legacy Fabric | yes | yes | yes | A2, D |
| 1.8.9 | 1.8.9 | 8 | Legacy Fabric | by its own tests | yes | in earlier work | A2, D |

## Limits

What is left out is missing from the mod list on that release. No switch is shown that does nothing.

| Mark | Releases | What is different |
| --- | --- | --- |
| A | 26.3 and newer, 1.14 to 1.14.3, 1.13 to 1.13.2 | Raw Mouse Input is left out. From 26.3 on the game always reads the mouse this way; the others have no way to do it |
| A2 | 1.8.9 to 1.12.2 | Raw Mouse Input is offered on Windows only |
| B | 1.13 to 1.13.2 | Held Keys is left out: the game does it by itself |
| C | 1.13 to 1.13.2 | Screenshot Tools has no Copy button |
| D | 1.8.9 to 1.13.2 | Has Waypoints and Profiles, but no Friends, wardrobe or cosmetics |
| V | 26.2 and newer | Tested with OpenGL only. Vulkan, which these releases also offer, was never tried |

Mods from other authors: the launcher offers none for 1.8.9 to 1.13.2, because Modrinth lists them for Fabric only from 1.14 on, and mods for Legacy Fabric use other names than Maple's files for 1.9 to 1.13.2.

## Not tested

- Windows, macOS and real graphics cards. Only 1.8.9 and 1.21.11 were started on a real Windows PC, with the launcher as it was before this list.
- Public servers, and singleplayer worlds on the ports.
- Each mod and each of its settings by itself. All mods were on together, and most of them were seen working in the pictures.
- Frame rates on the ports.
