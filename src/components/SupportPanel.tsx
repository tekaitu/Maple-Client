import { useEffect, useMemo, useState, type FormEvent } from "react";
import { api, errorMessage } from "../api/client";
import {
  SUPPORT_CATEGORIES,
  buildSupportReferenceCode,
  categoryAllowsAnonymous,
  clearSupportDraft,
  formatSupportClipboardSummary,
  isMapleAccountComplete,
  readSupportDraft,
  validateSupportDraft,
  writeSupportDraft,
  type SupportCategoryId,
  type SupportDraft,
  type SupportValidationErrorKey,
  type SupportValidationField,
} from "../core/support";
import { notify } from "../core/notifications";
import type { AppData } from "../hooks/useAppData";
import { useTranslation } from "../i18n";
import { Icon } from "./Icon";
import type { PageId } from "./Navigation";
import { Badge, Banner, Card } from "./ui";

export function SupportPanel({
  data,
  onNavigate,
}: {
  data: AppData;
  onNavigate: (page: PageId, section?: string) => void;
}) {
  const { t } = useTranslation();
  const snapshot = data.maple?.snapshot ?? null;
  const accountCompleted = isMapleAccountComplete(snapshot);
  const appVersion = data.app.status === "ready" ? data.app.data.version : null;

  const [draft, setDraft] = useState<SupportDraft>(readSupportDraft);
  const [errors, setErrors] = useState<Partial<Record<SupportValidationField, SupportValidationErrorKey>>>({});
  const [preparedRef, setPreparedRef] = useState<string | null>(null);
  const [copiedSummary, setCopiedSummary] = useState(false);

  useEffect(() => {
    writeSupportDraft(draft);
  }, [draft]);

  const anonymousAllowed = categoryAllowsAnonymous(draft.category);
  const requiresAuthBlock = !anonymousAllowed && !accountCompleted;

  const updateDraft = (patch: Partial<SupportDraft>) => {
    setDraft((prev) => ({ ...prev, ...patch }));
    setPreparedRef(null);
  };

  const categoryLabels = useMemo(
    () => ({
      bug_report: {
        label: t("support.categories.bug_report.label"),
        description: t("support.categories.bug_report.description"),
      },
      crash_help: {
        label: t("support.categories.crash_help.label"),
        description: t("support.categories.crash_help.description"),
      },
      connection_issue: {
        label: t("support.categories.connection_issue.label"),
        description: t("support.categories.connection_issue.description"),
      },
      account_access: {
        label: t("support.categories.account_access.label"),
        description: t("support.categories.account_access.description"),
      },
      purchases_maple_plus: {
        label: t("support.categories.purchases_maple_plus.label"),
        description: t("support.categories.purchases_maple_plus.description"),
      },
      safety_appeal: {
        label: t("support.categories.safety_appeal.label"),
        description: t("support.categories.safety_appeal.description"),
      },
    }),
    [t],
  );

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault();
    const validation = validateSupportDraft(draft, { accountCompleted });
    setErrors(validation.errors);
    if (!validation.valid) {
      return;
    }

    const refCode = buildSupportReferenceCode();
    setPreparedRef(refCode);
    notify({
      title: t("support.confirmationTitle"),
      body: t("support.confirmationBody", { id: refCode }),
      tone: "info",
      importance: "important",
      dedupeKey: `support:${refCode}`,
      target: { page: "settings", section: "support" },
    });
  };

  const openPortal = () => {
    void api.openWebsite().catch((error: unknown) => {
      notify({ title: "Could not open Maple support", body: errorMessage(error), tone: "bad", category: "system" });
    });
  };

  const copySummary = () => {
    const code = preparedRef ?? buildSupportReferenceCode();
    const text = formatSupportClipboardSummary(draft, {
      referenceCode: code,
      accountName: accountCompleted ? snapshot?.username : null,
      minecraftUuid: accountCompleted ? snapshot?.minecraftUuid : null,
      appVersion,
    });
    void (async () => {
      try {
        if (!navigator.clipboard?.writeText) throw new Error("Clipboard access is unavailable.");
        await navigator.clipboard.writeText(text);
        setCopiedSummary(true);
        window.setTimeout(() => setCopiedSummary(false), 2000);
      } catch (error) {
        notify({ title: "Could not copy the support summary", body: errorMessage(error), tone: "bad", category: "system" });
      }
    })();
  };

  return (
    <div className="support-panel">
      <Card
        title={t("support.title")}
        tone="blue"
        icon={<Icon name="shield" />}
        description={t("support.subtitle")}
        action={
          <Badge tone={anonymousAllowed ? "good" : accountCompleted ? "good" : "warn"}>
            {anonymousAllowed
              ? t("support.anonymousAllowedBadge")
              : t("support.signInRequiredBadge")}
          </Badge>
        }
      >
        <div className="row" style={{ alignItems: "center", justifyContent: "space-between", flexWrap: "wrap", gap: 10 }}>
          {accountCompleted ? (
            <span className="muted small">
              <Icon name="singleplayer" /> {t("support.signingInAs", { name: snapshot?.username ?? "Minecraft Player" })}
            </span>
          ) : (
            <span className="muted small">{t("support.anonymousModeNote")}</span>
          )}
          <span className="muted small">{t("support.draftSavedNote")}</span>
        </div>

        <div className="field">
          <span id="support-category-label" className="field-label">
            {t("support.categoryLabel")}
          </span>
          <div className="support-categories" role="radiogroup" aria-labelledby="support-category-label">
            {SUPPORT_CATEGORIES.map((cat) => {
              const selected = draft.category === cat.id;
              const copy = categoryLabels[cat.id as SupportCategoryId];
              return (
                <button
                  key={cat.id}
                  type="button"
                  role="radio"
                  aria-checked={selected}
                  className={`support-cat-btn ${selected ? "is-active" : ""}`.trim()}
                  onClick={() => {
                    updateDraft({ category: cat.id });
                    setErrors({});
                  }}
                >
                  <div className="support-cat-top">
                    <strong>{copy.label}</strong>
                    <Badge tone={cat.anonymousAllowed ? "neutral" : "warn"}>
                      {cat.anonymousAllowed
                        ? t("support.anonymousAllowedBadge")
                        : t("support.signInRequiredBadge")}
                    </Badge>
                  </div>
                  <span className="support-cat-desc">{copy.description}</span>
                </button>
              );
            })}
          </div>
          {errors.category && (
            <p className="error-text" role="alert">
              {t(errors.category)}
            </p>
          )}
        </div>

        {requiresAuthBlock ? (
          <Banner
            tone="warn"
            title={t("support.authGateTitle")}
            actions={
              <button type="button" className="btn btn-primary" onClick={() => onNavigate("accounts")}>
                <Icon name="singleplayer" />
                {t("support.authGateAction")}
              </button>
            }
          >
            {t("support.authGateBody")}
          </Banner>
        ) : (
          <form className="support-form" onSubmit={handleSubmit} noValidate>
            {!accountCompleted && (
              <div className="resolution-row">
                <div className="field">
                  <label htmlFor="support-contact-name">{t("support.contactNameLabel")}</label>
                  <input
                    id="support-contact-name"
                    type="text"
                    placeholder={t("support.contactNamePlaceholder")}
                    value={draft.contactName}
                    aria-invalid={errors.contactName ? true : undefined}
                    onChange={(e) => updateDraft({ contactName: e.target.value })}
                  />
                  {errors.contactName && (
                    <p className="error-text" role="alert">
                      {t(errors.contactName)}
                    </p>
                  )}
                </div>

                <div className="field">
                  <label htmlFor="support-contact-handle">{t("support.contactEmailLabel")}</label>
                  <input
                    id="support-contact-handle"
                    type="text"
                    placeholder={t("support.contactEmailPlaceholder")}
                    value={draft.contactHandle}
                    aria-invalid={errors.contactHandle ? true : undefined}
                    onChange={(e) => updateDraft({ contactHandle: e.target.value })}
                  />
                  {errors.contactHandle && (
                    <p className="error-text" role="alert">
                      {t(errors.contactHandle)}
                    </p>
                  )}
                </div>
              </div>
            )}

            <div className="field">
              <label htmlFor="support-subject">{t("support.subjectLabel")}</label>
              <input
                id="support-subject"
                type="text"
                maxLength={140}
                placeholder={t("support.subjectPlaceholder")}
                value={draft.subject}
                aria-invalid={errors.subject ? true : undefined}
                onChange={(e) => updateDraft({ subject: e.target.value })}
              />
              {errors.subject && (
                <p className="error-text" role="alert">
                  {t(errors.subject)}
                </p>
              )}
            </div>

            <div className="field">
              <label htmlFor="support-details">{t("support.detailsLabel")}</label>
              <textarea
                id="support-details"
                rows={5}
                placeholder={t("support.detailsPlaceholder")}
                value={draft.details}
                aria-invalid={errors.details ? true : undefined}
                onChange={(e) => updateDraft({ details: e.target.value })}
              />
              {errors.details && (
                <p className="error-text" role="alert">
                  {t(errors.details)}
                </p>
              )}
            </div>

            <p className="muted small">{t("support.attachmentsNote")}</p>

            {preparedRef && (
              <Banner
                tone="info"
                title={t("support.contractNoticeTitle")}
                actions={
                  <div className="row" style={{ gap: 8 }}>
                    <button type="button" className="btn btn-primary" onClick={openPortal}>
                      <Icon name="external" />
                      {t("support.openPortalButton")}
                    </button>
                    <button type="button" className="btn" onClick={copySummary}>
                      <Icon name="copy" />
                      {copiedSummary ? t("common.copied") : t("common.copy")}
                    </button>
                  </div>
                }
              >
                <span style={{ display: "block", margin: "0 0 6px" }}>{t("support.contractNoticeBody")}</span>
                <span className="mono small" style={{ display: "block" }}>
                  <Icon name="check" /> {t("support.confirmationBody", { id: preparedRef })}
                </span>
              </Banner>
            )}

            <div className="row" style={{ justifyContent: "space-between", flexWrap: "wrap", gap: 10 }}>
              <div className="row" style={{ gap: 8, flexWrap: "wrap" }}>
                <button type="submit" className="btn btn-primary">
                  {t("support.submitButton")}
                </button>
                <button type="button" className="btn" onClick={openPortal}>
                  <Icon name="external" />
                  {t("support.openPortalButton")}
                </button>
              </div>
              <button
                type="button"
                className="btn btn-quiet"
                onClick={() => {
                  clearSupportDraft();
                  setDraft({
                    category: draft.category,
                    subject: "",
                    details: "",
                    contactName: "",
                    contactHandle: "",
                  });
                  setErrors({});
                  setPreparedRef(null);
                }}
              >
                {t("support.clearForm")}
              </button>
            </div>
          </form>
        )}
      </Card>
    </div>
  );
}
