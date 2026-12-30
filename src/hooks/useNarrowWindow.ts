import { useSyncExternalStore } from "react";

/** Below this width the side menu is always minimized, so that pages keep their room. */
const NARROW = "(max-width: 1000px)";
const query = () => (typeof window.matchMedia === "function" ? window.matchMedia(NARROW) : null);

export function useNarrowWindow(): boolean {
  return useSyncExternalStore(
    (changed) => {
      const media = query();
      media?.addEventListener?.("change", changed);
      return () => media?.removeEventListener?.("change", changed);
    },
    () => query()?.matches ?? false,
  );
}
