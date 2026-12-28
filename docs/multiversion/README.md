# Maple Client multi-version foundation

This directory records the Minecraft release inventory and version-adapter boundary. The inventory contains **68 stable releases** published by Mojang from **1.8.9 through 26.4.1**. It is generated from the Mojang manifest and loader metadata by `tools/multiversion/Generate-MinecraftVersionMatrix.ps1`.

## Current qualification status

| Target | Build/package | Runtime qualification | Status |
| --- | --- | --- | --- |
| 1.8.9 / Legacy Fabric / Java 8 | Legacy adapter and shared Core build; `verifyLegacyArtifact` confirms Java 8 class files | Actual Java 8 client tested at compact and maximized sizes, GUI Small/Normal/Large/Auto; mouse open, Back and Escape return, repeated screen cycles and clean close. F3+T was sent and Maple remained live, but legacy Log4j configuration gave no reliable reload-completion evidence. Clicking an unauthenticated Realms error screen crashed in upstream `RealmsScreenProxy` (`NoSuchMethodError: RealmsButton.id`) | **Experimental, not supported** |
| 1.19.4 / Fabric / Java 17 | Separate PoseStack adapter builds; artifact check confirms adapter major 61 and embedded Core/API major 52 | Actual Java 17 client at 854×480 framebuffer (856×512 window) / Auto; title hook, mouse open, shared-Core screen, Escape return, repeated cycles and clean close | **Experimental, not supported** |
| 1.21.11 / Fabric / Java 21 | Full Windows `check` and `build` passed, including Java 8 Core boundary and remapped-JAR isolation | Client GameTest with `maple.worldTests=true` passed with native required/available and independently with native disabled/fallback required | **Build and GameTest verified on Windows/JDK 21**; not a cross-platform/manual support claim |
| Other inventory releases | No Maple adapter build | Not launched | **Unverified candidates** |

Core compilation or loader metadata alone is not a runtime support claim. Promote an adapter only after its matching build, package, required-runtime launch and functional checks pass. Neither 1.8.9 nor 1.19.4 is promoted here because 1.19.4 exposes only a foundation screen and 1.8.9 lacks most features (see [the feature tracker](../FEATURE_PARITY.md)).

## Shared contracts and artifacts

`fabric-mod/src/compatApi/java/dev/mapleclient/compat` defines the Java 8-compatible, host-independent `PlatformProvider`, immutable `PlatformDescriptor` and `PlatformCapability`. Core consumes this API through `RuntimeEnvironment.Provider`; Core does not import Minecraft, a loader, Mixin, graphics or launcher types. The descriptor defaults to an empty capability set so new adapters do not advertise unimplemented features.

`coreJava8Jar` packages the compatibility API and `src/core/java` into `fabric-mod/build/libs/maple-core-0.1.0-java8.jar`. `verifyCoreJava8` checks class-file major 52 and scans for host references. The 1.21.11 adapter consumes the same Core output. The two isolated adapters embed that jar in their own artifacts.

The 1.8.9 adapter lives in `fabric-mod/versions/legacy-1.8.9`. It targets Legacy Fabric and Legacy Yarn `1.8.9+build.604`, adds one vanilla-title entry, and opens a live runtime screen. It reuses `MapleDashboardDesign.layout`, `Appearance`/`MapleTheme` and `RuntimeEnvironment`; its Dashboard is the shared Maple-UI tree (see [the UI architecture](../architecture/maple-architecture-consolidation.md)). It also has the live HUD and the shared HUD editor (Right Shift in game), and a Maple Client button in the pause menu. It does not provide account, social, cosmetics or settings screens. Its screen/input/rendering glue uses the old mapped `Screen`, `TitleScreen` and `ButtonWidget` classes.

The 1.19.4 adapter lives in `fabric-mod/versions/fabric-1.19.4`. It is Fabric Loader-only and targets the Java 17/PoseStack generation. Its title Mixin, `Screen`, `PoseStack` renderer, font drawing and input/lifecycle glue stay in the version adapter. The runtime dashboard reads shared Core theme, layout and platform information. This is a minimal real adapter, not full feature parity.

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

