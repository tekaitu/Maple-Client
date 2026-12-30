import { useCallback, useEffect, useRef, useState, type KeyboardEvent, type PointerEvent, type ReactNode } from "react";
import { useTranslation } from "../i18n";
import type { Actor } from "../cosmetics/scene";
import { aroundPlayer, boundsOfActors, draw, framing } from "../cosmetics/scene";
import { useGraphics } from "../cosmetics/webgl";
import type { View } from "../cosmetics/view";
import { Icon } from "./Icon";

export type StageState = "loading" | "ready" | "failed";

/** A pet has to look alive, not smooth: this is half of what a screen can show. */
const BETWEEN_PICTURES = 1000 / 30;
const STEP = 15;
/** What one press of a turn button does, and how long the picture takes to get there. */
const QUARTER = 45;
const TURNING = 180;

interface StageProps {
  /** Gets what to draw, in front-to-back order. A new function loads again, so keep it with useCallback. */
  load: () => Promise<readonly Actor[]>;
  /** Says in words what the picture shows. */
  label: string;
  /** From where the player is seen, in degrees: 0 is the face, 180 the back. */
  turn?: number;
  tilt?: number;
  /** `player` shows the whole player, `bust` head and shoulders, `content` only what is drawn. */
  frame?: "player" | "content" | "bust";
  /** Whether it can be turned: with the mouse, the arrow keys and two buttons. */
  turns?: boolean;
  /** Animated capes and pets only play when this is set. */
  plays?: boolean;
  className?: string;
  /** Shown while loading and where loading failed. */
  children?: (state: StageState, error: string | null) => ReactNode;
}

function reducedMotion(): boolean {
  return (
    document.documentElement.dataset.reduceMotion === "true" ||
    (typeof window.matchMedia === "function" && window.matchMedia("(prefers-reduced-motion: reduce)").matches)
  );
}

/**
 * Draws players and cosmetics. It draws once and then only again when something changed: when it is
 * turned or resized, and for animated capes and pets when their next picture is due. Nothing is
 * drawn while it is scrolled away or the window is hidden.
 */
