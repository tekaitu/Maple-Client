# Maple on every Minecraft release

- [Compatibility matrix](compatibility-matrix.md): what works on which of the 68 releases from 1.8.9 to 26.4.1, and how it was tested.
- [How the builds work, and how to add a release](../../fabric-mod/versions/ports/README.md).
- [`releases.json`](../../fabric-mod/versions/releases.json): the one list that the mod builds and the launcher read.

## Shared contracts and artifacts

`fabric-mod/src/compatApi/java/dev/mapleclient/compat` defines the Java 8-compatible, host-independent `PlatformProvider`, immutable `PlatformDescriptor` and `PlatformCapability`. Core consumes this API through `RuntimeEnvironment.Provider`; Core does not import Minecraft, a loader, Mixin, graphics or launcher types. The descriptor defaults to an empty capability set so new adapters do not advertise unimplemented features.

`coreJava8Jar` packages the compatibility API and `src/core/java` into `fabric-mod/build/libs/maple-core-0.1.0-java8.jar`. `verifyCoreJava8` checks class-file major 52 and scans for host references. The 1.21.11 adapter consumes the same Core output. The two isolated adapters embed that jar in their own artifacts.

The 1.8.9 adapter lives in `fabric-mod/versions/legacy-1.8.9`. It targets Legacy Fabric and Legacy Yarn `1.8.9+build.604`, adds one vanilla-title entry, and opens a live runtime screen. It reuses `MapleDashboardDesign.layout`, `Appearance`/`MapleTheme` and `RuntimeEnvironment`; its Dashboard is the shared Maple-UI tree (see [the UI architecture](../architecture/maple-architecture-consolidation.md)). It also has the live HUD and the shared HUD editor (Right Shift in game), and a Maple Client button in the pause menu. It does not provide account, social, cosmetics or settings screens. Its screen/input/rendering glue uses the old mapped `Screen`, `TitleScreen` and `ButtonWidget` classes.

`fabric-mod/versions/fabric-1.19.4` is an early experiment with one screen. The full 1.19.4 build is `fabric-mod/versions/ports/1.19.4`, and the launcher uses only that one.

Build both artifacts from a JDK 21 Gradle host after producing Core:

```powershell
cd fabric-mod
./gradlew.bat coreJava8Jar verifyCoreJava8
./gradlew.bat -p versions/legacy-1.8.9 build verifyLegacyArtifact
./gradlew.bat -p versions/fabric-1.19.4 build verifyAdapterArtifact
```

Run the clients with separate required Java runtimes:

```powershell
./gradlew.bat -p versions/legacy-1.8.9 runClient -PmapleJava8Home='C:\path\to\jdk8'
./gradlew.bat -p versions/fabric-1.19.4 runClient -PmapleJava17Home='C:\path\to\jdk17'
```

The Java executable property only changes the forked Minecraft client. Gradle remains on a modern JDK.

## The loader inventory

`minecraft-releases.csv` lists release dates, Java versions and the loaders that exist for each release. `tools/multiversion/Generate-MinecraftVersionMatrix.ps1` wrote it on 2026-12-27, before the ports existed. Its status columns are out of date, and it says that 1.9 to 1.13.2 have no loader: Legacy Fabric's second generation of names (`net.legacyfabric.v2`) covers them. Use the compatibility matrix for what Maple supports.

## Early screenshots (before the ports)

These files are screenshots captured from running Minecraft windows. Their dimensions are the Minecraft framebuffer, excluding the Windows title bar. The 1.8.9 multi-size captures show layout after the text inset fix but before the final orange section-heading contrast adjustment; the final 854×480 Auto capture includes that adjustment. The 1.19.4 captures are from its Java 17 runtime launch at 854×480 / Auto (856×512 window).

| Target and screen | Capture |
| --- | --- |
| 1.8.9 vanilla title with Maple entry | ![Minecraft 1.8.9 title and Maple entry](screenshots/legacy-1.8.9-title-auto-854x480.png) |
| 1.8.9 shared-Core screen, final Auto | ![Minecraft 1.8.9 shared-Core screen](screenshots/legacy-1.8.9-dashboard-auto-854x480.png) |
| 1.8.9 compact and maximized layout captures | [854×480](screenshots/legacy-1.8.9-dashboard-capture-854x480.png), [1440×829 capture 1](screenshots/legacy-1.8.9-dashboard-capture-1440x829-01.png), [capture 2](screenshots/legacy-1.8.9-dashboard-capture-1440x829-02.png), [capture 3](screenshots/legacy-1.8.9-dashboard-capture-1440x829-03.png) |
| 1.19.4 vanilla title with Maple entry | ![Minecraft 1.19.4 title and Maple entry](screenshots/fabric-1.19.4-title-auto-854x480.png) |
| 1.19.4 shared-Core screen | ![Minecraft 1.19.4 shared-Core screen](screenshots/fabric-1.19.4-dashboard-auto-854x480.png) |

## Early verification (before the ports)

- Main 1.21.11 `check build verifyCoreJava8 verifyRemapJarIsolation`: passed on Windows/JDK 21. Existing unit tests, Core boundary, Services independence, no-Fabric compile/smoke and remapped artifact isolation remained enabled.
- 1.8.9 `build verifyLegacyArtifact`: passed; Java 8 client showed runtime major 8 and closed with Gradle success. Title button did not overlap vanilla controls. Mouse open, Back, Escape, repeated screen cycles and the GUI-scale/window-size inspection passed. The reload key was sent and the screen survived, but completion was not independently logged. The Realms crash report is specifically from clicking the unauthenticated Realms error screen, not the Maple screen.
- 1.19.4 `build verifyAdapterArtifact`: passed. Java 17 client loaded the adapter, opened the shared-Core screen, returned with Escape, repeated the screen cycle and shut down cleanly. Dev authentication returned HTTP 401 for user properties; there was no adapter crash.
- 1.21.11 native-required GameTest and independent fallback-required GameTest ran with `maple.worldTests=true` and passed. Native log reported `nativeAvailable=true`; fallback log reported `nativeAvailable=false`. Both started and exercised an integrated world.
- No GitHub Actions, Linux or macOS jobs were run during this local increment.

## Launcher and native UI boundaries

The launcher’s future responsibility is to select a pinned Maple adapter artifact and matching Java runtime, validate loader/mod constraints and report incompatibilities without deleting user mods. This change does not alter launcher installation behavior.

Maple-UI remains an independent Rust repository. Native artifacts need per-OS/architecture builds compatible with the target JVM. The 1.8.9 Dashboard needs the native library and shows an "unavailable" message without it; the 1.19.4 adapter does not use it. The Java capability contract does not assert cross-version native compatibility. The Java bridge and the native library must be on the same native API version; `JniContractTest` checks every declared signature.

## Sources

- [Mojang version manifest](https://piston-meta.mojang.com/mc/game/version_manifest_v2.json)
- [Legacy Fabric usage and mapping/dependency coordinates](https://legacyfabric.net/usage.html)
- [Fabric 1.19.4 release notes](https://www.fabricmc.net/2023/03/01/1194.html)
- [Minecraft 1.19.4 Screen mappings](https://mappings.dev/1.19.4/net/minecraft/client/gui/screens/Screen.html)
- [Mojang Java 21 requirement introduced for 1.20.5](https://www.minecraft.net/fr-fr/article/minecraft-java-edition-1-20-5)
- [Mojang 26.4 release notes](https://www.minecraft.net/en-us/article/minecraft-java-edition-26-4)
