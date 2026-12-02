import { useEffect, useMemo, useRef, useState, type CSSProperties, type PointerEvent } from "react";
import type { SkinModel as Model } from "../api/types";
import { FACE_SHADE, armWidth, faceRect, partSize, skinParts, type SkinPart } from "../core/skinGeometry";

/** The still views the figure can be put in, plus the slow turn. */
export type SkinView = "spin" | "front" | "back" | "left" | "right";

/**
 * Degrees per view. `front` is turned slightly so the face and one cheek are
 * both visible, which reads as a model rather than a flat picture.
 */
const PRESET_ANGLE: Record<Exclude<SkinView, "spin">, number> = {
  front: -20,
  back: 160,
  left: 70,
  right: -110,
};

function reducedMotion(): boolean {
  try {
    return document.documentElement.dataset.reduceMotion === "true";
  } catch {
    return false;
  }
}

const dimensionCache = new Map<string, boolean>();

/** Detects 64x32 legacy skins automatically in the browser without affecting jsdom tests. */
function useAutoLegacy(skin: string, explicitLegacy: boolean): boolean {
  const [detected, setDetected] = useState(() => dimensionCache.get(skin) ?? false);
  useEffect(() => {
    if (explicitLegacy) return;
    if (dimensionCache.has(skin)) {
      setDetected(Boolean(dimensionCache.get(skin)));
      return;
    }
    if (typeof Image === "undefined") return;
    let alive = true;
    const img = new Image();
    img.onload = () => {
      const isLegacy = img.naturalWidth > 0 && img.naturalHeight > 0 && img.naturalWidth === img.naturalHeight * 2;
      dimensionCache.set(skin, isLegacy);
      if (alive) setDetected(isLegacy);
    };
    img.src = skin;
    return () => {
      alive = false;
    };
  }, [skin, explicitLegacy]);
  return explicitLegacy || detected;
}

/**
 * One box of the figure. Each of its six sides shows the part of the skin that
 * belongs to it, scaled to the box, and is lit from the upper left, which is
 * what makes the flat pixels read as a solid body.
 */
function Box({ part, skin, s, legacy }: { part: SkinPart; skin: string; s: number; legacy: boolean }) {
  const size = partSize(part);
  const sheetH = legacy ? 32 : 64;
  const sheet: CSSProperties = {
    backgroundImage: `url(${skin})`,
    backgroundSize: `${64 * s}px ${sheetH * s}px`,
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
          backgroundSize: `${64 * s * (drawW / rect.w)}px ${sheetH * s * (drawH / rect.h)}px`,
          backgroundPosition: `-${rect.u * s * (drawW / rect.w)}px -${rect.v * s * (drawH / rect.h)}px`,
          ...extra,
        }}
      >
        <span
          className={`skin-shade ${shade < 0 ? "skin-shade-light" : ""}`}
          style={{ opacity: Math.abs(shade) }}
          aria-hidden="true"
        />
      </span>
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
 * The cape hanging from the shoulders, built as a real 10 x 16 x 1 box so it
 * keeps its thickness from every angle instead of reading as a sheet of paper.
 * In Minecraft's 64 x 32 cape layout, the main cape artwork at (1, 1) faces
 * outward behind the player (-Z), while the inner lining at (12, 1) faces the
 * player's torso (+Z).
 */
const CAPE_W = 10;
const CAPE_H = 16;
const CAPE_D = 1;

const CAPE_FACES: Array<{
  name: "outer" | "inner" | "right" | "left" | "top" | "bottom";
  u: number;
  v: number;
  w: number;
  h: number;
  shade: number;
}> = [
  { name: "outer", u: 1, v: 1, w: CAPE_W, h: CAPE_H, shade: 0.03 },
  { name: "inner", u: 12, v: 1, w: CAPE_W, h: CAPE_H, shade: 0.24 },
  { name: "right", u: 11, v: 1, w: CAPE_D, h: CAPE_H, shade: 0.16 },
  { name: "left", u: 0, v: 1, w: CAPE_D, h: CAPE_H, shade: 0.18 },
  { name: "top", u: 1, v: 0, w: CAPE_W, h: CAPE_D, shade: -0.04 },
  { name: "bottom", u: 11, v: 0, w: CAPE_W, h: CAPE_D, shade: 0.32 },
];

