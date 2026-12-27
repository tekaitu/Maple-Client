[CmdletBinding()]
param(
    [string] $OutputPath = (Join-Path $PSScriptRoot '..\..\docs\multiversion\minecraft-releases.csv'),
    [int] $MaxVersions = 0
)

$ErrorActionPreference = 'Stop'

function Get-LatestLoader {
    param([string] $BaseUri, [string] $GameVersion)
    try {
        $response = Invoke-RestMethod -Uri ($BaseUri + [uri]::EscapeDataString($GameVersion)) -TimeoutSec 15
        if ($response -is [array] -and $response.Length -gt 0) {
            $first = $response[0]
        } else {
            $first = $response
        }
        if ($first.loader.version) { return [string] $first.loader.version }
    } catch {
        return ''
    }
    return ''
}

function Get-InferredJavaMajor {
    param([string] $GameVersion)
    if ($GameVersion -match '^26\.') { return 25 }
    $parts = $GameVersion.Split('.')
    if ($parts.Length -lt 2) { return 0 }
    $minor = [int] $parts[1]
    if ($minor -le 16) { return 8 }
    if ($minor -eq 17) { return 16 }
    if ($minor -le 20) {
        $patch = if ($parts.Length -gt 2) { [int] $parts[2] } else { 0 }
        if ($minor -lt 20 -or $patch -le 4) { return 17 }
        return 21
    }
    return 21
}

function Get-LatestQuiltCandidate {
    param([string] $GameVersion)
    try {
        $response = Invoke-RestMethod -Uri ('https://meta.quiltmc.org/v3/versions/loader/' + [uri]::EscapeDataString($GameVersion)) -TimeoutSec 30
        $winner = ''
        $winnerCore = [version] '0.0.0.0'
        $winnerStable = $false
        foreach ($item in $response) {
            $loaderVersion = [string] $item.loader.version
            if ($loaderVersion -match '^(\d+(?:\.\d+){1,3})(?:[-+].*)?$') {
                try {
                    $candidateCore = [version] $Matches[1]
                    $candidateStable = ($loaderVersion -notmatch '[-+]')
                    if ($candidateCore -gt $winnerCore -or ($candidateCore -eq $winnerCore -and $candidateStable -and -not $winnerStable)) {
                        $winner = $loaderVersion
                        $winnerCore = $candidateCore
                        $winnerStable = $candidateStable
                    }
                } catch { }
            }
        }
        if ($winner) { return $winner }
    } catch { }
    return ''
}

function Get-NeoForgeCandidate {
    param([string] $GameVersion, [string[]] $MavenVersions)
    $prefix = ''
    if ($GameVersion -match '^1\.(\d+)\.(\d+)$' -and [int] $Matches[1] -ge 20) {
        $prefix = $Matches[1] + '.' + $Matches[2] + '.'
    } elseif ($GameVersion -match '^26\.(\d+)\.(\d+)$') {
        $prefix = '26.' + $Matches[1] + '.' + $Matches[2] + '.'
    }
    if (-not $prefix) { return '' }
    $matches = @($MavenVersions | Where-Object { $_.StartsWith($prefix, [StringComparison]::Ordinal) })
    if ($matches.Count -eq 0) { return '' }
    # Maven metadata preserves publication order; last matching coordinate is the latest observed candidate.
    return $matches[-1]
}

function Get-AdapterFamily {
    param([string] $GameVersion)
    if ($GameVersion -match '^26\.') { return 'post-1.21 versioned adapter; API generation must be verified' }
    if ($GameVersion -match '^1\.21\.(?:[6-9]|1[0-9])$') { return 'modern Fabric / render-pipeline generation' }
    if ($GameVersion -match '^1\.2[01]\.') { return 'modern Fabric / GuiGraphics generation' }
    if ($GameVersion -match '^1\.1[789]\.') { return 'modern Fabric / PoseStack generation' }
    if ($GameVersion -match '^1\.(?:8|9|10|11|12|13)(?:\.|$)') { return 'Legacy Fabric / legacy GUI generation' }
    return 'Fabric generation; version adapter required'
}

