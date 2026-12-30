import type { ReactNode } from "react";
import type { Actor } from "../cosmetics/scene";
import { useTranslation } from "../i18n";
import { Button } from "./Button";
import { Icon } from "./Icon";
import { PlayerStage } from "./PlayerStage";
import { Spinner } from "./ui";

/** The player next to what they can choose from, and under them what is shown and what can be done with it. */
export function WardrobeStage({ load, turn, waiting = false, failed = null, onRetry, title, note, children }: {
  load: () => Promise<readonly Actor[]>;
  turn?: number;
  /** The skin itself is still on its way. */
  waiting?: boolean;
  /** Why the player's skin could not be had. */
  failed?: string | null;
  onRetry?: () => void;
  title: string;
  note?: ReactNode;
  children?: ReactNode;
}) {
  const { t } = useTranslation();
  const problem = (reason: string | null) => (
    <div className="stage-message" role="alert">
      <Icon name="warning" size={32} />
      <strong>{failed ? t("skins.appearanceFailed") : t("stage.failed")}</strong>
      {reason && <p>{reason}</p>}
      {onRetry && (
        <Button size="sm" icon={<Icon name="refresh" size={16} />} onClick={onRetry}>
          {t("common.tryAgain")}
        </Button>
      )}
    </div>
  );
  return (
    <section className="wardrobe-stage" aria-label={t("skins.previewAria")}>
      <div className="wardrobe-floor">
        {failed ? (
          problem(failed)
        ) : waiting ? (
          <div className="stage-message">
            <Spinner label={t("stage.loading")} />
          </div>
        ) : (
          <PlayerStage load={load} label={title} turn={turn} turns>
            {(state, error) =>
              state === "failed" ? (
                problem(error)
              ) : (
                <div className="stage-message">
                  <Spinner label={t("stage.loading")} />
                </div>
              )
            }
          </PlayerStage>
        )}
      </div>
      <div className="wardrobe-about" aria-live="polite">
        <strong>{title}</strong>
        {note && <span>{note}</span>}
      </div>
      {children && <div className="wardrobe-actions">{children}</div>}
    </section>
  );
}
