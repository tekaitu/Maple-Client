import { useSyncExternalStore } from "react";
import type { InstalledMod, InstanceView, ModVersion } from "../api/types";
import { requiredJava } from "./instances";

export type CrashSeverity = "critical" | "warning" | "info";

export interface CrashAnalysisResult {
  matched: boolean;
  code: string;
  title: string;
  severity: CrashSeverity;
  confidence: "high" | "medium" | "low";
  explanation: string;
  implicatedMods: string[];
  evidence: string[];
  steps: string[];
}

const MOD_NAME_PATTERNS = [
  /Mod ['"]([^'"]{2,64})['"]/gi,
  /at\s+[a-z0-9_.]+\.([a-z0-9_-]+)\.[A-Z][A-Za-z0-9_]*\(/g,
  /mods\/([a-zA-Z0-9._+-]+\.jar)/gi,
  /Incompatible mods found![\s\S]{0,600}?- Mod '([^']+)'/gi,
];

function extractImplicatedMods(text: string): string[] {
  const found = new Set<string>();
  const skip = new Set(["minecraft", "java", "fabricloader", "mixin", "netty", "lwjgl", "glfw", "lang", "util"]);
  for (const pat of MOD_NAME_PATTERNS) {
    pat.lastIndex = 0;
    let m: RegExpExecArray | null;
    while ((m = pat.exec(text)) !== null) {
      const candidate = (m[1] ?? "").trim();
      if (!candidate || candidate.length < 3 || skip.has(candidate.toLowerCase())) continue;
      found.add(candidate);
      if (found.size >= 8) return Array.from(found);
    }
  }
  return Array.from(found);
}

function grabEvidence(lines: string[], needles: string[]): string[] {
  const lowerNeedles = needles.map((n) => n.toLowerCase());
  const hits: string[] = [];
  for (const line of lines) {
    const l = line.toLowerCase();
    if (lowerNeedles.some((n) => l.includes(n))) {
      hits.push(line.trim().slice(0, 180));
      if (hits.length >= 4) break;
    }
  }
  return hits;
}