export function PlayerStage({ load, label, turn = 24, tilt = 7, frame = "player", turns = false, plays = true, className = "", children }: StageProps) {
  const canvas = useRef<HTMLCanvasElement>(null);
  const { t } = useTranslation();
  const swing = useRef(0);
  const [actors, setActors] = useState<readonly Actor[] | null>(null);
  const [state, setState] = useState<StageState>("loading");
  const [error, setError] = useState<string | null>(null);
  const angle = useRef(turn);
  const redraw = useRef<() => void>(() => undefined);
  const drag = useRef<{ id: number; x: number; from: number } | null>(null);

  useEffect(() => useGraphics(), []);

  useEffect(() => {
    let current = true;
    setState((before) => (before === "ready" ? before : "loading"));
    load().then(
      (next) => {
        if (!current) return;
        setActors(next);
        setError(null);
        setState("ready");
      },
      (reason: unknown) => {
        if (!current) return;
        setActors(null);
        setError(reason instanceof Error ? reason.message : String(reason));
        setState("failed");
      },
    );
    return () => {
      current = false;
    };
  }, [load]);

  useEffect(() => {
    angle.current = turn;
    redraw.current();
  }, [turn]);

  useEffect(() => {
    const target = canvas.current;
    if (!target || !actors) return;
    let visible = false;
    let timer: ReturnType<typeof setTimeout> | undefined;
    let picture = 0;
    const start = performance.now();
    const still = !plays || reducedMotion();
    const bounds = frame === "content" ? boundsOfActors(actors) : aroundPlayer(actors);
    let whole: { aspect: number; view: View } | null = null;

    const paint = () => {
      picture = 0;
      if (!visible || document.hidden) return;
      const { width, height } = target;
      if (width === 0 || height === 0) return;
      const ms = still ? 0 : performance.now() - start;
      const aspect = width / height;
      let view: View;
      if (frame === "bust" || !bounds) {
        view = { turn: angle.current, tilt, at: [0, 25.2, 0], height: 17.5 };
      } else if (frame === "content") {
        view = framing(bounds, angle.current, tilt, aspect);
      } else {
        if (whole?.aspect !== aspect) whole = { aspect, view: framing(bounds, 0, tilt, aspect, true, 1.04) };
        view = { ...whole.view, turn: angle.current };
      }
      draw(target, actors, view, ms);
      clearTimeout(timer);
      const next = still ? Infinity : Math.min(...actors.map((actor) => actor.next(ms)));
      if (next !== Infinity) timer = setTimeout(ask, Math.max(BETWEEN_PICTURES, next));
    };
    const ask = () => {
      if (!picture) picture = requestAnimationFrame(paint);
    };
    redraw.current = ask;

    const resized = new ResizeObserver(() => {
      const by = Math.min(2, window.devicePixelRatio || 1);
      const [width, height] = [Math.round(target.clientWidth * by), Math.round(target.clientHeight * by)];
      if (target.width === width && target.height === height) return;
      target.width = width;
      target.height = height;
      // At once, or an empty picture would flash.
      paint();
    });
    const seen = new IntersectionObserver(([entry]) => {
      visible = entry.isIntersecting;
      if (visible) ask();
      else clearTimeout(timer);
    });
    resized.observe(target);
    seen.observe(target);
    document.addEventListener("visibilitychange", ask);
    return () => {
      resized.disconnect();
      seen.disconnect();
      document.removeEventListener("visibilitychange", ask);
      clearTimeout(timer);
      cancelAnimationFrame(picture);
      redraw.current = () => undefined;
    };
  }, [actors, frame, plays, tilt]);

  const turnTo = useCallback((degrees: number) => {
    angle.current = ((degrees % 360) + 360) % 360;
    redraw.current();
  }, []);

  /** Turns there within a moment, so that it is clear which way it went. */
  const swingBy = (degrees: number) => {
    cancelAnimationFrame(swing.current);
    const from = angle.current;
    if (reducedMotion()) return turnTo(from + degrees);
    const start = performance.now();
    const step = (now: number) => {
      const done = Math.min(1, Math.max(0, (now - start) / TURNING));
      turnTo(from + degrees * (1 - (1 - done) ** 3));
      if (done < 1) swing.current = requestAnimationFrame(step);
    };
    swing.current = requestAnimationFrame(step);
  };
  useEffect(() => () => cancelAnimationFrame(swing.current), []);

  const hold = (event: PointerEvent<HTMLCanvasElement>) => {
    if (!turns || event.button !== 0) return;
    cancelAnimationFrame(swing.current);
    drag.current = { id: event.pointerId, x: event.clientX, from: angle.current };
    event.currentTarget.setPointerCapture(event.pointerId);
  };
  const pull = (event: PointerEvent<HTMLCanvasElement>) => {
    const held = drag.current;
    if (held?.id === event.pointerId) turnTo(held.from + (event.clientX - held.x) * 0.6);
  };
  const press = (event: KeyboardEvent<HTMLCanvasElement>) => {
    if (!turns) return;
    if (event.key === "ArrowLeft") turnTo(angle.current - STEP);
    else if (event.key === "ArrowRight") turnTo(angle.current + STEP);
    else if (event.key === "Home") turnTo(turn);
    else return;
    event.preventDefault();
  };

  return (
    <div className={`stage ${className}`} data-state={state}>
      <canvas
        ref={canvas}
        role="img"
        aria-label={label}
        tabIndex={turns ? 0 : undefined}
        data-turns={turns || undefined}
        onPointerDown={hold}
        onPointerMove={pull}
        onPointerUp={() => (drag.current = null)}
        onPointerCancel={() => (drag.current = null)}
        onKeyDown={press}
      />
      {turns && state === "ready" && (
        <div className="stage-turn">
          <button type="button" aria-label={t("stage.turnLeft")} title={t("stage.turnLeft")} onClick={() => swingBy(-QUARTER)}>
            <Icon name="turn_left" />
          </button>
          <button type="button" aria-label={t("stage.turnRight")} title={t("stage.turnRight")} onClick={() => swingBy(QUARTER)}>
            <Icon name="turn_right" />
          </button>
        </div>
      )}
      {state !== "ready" && children?.(state, error)}
    </div>
  );
}
