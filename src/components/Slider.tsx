import type { CSSProperties, InputHTMLAttributes } from "react";

type SliderProps = Omit<InputHTMLAttributes<HTMLInputElement>, "type" | "min" | "max" | "value"> & { min: number; max: number; value: number };

/** A native range input that looks the same on every system: the browser's own track ignores the theme. */
export function Slider({ min, max, value, className = "", ...rest }: SliderProps) {
  const filled = max > min ? ((value - min) / (max - min)) * 100 : 0;
  return (
    <input
      type="range"
      min={min}
      max={max}
      value={value}
      className={`slider ${className}`.trim()}
      style={{ "--filled": `${Math.min(100, Math.max(0, filled))}%` } as CSSProperties}
      {...rest}
    />
  );
}
