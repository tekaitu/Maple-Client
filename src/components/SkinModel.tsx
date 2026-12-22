import { useEffect, useMemo, useRef, useState, type CSSProperties, type PointerEvent } from "react";
import type { MapleCosmeticAnimation, SkinModel as Model } from "../api/types";
import { inspectCapeDataUrl, isGifTextureReference, resolveCapeFrame } from "../core/capeFormat";
import { FACE_SHADE, faceRect, groupSkinParts, partSize, type SkinPart } from "../core/skinGeometry";

/** The still views the figure can be put in, plus the slow turn. */
export type SkinView = "spin" | "front" | "back" | "left" | "right";
export type SkinPose = "idle" | "walk" | "still";

/**
 * Degrees per view. `front` is turned slightly so the face and one cheek are
 * both visible, which reads as a model rather than a flat picture.
 */
const PRESET_ANGLE: Record<Exclude<SkinView, "spin">, number> = {
  front: -24,
  back: 156,
  left: 66,
  right: -114,
};

function reducedMotion(): boolean {
  try {
    return document.documentElement.dataset.reduceMotion === "true";
  } catch {
    return false;
  }
}

function brightnessFilter(shade: number): string | undefined {
  if (!shade) return undefined;
  return `brightness(${(1 - shade).toFixed(2)})`;
}

/**
 * One box of the figure. Each of its six sides shows the part of the skin that
 * belongs to it, scaled to the box, and is lit from the upper left so flat pixels
 * read as a solid 3D model without painting shading boxes over transparent outer pixels.
 */
function Box({ part, skin, s }: { part: SkinPart; skin: string; s: number }) {
  const size = partSize(part);
  const sheet: CSSProperties = {
    backgroundImage: `url(${skin})`,
    backgroundSize: `${64 * s}px ${64 * s}px`,
  };
  const face = (
    name: "front" | "back" | "right" | "left" | "top" | "bottom",
    drawW: number,
    drawH: number,
    extra: CSSProperties,
  ) => {
    const rect = faceRect(part, name);
    const shade = FACE_SHADE[name] ?? 0;
    return (
      <span
        key={name}
        className="skin-face"
        style={{
          ...sheet,
          width: drawW * s,
          height: drawH * s,
          backgroundSize: `${64 * s * (drawW / rect.w)}px ${64 * s * (drawH / rect.h)}px`,
          backgroundPosition: `-${rect.u * s * (drawW / rect.w)}px -${rect.v * s * (drawH / rect.h)}px`,
          filter: brightnessFilter(shade),
          ...extra,
        }}
      />
    );
  };
  return (
    <span
      className={`skin-box skin-box-${part.layer}`}
      style={{
        width: size.w * s,
        height: size.h * s,
        transform: `translate3d(${part.x * s - (size.w * s) / 2}px, ${part.y * s - (size.h * s) / 2}px, ${
          part.z * s
        }px)`,
      }}
    >
      {face("front", size.w, size.h, { transform: `translateZ(${(size.d * s) / 2}px)` })}
      {face("back", size.w, size.h, { transform: `rotateY(180deg) translateZ(${(size.d * s) / 2}px)` })}
      {face("right", size.d, size.h, {
        left: "50%",
        marginLeft: -(size.d * s) / 2,
        transform: `rotateY(-90deg) translateZ(${(size.w * s) / 2}px)`,
      })}
      {face("left", size.d, size.h, {
        left: "50%",
        marginLeft: -(size.d * s) / 2,
        transform: `rotateY(90deg) translateZ(${(size.w * s) / 2}px)`,
      })}
      {face("top", size.w, size.d, {
        top: "50%",
        marginTop: -(size.d * s) / 2,
        transform: `rotateX(90deg) translateZ(${(size.h * s) / 2}px)`,
      })}
      {face("bottom", size.w, size.d, {
        top: "50%",
        marginTop: -(size.d * s) / 2,
        transform: `rotateX(-90deg) translateZ(${(size.h * s) / 2}px)`,
      })}
    </span>
  );
}

/**
 * A grounded 3D floor contact shadow anchored directly beneath the soles of the
 * character's boots (y = +16.05 * s on the horizontal XZ plane) so the figure
 * stands firmly on the studio floor without a physical terrain slab.
 */