/** Client-side Crash Report Analyzer mirroring and expanding Rust crashlog.rs rules. */
export function analyzeCrashText(rawText: string, mcVersion?: string): CrashAnalysisResult {
  const text = rawText.trim();
  if (!text) {
    return {
      matched: false,
      code: "EMPTY",
      title: "No crash report text provided",
      severity: "info",
      confidence: "low",
      explanation: "Paste a Minecraft crash report or latest.log excerpt to analyze what happened.",
      implicatedMods: [],
      evidence: [],
      steps: ["Open your instance's crash-reports or logs folder and copy the newest file."],
    };
  }

  const lines = text.split(/\r?\n/);
  const lower = text.toLowerCase();
  const has = (...terms: string[]) => terms.some((t) => lower.includes(t.toLowerCase()));
  const implicatedMods = extractImplicatedMods(text);
  const javaNeed = mcVersion ? requiredJava(mcVersion) : 21;

  if (has("java.lang.OutOfMemoryError", "out of memory")) {
    return {
      matched: true,
      code: "OOM",
      title: "Minecraft ran out of memory",
      severity: "critical",
      confidence: "high",
      explanation: "The allocated Java heap filled up while loading assets, mods, chunks, or shaders.",
      implicatedMods,
      evidence: grabEvidence(lines, ["OutOfMemoryError", "heap space", "GC overhead"]),
      steps: [
        "Increase memory for this instance in Settings > Memory (e.g. 4–6 GB for modded 1.20+).",
        "Disable heavy resource packs or high-resolution shaders if memory is already near your PC limit.",
        "Avoid allocating more than 70% of your PC's total RAM.",
      ],
    };
  }

  if (has("could not reserve enough space", "could not create the java virtual machine", "invalid maximum heap size")) {
    return {
      matched: true,
      code: "JVM_RESERVE",
      title: "Java could not allocate the requested RAM",
      severity: "critical",
      confidence: "high",
      explanation: "The configured memory limit is higher than what Windows/OS or your JVM build can reserve.",
      implicatedMods: [],
      evidence: grabEvidence(lines, ["could not reserve", "could not create the java virtual machine", "heap size"]),
      steps: [
        "Lower the instance memory limit in Settings or Instance Editor (try 4096 MB).",
        "Close background apps using large amounts of RAM and retry.",
        "Confirm you are running a 64-bit Java installation.",
      ],
    };
  }

  if (has("unsupportedclassversionerror", "has been compiled by a more recent version of the java runtime")) {
    return {
      matched: true,
      code: "JAVA_VERSION",
      title: "Incompatible Java version",
      severity: "critical",
      confidence: "high",
      explanation: `Minecraft or an installed mod requires a newer Java runtime (Minecraft ${mcVersion || "1.20.5+"} expects Java ${javaNeed}).`,
      implicatedMods,
      evidence: grabEvidence(lines, ["UnsupportedClassVersionError", "compiled by a more recent version"]),
      steps: [
        `Switch to or install Java ${javaNeed} from Diagnostics > Java installations.`,
        "Check if this instance overrides a custom Java path pointing to an older JDK.",
      ],
    };
  }

  if (has("fabric-api") && has("missing", "requires any version", "requires version", "unmet dependency")) {
    return {
      matched: true,
      code: "MISSING_FABRIC_API",
      title: "Missing Fabric API dependency",
      severity: "critical",
      confidence: "high",
      explanation: "One or more Fabric mods require Fabric API to load, and it is missing or disabled in this instance.",
      implicatedMods,
      evidence: grabEvidence(lines, ["fabric-api", "requires", "missing"]),
      steps: [
        "Open Mods > Browse and install Fabric API matching your Minecraft version.",
        "If Fabric API is already installed, verify it is toggled on and matches your version.",
      ],
    };
  }

  if (has("incompatible mod set", "incompatible mods found", "modresolutionexception", "unmet dependency")) {
    return {
      matched: true,
      code: "MOD_CONFLICT",
      title: "Incompatible or conflicting mods",
      severity: "critical",
      confidence: "high",
      explanation: "Fabric Loader stopped because two mods conflict, are built for another Minecraft version, or miss a dependency.",
      implicatedMods,
      evidence: grabEvidence(lines, ["Incompatible mods", "ModResolutionException", "requires", "conflicts with"]),
      steps: [
        "Inspect the Mods Compatibility panel for mismatched versions or missing libraries.",
        "Disable or update the mods listed below, then launch again.",
      ],
    };
  }

  if (has("mixin apply failed", "mixinapplyerror", "invalidmixinexception", "mixintransformererror")) {
    return {
      matched: true,
      code: "MIXIN_FAILURE",
      title: "Mod Mixin patch failed",
      severity: "critical",
      confidence: "medium",
      explanation: "A mod tried to modify Minecraft code that didn't match what it expected — usually a version mismatch or conflict between two mods.",
      implicatedMods,
      evidence: grabEvidence(lines, ["Mixin apply", "MixinApplyError", "InvalidMixinException", "MixinTransformerError"]),
      steps: [
        "Update the implicated mod(s) for your exact Minecraft & Fabric Loader version.",
        "Temporarily disable recently added mods one at a time to isolate the conflict.",
      ],
    };
  }

  if (has("shader", "iris", "optifine", "gl_invalid")) {
    return {
      matched: true,
      code: "SHADER_GL",
      title: "Shader or OpenGL rendering error",
      severity: "warning",
      confidence: "medium",
      explanation: "A shader pack or rendering mod triggered an OpenGL error on your graphics driver.",
      implicatedMods,
      evidence: grabEvidence(lines, ["shader", "iris", "GL_INVALID", "opengl"]),
      steps: [
        "Disable your active shader pack or switch to a lighter shader profile.",
        "Update your GPU graphics driver from NVIDIA, AMD, or Intel.",
      ],
    };
  }

  if (has("exception_access_violation", "a fatal error has been detected by the java runtime", "hs_err_pid")) {
    return {
      matched: true,
      code: "NATIVE_JVM",
      title: "Native Java/GPU crash",
      severity: "critical",
      confidence: "medium",
      explanation: "Java exited inside native code, commonly caused by graphics drivers or incompatible native rendering libraries.",
      implicatedMods,
      evidence: grabEvidence(lines, ["EXCEPTION_ACCESS_VIOLATION", "fatal error has been detected", "Problematic frame"]),
      steps: [
        "Update your graphics driver and restart your PC.",
        "Try launching without shader/rendering optimization mods to confirm.",
        "Run instance file repair from Diagnostics to verify native libraries.",
      ],
    };
  }

  if (has("glfw error", "wglcreatecontext", "pixel format not accelerated")) {
    return {
      matched: true,
      code: "GLFW_GPU",
      title: "Graphics window initialization failed",
      severity: "critical",
      confidence: "high",
      explanation: "Minecraft could not open a hardware-accelerated OpenGL window.",
      implicatedMods: [],
      evidence: grabEvidence(lines, ["GLFW error", "wglCreateContext", "Pixel format"]),
      steps: [
        "Update your graphics card driver from the manufacturer's site.",
        "If on a laptop, ensure Java/Minecraft uses the dedicated GPU rather than an outdated fallback.",
      ],
    };
  }

  if (has("noclassdeffounderror", "classnotfoundexception")) {
    return {
      matched: true,
      code: "MISSING_CLASS",
      title: "Missing library mod or class",
      severity: "critical",
      confidence: "medium",
      explanation: "A mod referenced code from another mod or library that is not installed.",
      implicatedMods,
      evidence: grabEvidence(lines, ["NoClassDefFoundError", "ClassNotFoundException"]),
      steps: [
        "Check the mod's download page for required library dependencies (e.g., Fabric API, Cloth Config, Architectury).",
        "Verify no mods were accidentally left half-installed or disabled.",
      ],
    };
  }

  return {
    matched: false,
    code: "UNKNOWN",
    title: "No standard crash pattern matched",
    severity: "info",
    confidence: "low",
    explanation: "This log doesn't match a common known signature. Copy the summary and inspect the implicated mod or full report lines.",
    implicatedMods,
    evidence: lines.filter((l) => /error|exception|fatal|crash/i.test(l)).slice(0, 4).map((l) => l.trim().slice(0, 180)),
    steps: [
      "Check the top lines of your crash report for the exception name and mod list.",
      "Compare recent changes or restore an earlier Instance Snapshot if you created one.",
    ],
  };
}