function Cape({ texture, s }: { texture: string; s: number }) {
  const sheet = {
    backgroundImage: `url(${texture})`,
    backgroundSize: `${64 * s}px ${32 * s}px`,
    backgroundRepeat: "no-repeat",
  };
  const place = (face: (typeof CAPE_FACES)[number]): CSSProperties => {
    const halfDepth = (CAPE_D * s) / 2;
    const common: CSSProperties = {
      ...sheet,
      width: face.w * s,
      height: face.h * s,
      backgroundSize: `${64 * s}px ${32 * s}px`,
      backgroundPosition: `-${face.u * s}px -${face.v * s}px`,
      left: "50%",
      top: "50%",
      marginLeft: -(face.w * s) / 2,
      marginTop: -(face.h * s) / 2,
    };
    switch (face.name) {
      case "outer":
        return { ...common, transform: `rotateY(180deg) translateZ(${halfDepth}px)` };
      case "inner":
        return { ...common, transform: `translateZ(${halfDepth}px)` };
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
      style={{ transform: `translate3d(${(-CAPE_W * s) / 2}px, ${-8 * s}px, ${-2.75 * s}px)` }}
    >
      <span className="skin-cape-sway">
        <span className="skin-cape-box" style={{ width: CAPE_W * s, height: CAPE_H * s }}>
          {CAPE_FACES.map((face) => (
            <span key={face.name} className="skin-cape" style={place(face)}>
              <span
                className={`skin-shade ${face.shade < 0 ? "skin-shade-light" : ""}`}
                style={{ opacity: Math.abs(face.shade) }}
                aria-hidden="true"
              />
            </span>
          ))}
        </span>
      </span>
    </span>
  );
}

/** Crisp 10x16 front-face crop of any 64x32 (or proportional HD) Minecraft cape texture. */
export function CapeThumb({ texture, className = "" }: { texture: string; className?: string }) {
  return (
    <span
      className={`cape-thumb ${className}`.trim()}
      style={{
        backgroundImage: `url(${texture})`,
        backgroundSize: "640% 200%",
        backgroundPosition: "1.85185% 6.25%",
      }}
      aria-hidden="true"
    />
  );
}

type LimbGroup = "head" | "body" | "right-arm" | "left-arm" | "right-leg" | "left-leg";

function limbFor(partId: string): LimbGroup {
  if (partId.startsWith("head:")) return "head";
  if (partId.startsWith("right-arm:")) return "right-arm";
  if (partId.startsWith("left-arm:")) return "left-arm";
  if (partId.startsWith("right-leg:")) return "right-leg";
  if (partId.startsWith("left-leg:")) return "left-leg";
  return "body";
}

function LimbPivot({
  limb,
  aw,
  s,
  children,
}: {
  limb: LimbGroup;
  aw: number;
  s: number;
  children: React.ReactNode;
}) {
  const pivot = (() => {
    switch (limb) {
      case "head":
        return { x: 0, y: -8 * s, z: 0 };
      case "right-arm":
        return { x: -(4 + aw / 2) * s, y: -8 * s, z: 0 };
      case "left-arm":
        return { x: (4 + aw / 2) * s, y: -8 * s, z: 0 };
      case "right-leg":
        return { x: -2 * s, y: 4 * s, z: 0 };
      case "left-leg":
        return { x: 2 * s, y: 4 * s, z: 0 };
      case "body":
        return { x: 0, y: -2 * s, z: 0 };
    }
  })();

  return (
    <span
      className={`skin-limb-anchor`}
      style={{ transform: `translate3d(${pivot.x}px, ${pivot.y}px, ${pivot.z}px)` }}
    >
      <span className={`skin-limb skin-limb-${limb}`}>
        <span
          className="skin-limb-inner"
          style={{ transform: `translate3d(${-pivot.x}px, ${-pivot.y}px, ${-pivot.z}px)` }}
        >
          {children}
        </span>
      </span>
    </span>
  );
}

/**
 * A turnable Minecraft figure built from the skin's own pixels with CSS 3D.
 * Dragging turns it with inertia; clicking triggers a cheerful wave & hop
 * animation and notifies `onClick`; double-click, Home or Escape resets view.
 */
export function SkinFigure({
  skin,
  model,
  view = "spin",
  scale = 6,
  legacy = false,
  label,
  draggable = false,
  interactive = false,
  cape = null,
  autoRotate = false,
  resetToken = 0,
  animateToken = 0,
  idle = true,
  onClick,
  className = "",
}: {
  skin: string;
  model: Model;
  view?: SkinView;
  /** Screen pixels per skin pixel. */
  scale?: number;
  /** A 64 x 32 skin has no separate left arm/leg or second layer. */
  legacy?: boolean;
  label: string;
  /** Let the player turn the figure by dragging it. */
  draggable?: boolean;
  /** Shows pointer cursor and enables keyboard Enter/Space animation trigger. */
  interactive?: boolean;
  /** A cape texture (64 x 32) to hang on the figure. */
  cape?: string | null;
  /** Turn the figure on its own, smoothly, without a per-frame loop. */
  autoRotate?: boolean;
  /** Change this number to put the camera back to the view. */
  resetToken?: number;
  /** Increment to trigger the click/sync animation from outside. */
  animateToken?: number;
  /** Gentle breathing/idle limb motion when not reducedMotion. */
  idle?: boolean;
  /** Called when the user clicks (without dragging) on the figure. */
  onClick?: () => void;
  className?: string;
}) {
  const effectiveLegacy = useAutoLegacy(skin, legacy);
  const [yaw, setYaw] = useState<number | null>(null);
  const [emoting, setEmoting] = useState(false);
  const drag = useRef<{
    x: number;
    y: number;
    angle: number;
    lastX: number;
    lastT: number;
    velocity: number;
    moved: boolean;
  } | null>(null);
  const inertia = useRef<number | null>(null);
  const emoteTimer = useRef<number | null>(null);

  useEffect(() => setYaw(null), [view, resetToken, skin]);
  useEffect(
    () => () => {
      if (inertia.current !== null && typeof cancelAnimationFrame === "function") cancelAnimationFrame(inertia.current);
      if (emoteTimer.current !== null) window.clearTimeout(emoteTimer.current);
    },
    [],
  );

  const triggerEmote = () => {
    if (reducedMotion()) return;
    if (emoteTimer.current !== null) window.clearTimeout(emoteTimer.current);
    setEmoting(false);
    const start = () => {
      setEmoting(true);
      emoteTimer.current = window.setTimeout(() => {
        setEmoting(false);
        emoteTimer.current = null;
      }, 900);
    };
    if (typeof requestAnimationFrame === "function") {
      requestAnimationFrame(start);
    } else {
      start();
    }
  };

  useEffect(() => {
    if (animateToken > 0) triggerEmote();
  }, [animateToken]);

  const parts = useMemo(() => skinParts(model, effectiveLegacy), [model, effectiveLegacy]);
  const grouped = useMemo(() => {
    const map: Record<LimbGroup, SkinPart[]> = {
      head: [],
      body: [],
      "right-arm": [],
      "left-arm": [],
      "right-leg": [],
      "left-leg": [],
    };
    for (const part of parts) {
      map[limbFor(part.id)].push(part);
    }
    return map;
  }, [parts]);

  const stopInertia = () => {
    if (inertia.current !== null && typeof cancelAnimationFrame === "function") cancelAnimationFrame(inertia.current);
    inertia.current = null;
  };

  const baseAngle = view === "spin" ? PRESET_ANGLE.front : PRESET_ANGLE[view];
  const clickable = draggable || interactive || Boolean(onClick);

  const onDown = (e: PointerEvent<HTMLSpanElement>) => {
    if (!clickable) return;
    stopInertia();
    e.currentTarget.setPointerCapture?.(e.pointerId);
    drag.current = {
      x: e.clientX,
      y: e.clientY,
      angle: yaw ?? baseAngle,
      lastX: e.clientX,
      lastT: performance.now(),
      velocity: 0,
      moved: false,
    };
  };
  const onMove = (e: PointerEvent<HTMLSpanElement>) => {
    const d = drag.current;
    if (!d) return;
    if (!d.moved && Math.hypot(e.clientX - d.x, e.clientY - d.y) > 5) {
      d.moved = true;
    }
    if (!draggable || !d.moved) return;
    const now = performance.now();
    const dt = Math.max(1, now - d.lastT);
    d.velocity = ((e.clientX - d.lastX) / dt) * 0.9;
    d.lastX = e.clientX;
    d.lastT = now;
    setYaw(d.angle + (e.clientX - d.x) * 0.9);
  };
  const onUp = () => {
    const d = drag.current;
    drag.current = null;
    if (!d) return;
    if (!d.moved) {
      triggerEmote();
      onClick?.();
      return;
    }
    if (!draggable || typeof requestAnimationFrame !== "function") return;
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

  const motionOff = reducedMotion();
  const spinning = (autoRotate || view === "spin") && yaw === null && !motionOff;
  const aw = armWidth(model);

  return (
    <span
      className={`skin-stage ${draggable ? "skin-draggable" : ""} ${clickable ? "skin-clickable" : ""} ${idle && !motionOff ? "skin-idle" : ""} ${emoting ? "is-emoting" : ""} ${className}`.trim()}
      role="img"
      aria-label={label}
      tabIndex={draggable || interactive ? 0 : undefined}
      style={{ width: 22 * scale, height: 34 * scale }}
      onPointerDown={onDown}
      onPointerMove={onMove}
      onPointerUp={onUp}
      onPointerCancel={() => {
        drag.current = null;
      }}
      onKeyDown={(e) => {
        if (e.key === "Enter" || e.key === " ") {
          if (clickable) {
            e.preventDefault();
            triggerEmote();
            onClick?.();
          }
          return;
        }
        if (!draggable) return;
        if (e.key === "ArrowLeft" || e.key === "ArrowRight") {
          e.preventDefault();
          stopInertia();
          const step = e.key === "ArrowLeft" ? -15 : 15;
          setYaw((value) => (value ?? baseAngle) + step);
        } else if (e.key === "Home" || e.key === "Escape") {
          stopInertia();
          setYaw(null);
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
                transform: `rotateX(-6deg) rotateY(${yaw ?? baseAngle}deg)`,
              }
        }
      >
        <span className="skin-center">
          <LimbPivot limb="right-leg" aw={aw} s={scale}>
            {grouped["right-leg"].map((part) => (
              <Box key={part.id} part={part} skin={skin} s={scale} legacy={effectiveLegacy} />
            ))}
          </LimbPivot>
          <LimbPivot limb="left-leg" aw={aw} s={scale}>
            {grouped["left-leg"].map((part) => (
              <Box key={part.id} part={part} skin={skin} s={scale} legacy={effectiveLegacy} />
            ))}
          </LimbPivot>
          <LimbPivot limb="body" aw={aw} s={scale}>
            {cape && <Cape texture={cape} s={scale} />}
            {grouped.body.map((part) => (
              <Box key={part.id} part={part} skin={skin} s={scale} legacy={effectiveLegacy} />
            ))}
          </LimbPivot>
          <LimbPivot limb="right-arm" aw={aw} s={scale}>
            {grouped["right-arm"].map((part) => (
              <Box key={part.id} part={part} skin={skin} s={scale} legacy={effectiveLegacy} />
            ))}
          </LimbPivot>
          <LimbPivot limb="left-arm" aw={aw} s={scale}>
            {grouped["left-arm"].map((part) => (
              <Box key={part.id} part={part} skin={skin} s={scale} legacy={effectiveLegacy} />
            ))}
          </LimbPivot>
          <LimbPivot limb="head" aw={aw} s={scale}>
            {grouped.head.map((part) => (
              <Box key={part.id} part={part} skin={skin} s={scale} legacy={effectiveLegacy} />
            ))}
          </LimbPivot>
        </span>
      </span>
    </span>
  );
}
