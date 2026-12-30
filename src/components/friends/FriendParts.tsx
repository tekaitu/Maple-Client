import { useCallback, type ReactNode } from "react";
import type { SocialFriend, SocialPlayerCard, SocialPresence } from "../../api/types";
import { skinActor } from "../../cosmetics/assets";
import { formatPresenceDisplay, whereabouts, type PresenceBucket } from "../../core/social";
import { resolveMapleIdentityPresentation } from "../../core/mapleIdentity";
import { usePlayerAppearance } from "../../hooks/useAppearance";
import { useTranslation, type I18nContextValue } from "../../i18n";
import { Button } from "../Button";
import { Icon } from "../Icon";
import { PlayerStage } from "../PlayerStage";
import { SkinHead } from "../SkinHead";
import { WebPicture } from "../WebPicture";

type Translate = I18nContextValue["t"];

/** The name with the leaf in the role's colour, and the badge the player chose to show. */
export function MaplePlayerName({ player, heading: Name = "strong" }: { player: SocialPlayerCard; heading?: "strong" | "h2" | "h3" }) {
  const look = resolveMapleIdentityPresentation(player);
  return (
    <span className="fr-player-name">
      <span className="fr-maple-icon" title={look.iconTitle} style={{ color: look.iconColorHex }}>
        <WebPicture src={look.iconAssetUrl} size={48} width={18} height={18} fallback={<Icon name="leaf" />} />
      </span>
      <Name className="fr-player-username">{player.username}</Name>
      {look.equippedBadge && (
        <span className="fr-equipped-badge" style={{ color: look.equippedBadge.colorHex }}>
          <WebPicture src={look.equippedBadge.iconAssetUrl} size={48} width={13} height={13} />
          <span>{look.equippedBadge.label}</span>
        </span>
      )}
    </span>
  );
}

const BUCKET_LABEL: Record<PresenceBucket, string> = {
  online: "Online",
  away: "Away",
  idle: "Idle",
  dnd: "Do Not Disturb",
  offline: "Offline",
};

export function PresenceDot({ bucket, label }: { bucket: PresenceBucket; label?: string }) {
  const tip = label ?? BUCKET_LABEL[bucket];
  return <span className={`fr-presence-dot is-${bucket}`} role="img" aria-label={tip} title={tip} />;
}

/** Where a friend is, in words. */
export function whereText(presence: SocialPresence | null | undefined, t: Translate): string {
  const where = whereabouts(presence);
  if (where.kind === "server") return t("friends.where.server", { server: where.server });
  if (where.kind === "seen") return t("friends.where.seen", { ago: where.ago });
  return t(`friends.where.${where.kind}`);
}

export function serverOf(presence: SocialPresence | null | undefined): string | null {
  const where = whereabouts(presence);
  return where.kind === "server" ? where.server : null;
}

export function FriendFace({ player, presence, size }: { player: SocialPlayerCard; presence?: SocialPresence | null; size: number }) {
  const { bucket, detail } = formatPresenceDisplay(presence);
  return (
    <span className="fr-avatar-wrap">
      <SkinHead uuid={player.minecraftUuid} name={player.username} skinUrl={player.skinUrl ?? undefined} size={size} />
      <span className={`fr-avatar-status is-${bucket}`} role="img" aria-label={detail} title={detail} />
    </span>
  );
}

/** A player as they look in the game. Their face stands in while the skin loads or when it can't be had. */
export function PlayerPortrait({ player, frame, turn = 24 }: { player: SocialPlayerCard; frame: "bust" | "player"; turn?: number }) {
  const { t } = useTranslation();
  const { appearance } = usePlayerAppearance(player.minecraftUuid);
  const skin = appearance?.skin ?? null;
  const model = appearance?.model ?? "classic";
  const load = useCallback(async () => (skin ? [await skinActor(skin, model)] : []), [skin, model]);
  if (!skin) {
    return (
      <span className="fr-portrait is-face">
        <SkinHead uuid={player.minecraftUuid} name={player.username} skinUrl={player.skinUrl ?? undefined} size={frame === "bust" ? 56 : 88} />
      </span>
    );
  }
  return <PlayerStage load={load} frame={frame} turn={turn} tilt={4} plays={false} label={`${t("skins.previewAria")}: ${player.username}`} className="fr-portrait" />;
}

export function FriendsEmpty({ icon, title, body, action }: { icon: ReactNode; title: string; body: string; action?: ReactNode }) {
  return (
    <div className="fr-empty">
      <div className="fr-empty-icon" aria-hidden="true">
        {icon}
      </div>
      <h3>{title}</h3>
      <p className="muted">{body}</p>
      {action && <div className="fr-empty-action">{action}</div>}
    </div>
  );
}

/** One friend who is online, with what one can do right now. */
export function FriendCard({ friend, joining, onJoin, onMessage, onProfile }: {
  friend: SocialFriend;
  joining: boolean;
  onJoin: ((server: string) => void) | null;
  onMessage: () => void;
  onProfile: () => void;
}) {
  const { t } = useTranslation();
  const { player, presence } = friend;
  const server = serverOf(presence);
  const { bucket } = formatPresenceDisplay(presence);
  return (
    <article className="fr-card" aria-label={player.username}>
      <button type="button" className="fr-card-look" onClick={onProfile} aria-label={`${t("friends.viewProfile")}: ${player.username}`}>
        <PlayerPortrait player={player} frame="bust" />
      </button>
      <div className="fr-card-about">
        <MaplePlayerName player={player} heading="h3" />
        <p className="fr-card-where">
          <span className={`fr-presence-dot is-${bucket}`} aria-hidden="true" />
          <span title={server ?? undefined}>{server ?? whereText(presence, t)}</span>
        </p>
        <div className="fr-card-actions">
          {server && onJoin && (
            <Button size="sm" variant="primary" loading={joining} aria-label={`${t("friends.join")} ${player.username}`} onClick={() => onJoin(server)}>
              {t("friends.join")}
            </Button>
          )}
          <Button size="sm" aria-label={`${t("friends.message")} ${player.username}`} onClick={onMessage}>
            {t("friends.message")}
          </Button>
        </div>
      </div>
    </article>
  );
}