export interface ModCompatibilityIssue {
  id: string;
  severity: "error" | "warning" | "info";
  title: string;
  detail: string;
  modFile?: string;
}

/** Real metadata-level inspection over installed mods & selected instance. */
export function inspectInstalledModsCompatibility(
  instance: InstanceView | null,
  mods: InstalledMod[],
  javaMajor: number | null,
): ModCompatibilityIssue[] {
  const issues: ModCompatibilityIssue[] = [];
  if (!instance) return issues;

  const neededJava = requiredJava(instance.minecraft, instance.loader);
  if (javaMajor !== null && javaMajor < neededJava) {
    issues.push({
      id: "java-too-old",
      severity: "error",
      title: `Java ${neededJava} required`,
      detail: `${instance.name} targets Minecraft ${instance.minecraft}, but Java ${javaMajor} is currently selected.`,
    });
  }

  const enabled = mods.filter((m) => m.enabled);
  if (instance.loader === "vanilla" && enabled.length > 0) {
    issues.push({
      id: "vanilla-with-mods",
      severity: "warning",
      title: "Mods found in a Vanilla instance",
      detail: `${enabled.length} enabled mod file(s) will not load until the instance uses Fabric.`,
    });
  }

  // Detect probable duplicate mods by normalized base name.
  const seenBase = new Map<string, InstalledMod[]>();
  for (const mod of enabled) {
    const base = mod.fileName
      .toLowerCase()
      .replace(/\.jar(\.disabled)?$/i, "")
      .replace(/[-_+]?(v?\d+\.\d+.*)$/i, "")
      .replace(/[^a-z0-9]+/g, "");
    if (base.length < 3) continue;
    const arr = seenBase.get(base) ?? [];
    arr.push(mod);
    seenBase.set(base, arr);
  }
  for (const [base, group] of seenBase.entries()) {
    if (group.length > 1) {
      issues.push({
        id: `dup-${base}`,
        severity: "warning",
        title: "Possible duplicate mod files",
        detail: `Multiple enabled files look like the same mod: ${group.map((g) => g.fileName).join(", ")}.`,
        modFile: group[0].fileName,
      });
    }
  }

  // Check if Fabric API is present when non-API mods are enabled.
  if (instance.loader === "fabric" && enabled.length > 0) {
    const hasFabricApi = enabled.some((m) =>
      `${m.name ?? ""} ${m.fileName}`.toLowerCase().includes("fabric-api") ||
      `${m.name ?? ""} ${m.fileName}`.toLowerCase().includes("fabric api"),
    );
    if (!hasFabricApi) {
      issues.push({
        id: "fabric-api-missing",
        severity: "info",
        title: "Fabric API not detected",
        detail: "Most Fabric mods require Fabric API. If your instance crashes on launch, install Fabric API from Browse.",
      });
    }
  }

  return issues;
}