function Get-ScreenInputFamily {
    param([string] $GameVersion)
    if ($GameVersion -match '^26\.') { return 'Screen/input lifecycle requires target-version source verification' }
    if ($GameVersion -match '^1\.21\.(?:[6-9]|1[0-9])$') { return 'Screen + GuiGraphics + RenderPipelines; version-specific input hooks' }
    if ($GameVersion -match '^1\.2[01]\.') { return 'Screen + GuiGraphics; version-specific input hooks' }
    if ($GameVersion -match '^1\.1[789]\.') { return 'Screen + PoseStack-era GUI; GLFW input' }
    if ($GameVersion -match '^1\.(?:8|9|10|11|12)(?:\.|$)') { return 'GuiScreen-era lifecycle; LWJGL 2 key/mouse translation' }
    if ($GameVersion -match '^1\.(?:13|14|15|16)(?:\.|$)') { return 'legacy-to-modern Screen transition; LWJGL 3/GLFW input' }
    return 'Version-specific screen and input contract required'
}

function Get-RenderingFamily {
    param([string] $GameVersion)
    if ($GameVersion -match '^26\.') { return 'post-1.21 rendering contract not yet verified' }
    if ($GameVersion -match '^1\.21\.(?:[6-9]|1[0-9])$') { return 'RenderPipelines generation' }
    if ($GameVersion -match '^1\.2[01]\.') { return 'GuiGraphics / render-system generation' }
    if ($GameVersion -match '^1\.1[789]\.') { return 'modern LWJGL 3 + PoseStack era' }
    if ($GameVersion -match '^1\.(?:8|9|10|11|12)(?:\.|$)') { return 'LWJGL 2 / legacy Tessellator and GlStateManager era' }
    if ($GameVersion -match '^1\.(?:13|14|15|16)(?:\.|$)') { return 'LWJGL 3 transition / Tessellator and RenderSystem era' }
    return 'Version-specific rendering contract required'
}

$manifestUri = 'https://piston-meta.mojang.com/mc/game/version_manifest_v2.json'
$manifest = Invoke-RestMethod -Uri $manifestUri -TimeoutSec 30
$releaseEntries = @($manifest.versions | Where-Object { $_.type -eq 'release' })
$startIndex = -1
for ($i = 0; $i -lt $releaseEntries.Count; $i++) {
    if ($releaseEntries[$i].id -eq '1.8.9') { $startIndex = $i; break }
}
if ($startIndex -lt 0) { throw 'Mojang manifest no longer contains the requested starting release 1.8.9.' }

# The manifest is newest-first. Include every published stable release from 1.8.9 through latest.
$selectedEntries = @($releaseEntries[0..$startIndex])
[array]::Reverse($selectedEntries)
if ($MaxVersions -gt 0 -and $selectedEntries.Count -gt $MaxVersions) {
    $selectedEntries = @($selectedEntries | Select-Object -Last $MaxVersions)
}

$forgePromotions = $null
try {
    $forgePromotions = Invoke-RestMethod -Uri 'https://files.minecraftforge.net/net/minecraftforge/forge/promotions_slim.json' -TimeoutSec 20
} catch {
    Write-Warning "Forge promotions unavailable: $($_.Exception.Message)"
}

$fabricBase = 'https://meta.fabricmc.net/v2/versions/loader/'
$legacyBase = 'https://meta.legacyfabric.net/v2/versions/loader/'
$neoForgeMavenVersions = @()
try {
    $neoForgeXml = [xml](Invoke-WebRequest -Uri 'https://maven.neoforged.net/releases/net/neoforged/neoforge/maven-metadata.xml' -TimeoutSec 30).Content
    $neoForgeMavenVersions = @($neoForgeXml.metadata.versioning.versions.version | ForEach-Object { [string] $_ })
} catch {
    Write-Warning "NeoForge Maven metadata unavailable: $($_.Exception.Message)"
}

