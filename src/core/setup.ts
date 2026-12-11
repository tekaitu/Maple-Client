import { hasThemeChoice } from "./theme";

export type SetupStepId = 1 | 2 | 3 | 4 | 5 | 6 | 7;

export const TOTAL_SETUP_STEPS = 7;
export const SETUP_STORAGE_KEY = "maple.setupState.v1";
const LEGACY_ONBOARDED_KEY = "unlimited.onboarded";

export interface SetupState {
  version: 1;
  currentStep: SetupStepId;
  completed: boolean;
  completedSteps: SetupStepId[];
  skippedSteps: SetupStepId[];
  selectedVersion: string;
  selectedLoader: "fabric" | "vanilla";
  updatedAt: number;
}

export function defaultSetupState(): SetupState {
  return {
    version: 1,
    currentStep: 1,
    completed: false,
    completedSteps: [],
    skippedSteps: [],
    selectedVersion: "1.21.11",
    selectedLoader: "fabric",
    updatedAt: Date.now(),
  };
}

function clampStep(step: unknown): SetupStepId {
  if (typeof step === "number" && Number.isInteger(step) && step >= 1 && step <= TOTAL_SETUP_STEPS) {
    return step as SetupStepId;
  }
  return 1;
}

function cleanStepList(raw: unknown): SetupStepId[] {
  if (!Array.isArray(raw)) return [];
  const seen = new Set<SetupStepId>();
  for (const item of raw) {
    if (typeof item === "number" && Number.isInteger(item) && item >= 1 && item <= TOTAL_SETUP_STEPS) {
      seen.add(item as SetupStepId);
    }
  }
  return Array.from(seen).sort((a, b) => a - b);
}

export function loadSetupState(): SetupState {
  try {
    const raw = window.localStorage.getItem(SETUP_STORAGE_KEY);
    if (!raw) return defaultSetupState();
    const parsed = JSON.parse(raw) as Partial<SetupState>;
    if (!parsed || typeof parsed !== "object") return defaultSetupState();
    return {
      version: 1,
      currentStep: clampStep(parsed.currentStep),
      completed: parsed.completed === true,
      completedSteps: cleanStepList(parsed.completedSteps),
      skippedSteps: cleanStepList(parsed.skippedSteps),
      selectedVersion:
        typeof parsed.selectedVersion === "string" && parsed.selectedVersion.trim()
          ? parsed.selectedVersion.trim()
          : "1.21.11",
      selectedLoader: parsed.selectedLoader === "vanilla" ? "vanilla" : "fabric",
      updatedAt: typeof parsed.updatedAt === "number" ? parsed.updatedAt : Date.now(),
    };
  } catch {
    return defaultSetupState();
  }
}

export function saveSetupState(state: SetupState): SetupState {
  const next: SetupState = {
    ...state,
    version: 1,
    currentStep: clampStep(state.currentStep),
    updatedAt: Date.now(),
  };
  try {
    window.localStorage.setItem(SETUP_STORAGE_KEY, JSON.stringify(next));
  } catch {
    // Ignore storage quota errors cleanly.
  }
  return next;
}

export function resetSetupState(): SetupState {
  const fresh = defaultSetupState();
  return saveSetupState(fresh);
}

export function markSetupComplete(state: SetupState): SetupState {
  const done = new Set<SetupStepId>(state.completedSteps);
  done.add(7);
  try {
    window.localStorage.setItem(LEGACY_ONBOARDED_KEY, "true");
  } catch {
    // Ignore storage quota errors cleanly.
  }
  return saveSetupState({
    ...state,
    currentStep: 7,
    completed: true,
    completedSteps: Array.from(done).sort((a, b) => a - b),
  });
}

/**
 * Opens the 7-step setup wizard automatically when:
 * - An in-progress setup state exists (`completed === false`), so interrupted runs resume cleanly.
 * - Or this is a fresh install with neither a saved theme nor the legacy onboarded flag.
 */
export function shouldAutoOpenSetup(): boolean {
  try {
    const raw = window.localStorage.getItem(SETUP_STORAGE_KEY);
    if (raw) {
      const parsed = loadSetupState();
      return !parsed.completed;
    }
    const legacyOnboarded = window.localStorage.getItem(LEGACY_ONBOARDED_KEY) === "true";
    if (legacyOnboarded) return false;
    return !hasThemeChoice();
  } catch {
    return !hasThemeChoice();
  }
}

/** Matches Rust's `settings::default_memory_mb`: half of system RAM rounded to 256 MB, clamped 1024..4096. */
export function recommendedMemoryMb(totalRamMb: number): number {
  if (!totalRamMb || totalRamMb <= 0) return 4096;
  const half = Math.min(Math.floor(totalRamMb / 2), 4096);
  const rounded = Math.floor(half / 256) * 256;
  return Math.max(1024, Math.min(4096, rounded));
}

export function formatBytes(bytes: number | null | undefined): string {
  if (bytes === null || bytes === undefined || !Number.isFinite(bytes) || bytes < 0) return "Unknown";
  if (bytes < 1024) return `${bytes} B`;
  const kb = bytes / 1024;
  if (kb < 1024) return `${kb.toFixed(0)} KB`;
  const mb = kb / 1024;
  if (mb < 1024) return `${mb.toFixed(1)} MB`;
  const gb = mb / 1024;
  return `${gb.toFixed(1)} GB`;
}