export interface UpdatePlanItem {
  id: string;
  kind: "mod" | "instance-java" | "launcher";
  title: string;
  currentVersion: string;
  targetVersion: string;
  risk: "low" | "medium";
  note: string;
}

/** Build a review-before-updating plan from real update checks. */
export function buildSmartUpdatePlan(input: {
  installed: InstalledMod[];
  modUpdates: Record<string, ModVersion>;
  instance: InstanceView | null;
  javaMajor: number | null;
  launcherUpdateVersion?: string | null;
}): UpdatePlanItem[] {
  const items: UpdatePlanItem[] = [];
  if (input.launcherUpdateVersion) {
    items.push({
      id: "launcher-update",
      kind: "launcher",
      title: "Maple Client Launcher",
      currentVersion: "Current",
      targetVersion: input.launcherUpdateVersion,
      risk: "low",
      note: "Updates launcher features without modifying Minecraft worlds or mods.",
    });
  }
  if (input.instance && input.javaMajor !== null) {
    const need = requiredJava(input.instance.minecraft, input.instance.loader);
    if (input.javaMajor < need) {
      items.push({
        id: "java-runtime",
        kind: "instance-java",
        title: `Java runtime for ${input.instance.name}`,
        currentVersion: `Java ${input.javaMajor}`,
        targetVersion: `Java ${need}+`,
        risk: "low",
        note: "Required for Minecraft to start cleanly.",
      });
    }
  }
  for (const mod of input.installed) {
    const upd = input.modUpdates[mod.fileName];
    if (!upd) continue;
    items.push({
      id: `mod-${mod.fileName}`,
      kind: "mod",
      title: mod.name || mod.fileName,
      currentVersion: mod.version || "installed",
      targetVersion: upd.name,
      risk: "medium",
      note: `Compatible with current target. Review snapshot backup before updating modded instances.`,
    });
  }
  return items;
}

export interface PackProfile {
  id: string;
  instanceId: string;
  name: string;
  description: string;
  resourcePacks: string[];
  shaderPack: string | null;
  createdAt: number;
}

const PACK_PROFILES_KEY = "maple.packProfiles.v1";

function loadPackProfiles(): PackProfile[] {
  try {
    const raw = window.localStorage.getItem(PACK_PROFILES_KEY);
    if (!raw) return [];
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed.slice(0, 32) : [];
  } catch {
    return [];
  }
}

let packProfiles: PackProfile[] = loadPackProfiles();
const packListeners = new Set<() => void>();

export function savePackProfile(input: {
  instanceId: string;
  name: string;
  description?: string;
  resourcePacks: string[];
  shaderPack: string | null;
}): PackProfile | null {
  const cleanName = input.name.trim().slice(0, 48);
  if (!cleanName || !input.instanceId) return null;
  const profile: PackProfile = {
    id: `pack-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 5)}`,
    instanceId: input.instanceId,
    name: cleanName,
    description: (input.description ?? "").trim().slice(0, 140),
    resourcePacks: input.resourcePacks.map((r) => r.trim()).filter(Boolean).slice(0, 20),
    shaderPack: input.shaderPack?.trim() || null,
    createdAt: Date.now(),
  };
  packProfiles = [profile, ...packProfiles].slice(0, 32);
  try {
    window.localStorage.setItem(PACK_PROFILES_KEY, JSON.stringify(packProfiles));
  } catch {
    /* ignore */
  }
  packListeners.forEach((l) => l());
  return profile;
}

export function deletePackProfile(id: string): void {
  packProfiles = packProfiles.filter((p) => p.id !== id);
  try {
    window.localStorage.setItem(PACK_PROFILES_KEY, JSON.stringify(packProfiles));
  } catch {
    /* ignore */
  }
  packListeners.forEach((l) => l());
}

export function usePackProfiles(): PackProfile[] {
  return useSyncExternalStore(
    (cb) => {
      packListeners.add(cb);
      return () => packListeners.delete(cb);
    },
    () => packProfiles,
    () => [],
  );
}
