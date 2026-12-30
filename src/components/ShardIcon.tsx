/** The official Maple Shard, cut from the website's own picture so that the crystal fills its box. */
export function ShardIcon({ size = 18 }: { size?: number }) {
  return <img src="/assets/shards/shard.png" alt="" aria-hidden="true" className="shard-icon" width={size} height={size} draggable={false} />;
}
