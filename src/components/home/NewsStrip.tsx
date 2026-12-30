import { Icon } from "../Icon";
import { useState } from "react";
import { api, errorMessage } from "../../api/client";
import type { UpdateCheck } from "../../api/types";
import { versionArt } from "../../core/art";
import { notify } from "../../core/notifications";
import { useMapleDashboard } from "../../hooks/useMapleDashboard";
import { useTranslation } from "../../i18n";
import { Button } from "../Button";
import { FilterChips } from "../LauncherDesign";
import { HomePanel } from "./HomePanel";

type Kind = "update" | "announcement";

export interface NewsEntry {
  id: string;
  kind: Kind;
  badge: string;
  highlighted: boolean;
  title: string;
  text: string;
  date: string | null;
  url: string | null;
}

/** The website's announcements and the newest release in one list, newest first. Nothing in it is made up. */
export function useNews(check: UpdateCheck | null) {
  const { t } = useTranslation();
  const dashboard = useMapleDashboard();
  const entries: NewsEntry[] = dashboard.news.map((item) => ({
    id: item.id,
    kind: "announcement",
    badge: t("launcher.badgeNews"),
    highlighted: false,
    title: item.title,
    text: item.body,
    date: item.date,
    url: item.url,
  }));
  if (check) {
    entries.push({
      id: `release-${check.latest}`,
      kind: "update",
      badge: t(check.available ? "launcher.badgeUpdate" : "launcher.badgeCurrent"),
      highlighted: check.available,
      title: `Maple Client ${check.latest}`,
      text: check.notes.trim() || check.installMessage,
      date: check.publishedAt,
      url: check.pageUrl,
    });
  }
  const time = (entry: NewsEntry) => (entry.date ? Date.parse(entry.date) || 0 : 0);
  entries.sort((a, b) => Number(b.highlighted) - Number(a.highlighted) || time(b) - time(a));
  return { entries, unavailable: dashboard.phase === "unavailable", loading: dashboard.phase === "loading" };
}

const ANNOUNCEMENT_ART = ["1.19", "1.20", "1.21"];

/** Announcements come without a picture. Each keeps its own one from the launcher, chosen by its id. */
export function newsArt(entry: NewsEntry, version: string): string | null {
  if (entry.kind === "update") return versionArt(version);
  let sum = 0;
  for (const letter of entry.id) sum += letter.charCodeAt(0);
  return versionArt(ANNOUNCEMENT_ART[sum % ANNOUNCEMENT_ART.length]);
}

export function openNews(entry: NewsEntry): void {
  if (!entry.url) return;
  void (entry.kind === "update" ? api.openUpdatePage(entry.url) : api.openMaplePage(entry.url)).catch((error: unknown) =>
    notify({ title: "Could not open the page", body: errorMessage(error), tone: "bad", category: "system" }),
  );
}

/** One announcement or release. The whole card opens it when it has a page. */
export function NewsCard({ entry, art, wide = false }: { entry: NewsEntry; art: string | null; wide?: boolean }) {
  const { t, lang } = useTranslation();
  const date = entry.date && !Number.isNaN(Date.parse(entry.date)) ? new Date(entry.date) : null;
  const body = (
    <>
      <span className="mh-news__art" aria-hidden="true">
        {art ? <img src={art} alt="" loading="lazy" decoding="async" /> : <Icon name="news" size={24} />}
        <span className={`mh-badge ${entry.highlighted ? "is-new" : ""}`.trim()}>{entry.badge}</span>
      </span>
      <span className="mh-news__copy">
        <strong>{entry.title}</strong>
        {entry.text && <span className="mh-news__text">{entry.text}</span>}
        <span className="mh-news__foot">
          {date && <time dateTime={entry.date ?? undefined}>{date.toLocaleDateString(lang, { day: "numeric", month: "short", year: "numeric" })}</time>}
          {entry.url && <span className="mh-news__more">{t("launcher.readMore")}</span>}
        </span>
      </span>
    </>
  );
  const className = `mh-news ${wide ? "is-wide" : ""}`.trim();
  return entry.url ? (
    <button type="button" className={className} onClick={() => openNews(entry)}>{body}</button>
  ) : (
    <article className={className}>{body}</article>
  );
}

export function NewsStrip({ check, version, onOpenNews }: { check: UpdateCheck | null; version: string; onOpenNews: () => void }) {
  const { t } = useTranslation();
  const { entries, unavailable, loading } = useNews(check);
  const [filter, setFilter] = useState<"all" | Kind>("all");
  const kinds = new Set(entries.map((entry) => entry.kind));
  const shown = entries.filter((entry) => filter === "all" || entry.kind === filter).slice(0, 3);

  return (
    <HomePanel
      title={t("launcher.news")}
      className="hw-news"
      actions={
          <>
            {kinds.size > 1 && (
              <FilterChips
                label={t("launcher.news")}
                value={filter}
                onChange={setFilter}
                options={[
                  { value: "all", label: t("launcher.filterAll") },
                  { value: "update", label: t("launcher.filterUpdates") },
                  { value: "announcement", label: t("launcher.filterAnnouncements") },
                ]}
              />
            )}
            <Button size="sm" variant="ghost" onClick={onOpenNews}>{t("launcher.showAll")}</Button>
          </>
      }
    >
      {shown.length > 0 ? (
        <div className={`mh-news-grid has-${shown.length}`}>
          {shown.map((entry) => (
            <NewsCard key={entry.id} entry={entry} art={newsArt(entry, version)} />
          ))}
        </div>
      ) : (
        <p className="mh-empty" role="status">
          {loading ? "…" : unavailable ? t("launcher.newsUnavailable") : t("launcher.newsEmpty")}
        </p>
      )}
    </HomePanel>
  );
}