function StandingShadow({ s }: { s: number }) {
  const w = 24 * s;
  const d = 18 * s;
  const floorY = 16.05 * s;

  return (
    <span
      className="skin-floor-shadow"
      aria-hidden="true"
      style={{
        width: w,
        height: d,
        transform: `translate3d(${-w / 2}px, ${floorY - d / 2}px, 0px) rotateX(90deg)`,
      }}
    >
      <span className="skin-floor-ambient" />
      <span className="skin-floor-cast" />
      <span className="skin-floor-foot skin-floor-foot-r" />
      <span className="skin-floor-foot skin-floor-foot-l" />
    </span>
  );
}

/**
 * The cape hanging from the shoulders, built as a real 10 x 16 x 1 box so it
 * keeps its thickness from every angle instead of reading as a sheet of paper.
 */
const CAPE_W = 10;
const CAPE_H = 16;
const CAPE_D = 1;

const CAPE_FACES: Array<{
  name: "front" | "back" | "right" | "left" | "top" | "bottom";
  u: number;
  v: number;
  w: number;
  h: number;
}> = [
  { name: "front", u: 12, v: 1, w: CAPE_W, h: CAPE_H },
  { name: "back", u: 1, v: 1, w: CAPE_W, h: CAPE_H },
  { name: "right", u: 0, v: 1, w: CAPE_D, h: CAPE_H },
  { name: "left", u: 11, v: 1, w: CAPE_D, h: CAPE_H },
  { name: "top", u: 1, v: 0, w: CAPE_W, h: CAPE_D },
  { name: "bottom", u: 11, v: 0, w: CAPE_W, h: CAPE_D },
];

function Cape({
  texture,
  s,
  animation = null,
  noMotion = false,
}: {
  texture: string;
  s: number;
  animation?: MapleCosmeticAnimation | null;
  noMotion?: boolean;
}) {
  const gifBlocked = isGifTextureReference(texture);
  const meta = useMemo(() => (gifBlocked ? null : inspectCapeDataUrl(texture, animation)), [gifBlocked, texture, animation]);
  const [elapsedMs, setElapsedMs] = useState(0);

  useEffect(() => {
    setElapsedMs(0);
    if (!meta || !meta.animated || meta.frameCount <= 1 || noMotion) return;
    const start = typeof performance !== "undefined" ? performance.now() : Date.now();
    const intervalMs = Math.max(16, Math.round(1000 / Math.max(1, meta.fps)));
    const id = window.setInterval(() => {
      const now = typeof performance !== "undefined" ? performance.now() : Date.now();
      setElapsedMs(Math.max(0, now - start));
    }, intervalMs);
    return () => window.clearInterval(id);
  }, [meta, noMotion]);

  if (gifBlocked || !meta) return null;

  const frame = resolveCapeFrame(meta, elapsedMs, noMotion, s);
  const sheet = {
    backgroundImage: `url(${texture})`,
    backgroundSize: frame.bgSizeCss,
    backgroundRepeat: "no-repeat",
  };
  const place = (face: (typeof CAPE_FACES)[number]) => {
    const halfDepth = (CAPE_D * s) / 2;
    const common = {
      ...sheet,
      width: face.w * s,
      height: face.h * s,
      backgroundSize: frame.bgSizeCss,
      backgroundPosition: `-${frame.bgPosXRatio + face.u * s}px -${frame.bgPosYRatio + face.v * s}px`,
      filter: brightnessFilter(FACE_SHADE[face.name] ?? 0),
      left: "50%" as const,
      top: "50%" as const,
      marginLeft: -(face.w * s) / 2,
      marginTop: -(face.h * s) / 2,
    };
    switch (face.name) {
      case "front":
        return { ...common, transform: `translateZ(${halfDepth}px)` };
      case "back":
        return { ...common, transform: `rotateY(180deg) translateZ(${halfDepth}px)` };
      case "left":
        return { ...common, transform: `rotateY(90deg) translateZ(${(CAPE_W * s) / 2}px)` };
      case "right":
        return { ...common, transform: `rotateY(-90deg) translateZ(${(CAPE_W * s) / 2}px)` };
      case "top":
        return { ...common, transform: `rotateX(90deg) translateZ(${(CAPE_H * s) / 2}px)` };
      case "bottom":
        return { ...common, transform: `rotateX(-90deg) translateZ(${(CAPE_H * s) / 2}px)` };
    }
  };
  return (
    <span
      className="skin-cape-anchor"
      style={{ transform: `translate3d(${(-CAPE_W * s) / 2}px, ${-7.8 * s}px, ${-2.75 * s}px)` }}
    >
      <span className="skin-cape-sway">
        <span className="skin-cape-box" style={{ width: CAPE_W * s, height: CAPE_H * s }}>
          {CAPE_FACES.map((face) => (
            <span
              key={face.name}
              className="skin-cape"
              data-cape-frame={meta.animated ? String(frame.frameIndex) : undefined}
              style={place(face)}
            />
          ))}
        </span>
      </span>
    </span>
  );
}

