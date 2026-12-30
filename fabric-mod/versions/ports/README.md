# One Maple for every Minecraft release

Maple supports every stable release from 1.8.9 to the newest one. The code is written once; a folder here says only what differs.

- `../releases.json` is the one list of supported releases. The launcher (Rust and TypeScript) and this build read it. A release that is not in it is not offered with Maple.
- `../../src` (Minecraft 1.21.11) is the source for 1.14 and newer.
- `../legacy-1.8.9/src` is the source for 1.9 to 1.13.2, and is itself the 1.8.9 build.
- Each folder with a `port.properties` is one mod file for one or more releases. It starts `from=` its neighbour, so a change of Minecraft is written down once, at the release where it happened, and every older (or, for 1.9 to 1.13.2, newer) port inherits it.

What works on which release, and how it was tested: [compatibility matrix](../../../docs/multiversion/compatibility-matrix.md).

## What a port holds

Applied in this order; every part is optional.

| File | Meaning |
| --- | --- |
| `port.properties` | `from`, `minecraft` (what it is compiled for), `range` (where its file runs), `java`, `fabric_api` |
| `removed.txt` | Files that this release has no use for |
| `renames.txt` | Names that Minecraft changed, everywhere at once |
| `edits/*.txt` | Small changes: `@@ path`, then the old lines between `<<<<` and `====`, the new ones up to `>>>>` |
| `src/` | Files that are new or too different to edit |
| `resources/`, `resource-renames.txt`, `resource-removed.txt` | The same for shaders and other resources |
| `replaced.txt` | Written by the build: which version of a file `src/` replaces |

When the shared source changes in a way a port no longer fits, the build stops and names the port, the file and the lines. Nothing is skipped silently. When only a file in `src/` is affected, bring the change over and confirm it with `gradle -Pport=<port> :<port>:portSources -PacceptReplaced`.

## Commands

Gradle 9.8 with Java 25 runs the build; Java 8, 17 and 21 are needed for the game itself. Build the shared Core first (`gradlew coreJava8Jar` in `fabric-mod`).

| Command | What it does |
| --- | --- |
| `gradle -Pport=1.20.4 :1.20.4:ship` | Builds the mod file |
| `gradle -Pport=1.20.4 :1.20.4:checkHooks [-Pon=1.20.3]` | Starts the real game with the finished file. Fails when a hook finds no target or the file uses something that this release does not have |
| `gradle -Pport=1.20.4 :1.20.4:play [-Pon=1.20.3] [-Pserver=127.0.0.1:25565]` | Starts the game to play |
| `gradle -Pport=1.21.11 checkReleases` | Compares `releases.json` with the ports |
| `gradle -Pport=1.21.11 bundle` | Packs all finished mod files into `fabric-mod/build/libs/maple-core-bundle.zip`, which the launcher embeds. Equal contents are stored once, so 36 builds take about 12 MB plus the native menu libraries |

`-Pon` tests the file that players get, not a new build. Without `-Pport` every port is set up, which downloads every Minecraft version.

## Adding a new release

1. Run the newest port on it: `gradle -Pport=26.4 :26.4:checkHooks -Pon=<release> -PfabricApi=<version>`.
2. **It passes:** widen `range` in that port's `port.properties` and add the release to `releases.json`.
3. **It fails:** make a folder with `from=` the newest port, and write down what changed. Compile errors and `checkHooks` say what that is.
4. Play it (`play`, then look at the HUD, the menus, the inventory, the third-person view) and add a line to the matrix. A hook that is found can still sit in the wrong place: 1.9 asks for the title screen in a condition that jumps the other way, and only opening the game showed it.
5. Run `checkReleases`, `bundle` and the launcher's tests.

A feature that cannot work on a release is left out of its mod list there and named in the matrix. It is never shown as a switch without effect.

## Good to know

- 1.14 to 1.16.5: Minecraft itself runs on Java 8, but Maple's file there needs Java 17. The launcher takes the version from `releases.json`.
- 1.9 to 1.13.2 use the names of Legacy Fabric's second generation (`net.legacyfabric.v2:intermediary`), with the normal Fabric loader. Third-party mods for Legacy Fabric use the first generation and do not fit.
- 1.9 to 1.13.2 need no Fabric API. Before 1.19, Fabric API on Maven is an empty file that names its parts.
- Fabric reads `~1.21.4` as "1.21.4 or any later 1.21". Give the exact release instead.
- 1.17 (not 1.17.1) crashes in the game itself when it is started with `--server`. Join from the menu there.
