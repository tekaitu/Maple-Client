import { useState } from "react";
import { LICENSE_SECTIONS } from "../content/license";
import { useTranslation } from "../i18n";

/**
 * The license. In "gate" mode it must be accepted before the launcher is used;
 * in "view" mode it can simply be read and closed.
 */
export function LicenseDialog({
  mode,
  onAccept,
  onDecline,
  onClose,
}: {
  mode: "gate" | "view";
  onAccept?: () => void;
  onDecline?: () => void;
  onClose?: () => void;
}) {
  const { t, dir } = useTranslation();
  const [agreed, setAgreed] = useState(false);
  return (
    <div className="modal-backdrop" dir={dir}>
      <div className="modal" role="dialog" aria-modal="true" aria-labelledby="license-title">
        <h2 id="license-title" className="modal-title">
          {t("dialogs.licenseTitle")}
        </h2>
        <div className="license-text" tabIndex={0} aria-label={t("dialogs.licenseTextAria")}>
          {LICENSE_SECTIONS.map((s, i) => (
            <section key={s.title}>
              <h3>
                {i + 1}. {s.title}
              </h3>
              <p>{s.body}</p>
            </section>
          ))}
        </div>
        {mode === "gate" ? (
          <>
            <label className="check">
              <input type="checkbox" checked={agreed} onChange={(e) => setAgreed(e.target.checked)} />
              <span>{t("dialogs.licenseAgreeCheck")}</span>
            </label>
            <div className="row">
              <button type="button" className="btn btn-primary btn-pill btn-glow" disabled={!agreed} onClick={onAccept}>
                {t("dialogs.licenseAcceptGate")}
              </button>
              <button type="button" className="btn btn-pill btn-quiet" onClick={onDecline}>
                {t("dialogs.licenseDeclineGate")}
              </button>
            </div>
          </>
        ) : (
          <div className="row">
            <button type="button" className="btn btn-pill" onClick={onClose}>
              {t("common.close")}
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
