export interface BbAnimationKeyframe {
  time: number;
  value: [number, number, number];
}

export interface BbBoneAnimationTrack {
  rotation: BbAnimationKeyframe[];
  position: BbAnimationKeyframe[];
  scale: BbAnimationKeyframe[];
}

export interface BbAnimationClip {
  name: string;
  loop: boolean;
  lengthSec: number;
  bones: Record<string, BbBoneAnimationTrack>;
}

export interface EvaluatedBoneTransform {
  rotation: [number, number, number];
  position: [number, number, number];
  scale: [number, number, number];
}

const IDENTITY_TRANSFORM: EvaluatedBoneTransform = {
  rotation: [0, 0, 0],
  position: [0, 0, 0],
  scale: [1, 1, 1],
};

function sampleTrack(
  frames: readonly BbAnimationKeyframe[],
  t: number,
  fallback: [number, number, number],
): [number, number, number] {
  if (frames.length === 0) return fallback;
  if (frames.length === 1 || t <= frames[0]!.time) return frames[0]!.value;
  const last = frames[frames.length - 1]!;
  if (t >= last.time) return last.value;

  for (let i = 0; i < frames.length - 1; i += 1) {
    const a = frames[i]!;
    const b = frames[i + 1]!;
    if (t >= a.time && t <= b.time) {
      const span = Math.max(1e-6, b.time - a.time);
      const u = (t - a.time) / span;
      return [
        a.value[0] + (b.value[0] - a.value[0]) * u,
        a.value[1] + (b.value[1] - a.value[1]) * u,
        a.value[2] + (b.value[2] - a.value[2]) * u,
      ];
    }
  }
  return last.value;
}

export function evaluateBbAnimationClip(
  clip: BbAnimationClip | null | undefined,
  elapsedSec: number,
  noMotion: boolean,
): Record<string, EvaluatedBoneTransform> {
  if (!clip || noMotion) return {};
  const length = Math.max(0.001, clip.lengthSec || 1);
  const t = clip.loop ? ((elapsedSec % length) + length) % length : Math.min(length, Math.max(0, elapsedSec));
  const result: Record<string, EvaluatedBoneTransform> = {};

  for (const [boneName, track] of Object.entries(clip.bones)) {
    result[boneName] = {
      rotation: sampleTrack(track.rotation, t, [0, 0, 0]),
      position: sampleTrack(track.position, t, [0, 0, 0]),
      scale: sampleTrack(track.scale, t, [1, 1, 1]),
    };
  }
  return result;
}

export function evaluateProceduralCosmeticOffset(
  kindHint: string,
  groupName: string,
  elapsedSec: number,
  noMotion: boolean,
): EvaluatedBoneTransform {
  if (noMotion || !Number.isFinite(elapsedSec)) return IDENTITY_TRANSFORM;
  const k = kindHint.trim().toLowerCase();
  const g = groupName.trim().toLowerCase();

  if (k.includes("wing") || g.includes("wing")) {
    const flap = Math.sin(elapsedSec * 2.4) * 10;
    const isLeft = g.includes("left") || g.endsWith("_l") || g.startsWith("l_");
    const sign = isLeft ? -1 : 1;
    return {
      rotation: [0, sign * flap, sign * (flap * 0.25)],
      position: [0, 0, 0],
      scale: [1, 1, 1],
    };
  }

  if (k.includes("pet") || k.includes("companion") || g.includes("pet")) {
    const bob = Math.sin(elapsedSec * 2.2) * 0.65;
    const sway = Math.cos(elapsedSec * 1.4) * 4;
    return {
      rotation: [0, sway, 0],
      position: [0, bob, 0],
      scale: [1, 1, 1],
    };
  }

  if (k.includes("cape") || k.includes("cloak") || g.includes("cape")) {
    const sway = Math.sin(elapsedSec * 1.8) * 3.5;
    return {
      rotation: [sway, 0, 0],
      position: [0, 0, 0],
      scale: [1, 1, 1],
    };
  }

  return IDENTITY_TRANSFORM;
}
