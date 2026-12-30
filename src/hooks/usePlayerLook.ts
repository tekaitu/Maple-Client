import { useMemo } from "react";
import { getOrAssignOfflineSkin } from "../core/defaultSkins";
import type { SkinModel } from "../api/types";
import type { Account } from "./useAuth";
import { usePlayerAppearance } from "./useAppearance";
import { usePlayAs } from "./usePlayAs";

export interface PlayerLook {
  /** Null when nobody is signed in and no offline name is set. */
  name: string | null;
  /** The Minecraft account being played with. Null offline. */
  uuid: string | null;
  offline: boolean;
  /** The skin to show. Null while the account's own is loading or when it could not be had. */
  skin: string | null;
  model: SkinModel;
  /** The cape the Minecraft account wears. */
  cape: string | null;
  loading: boolean;
  error: string | null;
  reload: () => void;
}

/** What the player who would start the game now looks like. Offline players get one of Minecraft's own skins. */
export function usePlayerLook(account: Account): PlayerLook {
  const playAs = usePlayAs();
  const offline = playAs.mode === "offline";
  const profile = !offline && account.state.phase === "signedIn" ? account.state.profile : null;
  const { appearance, loading, error, reload } = usePlayerAppearance(profile?.id ?? null);
  const offlineName = offline ? playAs.name.trim() : "";
  const given = useMemo(() => getOrAssignOfflineSkin(offlineName || null), [offlineName]);
  const look = profile
    ? { skin: appearance?.skin ?? null, model: appearance?.model ?? "classic", cape: appearance?.cape ?? null }
    : { skin: given.texture, model: given.model, cape: null };
  return { ...look, name: profile?.name ?? (offlineName || null), uuid: profile?.id ?? null, offline, loading: Boolean(profile) && loading, error: profile ? error : null, reload };
}
