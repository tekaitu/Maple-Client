/** The website page that sells and explains Maple Shards. It lives beside the store. */
export function shardsUrl(storeUrl: string | null): string {
  return new URL("/shards", storeUrl ?? "https://store.mapleclient.net").toString();
}
