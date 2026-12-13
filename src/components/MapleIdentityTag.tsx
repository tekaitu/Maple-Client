import type { MapleEquippedBadge, MapleRankIdentity } from '../core/maplePlatform';

interface MapleRankLeafProps {
  rank: MapleRankIdentity;
  large?: boolean;
  className?: string;
}

export function MapleRankLeaf({ rank, large = false, className = '' }: MapleRankLeafProps) {
  return (
    <img
      src={rank.iconSrc}
      alt={rank.label}
      title={`${rank.label} (Permanent Maple Identity)`}
      draggable={false}
      className={`maple-rank-leaf${large ? ' is-lg' : ''}${className ? ` ${className}` : ''}`}
    />
  );
}

interface MapleIdentityTagProps {
  name: string;
  rank: MapleRankIdentity;
  badge?: MapleEquippedBadge | null;
  large?: boolean;
  className?: string;
}

export function MapleIdentityTag({
  name,
  rank,
  badge = null,
  large = false,
  className = '',
}: MapleIdentityTagProps) {
  return (
    <span className={`maple-identity-tag${large ? ' is-lg' : ''}${className ? ` ${className}` : ''}`}>
      <MapleRankLeaf rank={rank} large={large} />
      <span className="maple-identity-name" style={{ color: rank.textColor }}>
        {name}
      </span>
      {badge && (
        <span
          className="maple-equipped-badge"
          title={badge.partnerId ? `${badge.label} (${badge.category})` : badge.label}
          style={{
            color: badge.color,
            borderColor: `${badge.color}55`,
            backgroundColor: `${badge.color}18`,
          }}
        >
          {badge.iconUrl && (
            <img
              src={badge.iconUrl}
              alt=""
              aria-hidden="true"
              className="maple-equipped-badge-icon"
              draggable={false}
            />
          )}
          <span>{badge.label}</span>
        </span>
      )}
    </span>
  );
}