## Reading the release matrix

`minecraft-releases.csv` includes release time, Java major and whether it came from Mojang metadata or was inferred, candidate loader versions, mapping/render/screen-input family estimates, build status, runtime status, limitations and compatibility status. Fabric, Legacy Fabric, Quilt, NeoForge and Forge candidate fields are metadata observations. `LoaderCandidateEvidence` states that their presence does not establish a Maple adapter or loader/version compatibility. NeoForge candidates are matched by version prefix from Maven metadata; Forge latest/recommended values come from its promotions endpoint. The checked-in loader candidate snapshot is from the last complete generation on 2026-12-27; a refresh attempt during this increment failed because PowerShell could not resolve the metadata host, so the prior candidate values were preserved and only verification fields were refreshed offline.

The family columns guide investigation. They are not a source-level signature audit of all 68 versions. Exact mappings, loader/API availability, Java requirements, screen hooks and rendering calls must be checked against target artifacts when starting an adapter. Regenerate the inventory before release decisions because loader metadata changes.

## Adapter family plan

| Family | Representative releases | Integration direction | Current state |
| --- | --- | --- | --- |
| Legacy GUI / LWJGL 2 | 1.8.9–1.12.2 | Legacy Fabric adapter, Java 8 Core, version-specific screen/input/GL glue | 1.8.9 build and Java 8 runtime smoke tested; experimental because feature coverage and upstream Realms/logging issues remain |
| Transition / legacy-to-modern GUI | 1.13–1.16.5 | Separate cohort after mappings, loader and rendering verification; Forge may be required for individual releases | Not implemented |
| PoseStack GUI | 1.17–1.19.4 | Java 17 adapter with version-specific screen/rendering glue | 1.19.4 build and Java 17 launch/screen smoke tested; experimental |
| GuiGraphics generation | 1.20–1.21.5 | Java 17/21 cohorts and mappings/API verification | Not implemented |
| RenderPipelines generation | 1.21.6–1.21.11 | Modern Fabric adapter family | 1.21.11 exists; other releases unimplemented |
| Post-numbering 26.x | 26.1 onward | Treat as a new API generation until mapped sources and launch behavior are verified | Not implemented |

These groupings are not compatibility promises. Mod dependencies and feature support need per-release metadata before launcher selection or automatic mod management is enabled.

## Runtime screenshots

These files are screenshots captured from running Minecraft windows. Their dimensions are the Minecraft framebuffer, excluding the Windows title bar. The 1.8.9 multi-size captures show layout after the text inset fix but before the final orange section-heading contrast adjustment; the final 854×480 Auto capture includes that adjustment. The 1.19.4 captures are from its Java 17 runtime launch at 854×480 / Auto (856×512 window).

| Target and screen | Capture |
| --- | --- |
| 1.8.9 vanilla title with Maple entry | ![Minecraft 1.8.9 title and Maple entry](screenshots/legacy-1.8.9-title-auto-854x480.png) |
| 1.8.9 shared-Core screen, final Auto | ![Minecraft 1.8.9 shared-Core screen](screenshots/legacy-1.8.9-dashboard-auto-854x480.png) |
| 1.8.9 compact and maximized layout captures | [854×480](screenshots/legacy-1.8.9-dashboard-capture-854x480.png), [1440×829 capture 1](screenshots/legacy-1.8.9-dashboard-capture-1440x829-01.png), [capture 2](screenshots/legacy-1.8.9-dashboard-capture-1440x829-02.png), [capture 3](screenshots/legacy-1.8.9-dashboard-capture-1440x829-03.png) |
| 1.19.4 vanilla title with Maple entry | ![Minecraft 1.19.4 title and Maple entry](screenshots/fabric-1.19.4-title-auto-854x480.png) |
| 1.19.4 shared-Core screen | ![Minecraft 1.19.4 shared-Core screen](screenshots/fabric-1.19.4-dashboard-auto-854x480.png) |

## Verification performed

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