$rows = foreach ($entry in $selectedEntries) {
    $version = [string] $entry.id
    $metadata = Invoke-RestMethod -Uri $entry.url -TimeoutSec 20
    $legacyPreferred = $version -match '^1\.(?:8|9|10|11|12|13)(?:\.|$)'
    $legacyLoader = Get-LatestLoader -BaseUri $legacyBase -GameVersion $version
    $fabricLoader = Get-LatestLoader -BaseUri $fabricBase -GameVersion $version
    $quiltLoader = Get-LatestQuiltCandidate -GameVersion $version
    $neoForgeLoader = Get-NeoForgeCandidate -GameVersion $version -MavenVersions $neoForgeMavenVersions
    $loaderProject = ''
    $loaderVersion = ''
    if ($legacyPreferred -and $legacyLoader) {
        $loaderProject = 'Legacy Fabric'
        $loaderVersion = $legacyLoader
    } elseif ($fabricLoader) {
        $loaderProject = 'Fabric'
        $loaderVersion = $fabricLoader
    } elseif ($legacyLoader) {
        $loaderProject = 'Legacy Fabric'
        $loaderVersion = $legacyLoader
    }

    $javaMajor = 0
    $javaEvidence = 'Mojang version metadata'
    if ($metadata.javaVersion -and $metadata.javaVersion.majorVersion) {
        $javaMajor = [int] $metadata.javaVersion.majorVersion
    } else {
        $javaMajor = Get-InferredJavaMajor -GameVersion $version
        $javaEvidence = 'Inferred from Minecraft runtime generation; verify before release'
    }

    $forgeLatest = ''
    $forgeRecommended = ''
    if ($forgePromotions -and $forgePromotions.promos) {
        $forgeLatestProperty = $forgePromotions.promos.PSObject.Properties[$version + '-latest']
        $forgeRecommendedProperty = $forgePromotions.promos.PSObject.Properties[$version + '-recommended']
        if ($forgeLatestProperty) { $forgeLatest = [string] $forgeLatestProperty.Value }
        if ($forgeRecommendedProperty) { $forgeRecommended = [string] $forgeRecommendedProperty.Value }
    }

    $mappingFamily = if ($loaderProject -eq 'Legacy Fabric') {
        'Legacy Yarn v2 + Legacy Fabric intermediary; pin exact mapping build in adapter'
    } elseif ($version -match '^26\.') {
        'Mojang unobfuscated namespace; verify remapping with the selected loader/toolchain'
    } elseif ($loaderProject -eq 'Fabric') {
        'Fabric intermediary; adapter pins Yarn or Mojang mappings'
    } else {
        'No Fabric mapping metadata found; loader and mappings need manual selection'
    }

    $loaderCandidates = @(
        if ($fabricLoader) { "Fabric $fabricLoader" } else { 'Fabric unavailable in queried metadata' }
        if ($legacyLoader) { "Legacy Fabric $legacyLoader" } else { 'Legacy Fabric unavailable in queried metadata' }
        if ($quiltLoader) { "Quilt $quiltLoader" } else { 'Quilt unavailable in queried metadata' }
        if ($neoForgeLoader) { "NeoForge $neoForgeLoader" } else { 'NeoForge unavailable in queried metadata' }
        if ($forgeLatest -or $forgeRecommended) {
            "Forge latest=$forgeLatest recommended=$forgeRecommended"
        } else { 'Forge promotion unavailable for this release' }
    ) -join '; '

    $buildStatus = 'No adapter implemented; no Maple build attempted for this release'
    $runtimeStatus = 'Not launched; loader metadata is candidate information only'
    $limitations = 'No version adapter or product features verified'
    $compatibilityStatus = 'Unverified'
    $supportClaim = 'Unverified candidate; do not select as a supported Maple target'
    if ($version -eq '1.8.9') {
        $buildStatus = 'Legacy Fabric adapter builds and packages; verifyLegacyArtifact passed; Core and adapter class files are Java 8 major 52'
        $runtimeStatus = 'Windows Java 8 client launched; Maple screen opened by mouse; Escape and Back returned to vanilla; repeated cycles, compact/large window layouts, and Small/Normal/Large/Auto GUI scales manually checked. F3+T sent; legacy Log4j prevents reliable reload completion log confirmation; clean shutdown passed'
        $limitations = 'Foundation runtime screen only; no product parity, services, native UI, cosmetics, social, HUD, settings, or auth. Unauthenticated Realms error-screen click crashed in upstream RealmsScreenProxy (NoSuchMethodError RealmsButton.id); Legacy Fabric/1.8.9 Log4j and Twitch initialization warnings remain'
        $compatibilityStatus = 'Experimental'
        $supportClaim = 'Experimental only; not supported'
    } elseif ($version -eq '1.19.4') {
        $buildStatus = 'Separate Fabric adapter builds and packages; verifyAdapterArtifact passed; adapter class files are Java 17 major 61 and embedded Core/API are Java 8 major 52'
        $runtimeStatus = 'Windows Java 17 client launched; title hook and shared-Core screen opened by mouse; Escape returned to vanilla; repeated open/close and clean shutdown passed at 856x512 / Auto GUI scale'
        $limitations = 'PoseStack-generation foundation screen only; no full Maple feature parity. Runtime was checked on one Windows window size and Auto GUI scale; no in-world/GameTest or other OS verification'
        $compatibilityStatus = 'Experimental'
        $supportClaim = 'Experimental adapter; not supported'
    } elseif ($version -eq '1.21.11') {
        $buildStatus = 'Windows JDK 21 full check/build passed, including Core Java 8 and remapped-JAR isolation checks'
        $runtimeStatus = 'Windows client GameTest passed with maple.worldTests=true in required-native mode and independently with native disabled / fallback required. Native run reported nativeAvailable=true; fallback reported nativeAvailable=false'
        $limitations = 'This verification was on Windows only. No new cross-platform jobs were run; manual native screen verification and external authentication remain outside the GameTest result'
        $compatibilityStatus = 'Build and GameTest verified on Windows/JDK 21'
        $supportClaim = 'Existing project target; verification in this change is Windows development/GameTest only'
    }

    [pscustomobject] @{
        MinecraftVersion = $version
        ReleaseTime = [string] $entry.releaseTime
        RequiredJavaMajor = $javaMajor
        JavaEvidence = $javaEvidence
        CandidateLoader = $loaderProject
        CandidateLoaderVersion = $loaderVersion
        FabricLoaderCandidate = $fabricLoader
        LegacyFabricLoaderCandidate = $legacyLoader
        QuiltLoaderCandidate = $quiltLoader
        NeoForgeLoaderCandidate = $neoForgeLoader
        ForgeLatest = $forgeLatest
        ForgeRecommended = $forgeRecommended
        LoaderAvailability = $loaderCandidates
        LoaderCandidateEvidence = 'Queried loader registry/Maven metadata candidate only; version presence does not verify a Maple adapter'
        MappingFamily = $mappingFamily
        AdapterFamily = Get-AdapterFamily -GameVersion $version
        RenderingFamily = Get-RenderingFamily -GameVersion $version
        ScreenInputFamily = Get-ScreenInputFamily -GameVersion $version
        BuildStatus = $buildStatus
        RuntimeVerificationStatus = $runtimeStatus
        FeatureLimitations = $limitations
        CompatibilityStatus = $compatibilityStatus
        SupportClaim = $supportClaim
    }
}

$resolvedOutput = [System.IO.Path]::GetFullPath($OutputPath)
$parent = Split-Path -Parent $resolvedOutput
New-Item -ItemType Directory -Path $parent -Force | Out-Null
$rows | Export-Csv -LiteralPath $resolvedOutput -Encoding utf8
Write-Host "Wrote $($rows.Count) Minecraft releases, from $($rows[0].MinecraftVersion) through $($rows[-1].MinecraftVersion), to $resolvedOutput"