/**
 * A turnable, live-animated Minecraft figure built from the skin's own pixels
 * with pure GPU CSS 3D (no canvas or WebGL required), grounded on a stage floor shadow.
 */
export function SkinFigure({
  skin,
  model,
  view = "spin",
  pose = "idle",
  showGround = true,
  scale = 6,
  legacy = false,
  label,
  draggable = false,
  cape = null,
  capeAnimation = null,
  autoRotate = false,
  resetToken = 0,
  className = "",
}: {
  skin: string;
  model: Model;
  view?: SkinView;
  pose?: SkinPose;
  showGround?: boolean;
  /** Screen pixels per skin pixel. */
  scale?: number;
  /** A 64 x 32 skin has no separate left arm/leg or second layer. */
  legacy?: boolean;
  label: string;
  /** Let the player turn the figure by dragging it. */
  draggable?: boolean;
  /** A cape texture (64 x 32 static PNG, HD 2:1 PNG, or PNG sprite sheet) to hang on the figure. */
  cape?: string | null;
  /** Optional sprite-sheet animation metadata for animated Maple capes. */
  capeAnimation?: MapleCosmeticAnimation | null;
  /** Turn the figure on its own, smoothly, without a per-frame loop. */
  autoRotate?: boolean;
  /** Change this number to put the camera back to the view. */
  resetToken?: number;
  className?: string;
}) {
  const [yaw, setYaw] = useState<number | null>(null);
  const [popSeq, setPopSeq] = useState(0);
  const [damaged, setDamaged] = useState(false);
  const drag = useRef<{ x: number; angle: number; lastX: number; lastT: number; velocity: number } | null>(null);
  const downPos = useRef<{ x: number; y: number; moved: boolean } | null>(null);
  const inertia = useRef<number | null>(null);
  const hitTimer = useRef<number | null>(null);

  useEffect(() => setYaw(null), [view, resetToken, skin]);
  useEffect(
    () => () => {
      if (inertia.current !== null && typeof cancelAnimationFrame === "function") cancelAnimationFrame(inertia.current);
      if (hitTimer.current !== null) window.clearTimeout(hitTimer.current);
    },
    [],
  );

  const limbGroups = useMemo(() => groupSkinParts(model, legacy), [model, legacy]);

  const stopInertia = () => {
    if (inertia.current !== null && typeof cancelAnimationFrame === "function") cancelAnimationFrame(inertia.current);
    inertia.current = null;
  };

  const triggerHit = () => {
    setPopSeq((count) => count + 1);
    setDamaged(true);
    if (hitTimer.current !== null) window.clearTimeout(hitTimer.current);
    hitTimer.current = window.setTimeout(() => {
      hitTimer.current = null;
      setDamaged(false);
    }, 520);
  };

  const baseAngle = view === "spin" ? PRESET_ANGLE.front : PRESET_ANGLE[view];

  const onDown = (e: PointerEvent<HTMLSpanElement>) => {
    downPos.current = { x: e.clientX, y: e.clientY, moved: false };
    if (!draggable) return;
    stopInertia();
    e.currentTarget.setPointerCapture?.(e.pointerId);
    drag.current = { x: e.clientX, angle: yaw ?? baseAngle, lastX: e.clientX, lastT: performance.now(), velocity: 0 };
  };
  const onMove = (e: PointerEvent<HTMLSpanElement>) => {
    const d = drag.current;
    if (!d) return;
    if (downPos.current && !downPos.current.moved) {
      const dx = Number.isFinite(e.clientX) && Number.isFinite(downPos.current.x) ? e.clientX - downPos.current.x : 0;
      const dy = Number.isFinite(e.clientY) && Number.isFinite(downPos.current.y) ? e.clientY - downPos.current.y : 0;
      if (Math.hypot(dx, dy) > 4) downPos.current.moved = true;
    }
    const now = performance.now();
    const dt = Math.max(1, now - d.lastT);
    d.velocity = ((e.clientX - d.lastX) / dt) * 0.9;
    d.lastX = e.clientX;
    d.lastT = now;
    setYaw(d.angle + (e.clientX - d.x) * 0.9);
  };
  const finishPointer = (e: PointerEvent<HTMLSpanElement>, allowHit: boolean) => {
    const start = downPos.current;
    downPos.current = null;
    const dx = start && Number.isFinite(e.clientX) && Number.isFinite(start.x) ? e.clientX - start.x : 0;
    const dy = start && Number.isFinite(e.clientY) && Number.isFinite(start.y) ? e.clientY - start.y : 0;
    const moved = Boolean(start?.moved || Math.hypot(dx, dy) > 4);
    const d = drag.current;
    drag.current = null;
    if (allowHit && !moved) {
      triggerHit();
    }
    if (!d || typeof requestAnimationFrame !== "function") return;
    let velocity = d.velocity * 16;
    if (Math.abs(velocity) < 0.4) return;
    const step = () => {
      velocity *= 0.94;
      setYaw((current) => (current ?? d.angle) + velocity);
      if (Math.abs(velocity) > 0.15) inertia.current = requestAnimationFrame(step);
      else inertia.current = null;
    };
    inertia.current = requestAnimationFrame(step);
  };
  const onUp = (e: PointerEvent<HTMLSpanElement>) => finishPointer(e, true);
  const onCancel = (e: PointerEvent<HTMLSpanElement>) => finishPointer(e, false);

  const noMotion = reducedMotion();
  const spinning = (autoRotate || view === "spin") && yaw === null && !noMotion;
  const activePose: SkinPose = noMotion ? "still" : pose;
  const popClass = popSeq > 0 ? `skin-center-pop skin-center-pop-${popSeq % 2 === 0 ? "a" : "b"}` : "";

  return (
    <span
      className={`skin-stage ${draggable ? "skin-draggable" : ""} ${showGround ? "skin-has-ground" : ""} skin-pose-${activePose} ${className}`.trim()}
      role="img"
      aria-label={label}
      tabIndex={draggable ? 0 : undefined}
      style={
        {
          width: 24 * scale,
          height: (showGround ? 36 : 34) * scale,
          "--skin-s": `${scale}px`,
        } as CSSProperties
      }
      onPointerDown={onDown}
      onPointerMove={onMove}
      onPointerUp={onUp}
      onPointerCancel={onCancel}
      onKeyDown={(e) => {
        if (!draggable) return;
        if (e.key === "ArrowLeft" || e.key === "ArrowRight") {
          e.preventDefault();
          stopInertia();
          const step = e.key === "ArrowLeft" ? -15 : 15;
          setYaw((value) => (value ?? baseAngle) + step);
        } else if (e.key === "Home" || e.key === "Escape") {
          stopInertia();
          setYaw(null);
        } else if (e.key === "Enter" || e.key === " ") {
          e.preventDefault();
          triggerHit();
        }
      }}
      onDoubleClick={() => {
        stopInertia();
        setYaw(null);
      }}
    >
      <span
        className={`skin-figure ${spinning ? "skin-view-spin" : ""}`}
        style={
          spinning
            ? undefined
            : {
                animation: "none",
                transform: `rotateX(-13deg) rotateY(${yaw ?? baseAngle}deg)`,
              }
        }
      >
        <span className={`skin-center ${popClass} ${damaged ? "is-damaged" : ""}`.trim()}>
          {showGround && <StandingShadow s={scale} />}
          {limbGroups.map((group) => {
            const px = group.pivot.x * scale;
            const py = group.pivot.y * scale;
            const pz = group.pivot.z * scale;
            return (
              <span
                key={group.id}
                className={`skin-limb skin-limb-${group.id}`}
                style={{ transform: `translate3d(${px}px, ${py}px, ${pz}px)` }}
              >
                <span className="skin-limb-joint">
                  <span
                    className="skin-limb-offset"
                    style={{ transform: `translate3d(${-px}px, ${-py}px, ${-pz}px)` }}
                  >
                    {group.id === "body" && cape && (
                      <Cape texture={cape} s={scale} animation={capeAnimation} noMotion={noMotion} />
                    )}
                    {group.parts.map((part) => (
                      <Box key={part.id} part={part} skin={skin} s={scale} />
                    ))}
                  </span>
                </span>
              </span>
            );
          })}
        </span>
      </span>
    </span>
  );
}

