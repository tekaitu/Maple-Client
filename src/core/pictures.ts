import { convertFileSrc } from "@tauri-apps/api/core";

const CACHED_HOSTS = ["mapleclient.net", "cdn.modrinth.com", "forgecdn.net", "textures.minecraft.net"];

/**
 * The address under which the launcher keeps this picture on disk (`picture_cache.rs`), so it is
 * downloaded once and also shows offline. `size` asks for a small still copy, at most that many
 * pixels wide and high: use it for icons in long lists. Anything that isn't a picture on one of
 * the known sites, such as a `data:` address, comes back unchanged.
 */
export function cachedPicture(url: string, size?: number): string {
  if (typeof window === "undefined" || !("__TAURI_INTERNALS__" in window)) return url;
  let host: string;
  try {
    const parsed = new URL(url);
    if (parsed.protocol !== "https:" && parsed.protocol !== "http:") return url;
    host = parsed.hostname;
  } catch {
    return url;
  }
  if (!CACHED_HOSTS.some((known) => host === known || host.endsWith(`.${known}`))) return url;
  const address = convertFileSrc(url, "maple-picture");
  return size ? `${address}?size=${size}` : address;
}
