import { useEffect, useState } from "react";
import { ART } from "../../core/art";
import { addSavedServer, formatCount, normalizeServerAddress, readRecentServers, subscribeRecentServers } from "../../core/servers";
import type { PartnerServer } from "../../api/types";
import type { AppData } from "../../hooks/useAppData";
import { usePartnerServers } from "../../hooks/usePartnerServers";
import { useServerJoin } from "../../hooks/useServerJoin";
import { useServerStatus } from "../../hooks/useServerStatus";
import { useTranslation } from "../../i18n";
import { Button } from "../Button";
import { PlayArrowIcon } from "../Icons";
import { FrontIcon } from "../FrontPrimitives";
import { SectionHeading } from "../LauncherDesign";
import type { PageId } from "../Navigation";
import { RecentServerTiles } from "../RecentServerCard";
import { WebPicture } from "../WebPicture";

/** A partner published on Maple's website, marked with its star. */
function PartnerTile({ server, data, onOpenAccount }: { server: PartnerServer; data: AppData; onOpenAccount: () => void }) {
  const { state } = useServerStatus(server.address);
  const { join, joining } = useServerJoin(data, onOpenAccount);
  const [notice, setNotice] = useState<string | null>(null);
  const status = state.phase === "ready" ? state.status : null;
  const icon = server.icon ?? status?.icon;
  return (
    <li className="mh-server is-partner">
      <button
        type="button"
        className="mh-server__main"
        aria-label={`Join ${server.name}`}
        title={server.description || server.address}
        onClick={() => setNotice(join(server.address))}
      >
        <span className="mh-server__icon">
          <WebPicture
            src={icon}
            size={128}
            width={40}
            height={40}
            fallback={<img src={ART.wilderness.card} alt="" width={40} height={40} />}
          />
          <span
            className={`mh-server__dot is-${status ? (status.online ? "online" : "offline") : state.phase === "loading" ? "busy" : "unknown"}`}
            aria-hidden="true"
          />
          <span className="mh-server__play" aria-hidden="true">
            {joining ? <span className="ui-btn-spinner" /> : <PlayArrowIcon />}
          </span>
        </span>
        <span className="mh-server__copy">
          <strong>
            {server.name} <span className="mh-server__partner" title="Maple partner">★</span>
          </strong>
          <span className="mh-server__status">
            {status?.online && status.playersOnline !== null
              ? `${formatCount(status.playersOnline)} online`
              : status
                ? status.online ? "Online" : "Offline"
                : state.phase === "loading" ? "Checking…" : "Status unavailable"}
          </span>
        </span>
      </button>
      {notice && <p className="mh-server__notice" role="status">{notice}</p>}
    </li>
  );
}

/** Servers to jump into: Maple's featured partners first, then the player's own. */
export function ServerStrip({
  data,
  onNavigate,
  onOpenAccount,
}: {
  data: AppData;
  onNavigate: (page: PageId) => void;
  onOpenAccount: () => void;
}) {
  const { t } = useTranslation();
  const partners = usePartnerServers();
  const [own, setOwn] = useState(() => readRecentServers().map((entry) => normalizeServerAddress(entry.address)));
  useEffect(
    () => subscribeRecentServers(() => setOwn(readRecentServers().map((entry) => normalizeServerAddress(entry.address)))),
    [],
  );
  const [adding, setAdding] = useState(false);
  const [address, setAddress] = useState("");
  const [problem, setProblem] = useState<string | null>(null);

  const featured = partners.servers
    .filter((server) => !own.includes(normalizeServerAddress(server.address)))
    .sort((a, b) => Number(b.featured) - Number(a.featured))
    .slice(0, 4);

  const add = () => {
    if (!addSavedServer(address)) {
      setProblem(t("launcher.serverInvalid"));
      return;
    }
    setAddress("");
    setProblem(null);
    setAdding(false);
  };

  return (
    <section className="mh-section" aria-label={t("launcher.servers")}>
      <SectionHeading
        title={t("launcher.servers")}
        action={
          <>
            <Button size="sm" variant="ghost" onClick={() => onNavigate("servers")}>
              {t("launcher.showAll")}
            </Button>
            <Button size="sm" aria-expanded={adding} icon={<FrontIcon name="plus" size={15} />} onClick={() => setAdding((v) => !v)}>
              {t("launcher.addServer")}
            </Button>
          </>
        }
      />
      {adding && (
        <form
          className="mh-add-server"
          onSubmit={(event) => {
            event.preventDefault();
            add();
          }}
        >
          <input
            autoFocus
            type="text"
            className="input"
            spellCheck={false}
            maxLength={255}
            aria-label={t("launcher.serverAddress")}
            aria-invalid={problem ? true : undefined}
            placeholder="play.example.net"
            value={address}
            onChange={(event) => {
              setAddress(event.target.value);
              setProblem(null);
            }}
          />
          <Button type="submit" size="sm" variant="primary" disabled={!address.trim()}>
            {t("ecosystem.common.save")}
          </Button>
          <Button size="sm" variant="ghost" onClick={() => setAdding(false)}>
            {t("ecosystem.common.cancel")}
          </Button>
          {problem && <p className="error-text" role="alert">{problem}</p>}
        </form>
      )}
      {own.length + featured.length > 0 ? (
        <ul className="mh-servers">
          {featured.map((server) => (
            <PartnerTile key={server.id} server={server} data={data} onOpenAccount={onOpenAccount} />
          ))}
          <RecentServerTiles data={data} onOpenAccount={onOpenAccount} />
        </ul>
      ) : (
        !adding && <p className="mh-empty">{t("launcher.serversEmpty")}</p>
      )}
    </section>
  );
}
