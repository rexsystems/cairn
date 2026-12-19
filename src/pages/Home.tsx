import { useEffect, useState } from "react";
import { api, fileSrc, type InstanceView, type SearchHit } from "../api";
import { useStore } from "../store";
import { Icon } from "../components/Icon";
import { EmptyState, ErrorState, InstanceIcon, Loading } from "../components/ui";
import { PlayButton } from "../components/PlayButton";
import { Landscape } from "../components/Landscape";
import { compactNumber, loaderLabel, playTime, relativeTime } from "../format";

function Panorama({ inst }: { inst?: InstanceView }) {
  const { go, setShowCreate } = useStore();
  const [failed, setFailed] = useState<string>();
  const shot = inst?.cover && inst.cover !== failed ? fileSrc(inst.cover) : null;
  return (
    <section className={shot ? "panorama snapshot" : "panorama"} aria-labelledby="hero-title">
      {shot ? (
        <img className="panorama-photo" src={shot} alt="" onError={() => setFailed(inst?.cover ?? undefined)} />
      ) : (
        <Landscape cabin />
      )}
      <div className="panorama-body">
        {inst ? (
          <>
            <h1 id="hero-title">{inst.name}</h1>
            <div className="game-meta">
              <span>Minecraft {inst.mcVersion}</span>
              <span>
                {inst.useHorizon ? "Horizon" : loaderLabel[inst.loader]} {inst.loaderVersion}
              </span>
              {inst.modCount > 0 && (
                <span>
                  {inst.modCount} {inst.modCount === 1 ? "mod" : "mods"}
                </span>
              )}
            </div>
            <div className="game-actions">
              <PlayButton id={inst.id} />
              <button className="btn manage" onClick={() => go({ name: "instance", id: inst.id })}>
                <Icon name="settings" /> Manage
              </button>
            </div>
            {!!inst.lastPlayed && (
              <div className="play-history">
                Last played {relativeTime(inst.lastPlayed)}
                {inst.playSeconds > 0 && " · " + playTime(inst.playSeconds) + " total"}
              </div>
            )}
          </>
        ) : (
          <>
            <h1 id="hero-title">Welcome to Cairn</h1>
            <p>Start with a Minecraft version and a mod loader, or install a modpack with everything set up.</p>
            <div className="game-actions">
              <button className="btn btn-play" onClick={() => setShowCreate(true)}>
                <Icon name="plus" />
                Create instance
              </button>
              <button className="btn manage" onClick={() => go({ name: "discover", projectType: "modpack" })}>
                <Icon name="discover" />
                Browse modpacks
              </button>
            </div>
          </>
        )}
      </div>
    </section>
  );
}

function QuickLaunch({ inst }: { inst: InstanceView }) {
  const { go } = useStore();
  return (
    <div className="quick-launch">
      <button className="quick-open" title={inst.name} onClick={() => go({ name: "instance", id: inst.id })}>
        <InstanceIcon name={inst.name} src={inst.iconPath} />
        <span className="quick-name">
          <strong>{inst.name}</strong>
          <span>
            {inst.useHorizon ? "Horizon" : loaderLabel[inst.loader]} {inst.mcVersion}
          </span>
        </span>
      </button>
      <PlayButton id={inst.id} compact />
    </div>
  );
}

export function Home() {
  const { instances, instancesError, refreshInstances, go, setShowCreate } = useStore();
  const [packs, setPacks] = useState<SearchHit[] | null>(null);
  const [packsError, setPacksError] = useState<string | null>(null);

  const loadPacks = () => {
    setPacksError(null);
    api
      .search({ query: "", facets: [["project_type:modpack"]], index: "follows", offset: 0, limit: 7 })
      .then((r) => setPacks(r.hits))
      .catch((e) => setPacksError(String(e)));
  };
  useEffect(loadPacks, []);

  const sorted = instances
    ? [...instances].sort((a, b) => (b.lastPlayed ?? b.created) - (a.lastPlayed ?? a.created))
    : [];
  const top = sorted[0];

  return (
    <>
      {instances === null && !instancesError && (
        <div className="skeleton" style={{ minHeight: 300 }} aria-label="Loading instances" />
      )}
      {instancesError && (
        <ErrorState title="Your instances could not be read" error={instancesError} onRetry={refreshInstances} />
      )}
      {instances && <Panorama inst={top} />}
      {top && (
        <section className="stack" aria-labelledby="recent-h">
          <div className="page-head">
            <h2 id="recent-h">{sorted.length === 1 ? "Library" : "Other instances"}</h2>
            <div className="row">
              <button className="btn btn-quiet btn-sm" onClick={() => go({ name: "library" })}>
                Open library
              </button>
              <button className="btn btn-sm" onClick={() => setShowCreate(true)}>
                <Icon name="plus" size={16} />
                New instance
              </button>
            </div>
          </div>
          <div className="quick-grid">
            {sorted.slice(1, 5).map((inst) => (
              <QuickLaunch key={inst.id} inst={inst} />
            ))}
          </div>
        </section>
      )}

      <section className="stack" aria-labelledby="packs-h">
        <div className="page-head">
          <h2 id="packs-h">Popular on Modrinth</h2>
          <button className="btn btn-quiet" onClick={() => go({ name: "discover", projectType: "modpack" })}>
            Browse modpacks
          </button>
        </div>
        {packs === null && !packsError && <Loading label="Loading modpacks from Modrinth" />}
        {packsError && <ErrorState title="Modrinth could not be reached" error={packsError} onRetry={loadPacks} />}
        {packs && packs.length === 0 && (
          <EmptyState title="No modpacks returned">
            Modrinth answered with an empty list. Try again later.
          </EmptyState>
        )}
        {packs && packs.length > 0 && (
          <div className="pack-row">
            {packs.slice(0, 7).map((p) => (
              <button
                key={p.project_id}
                className="card pack-card"
                onClick={() => go({ name: "discover", projectType: "modpack", projectId: p.project_id })}
              >
                <div className="cover">
                  {(p.featured_gallery || p.gallery?.[0]) && (
                    <img src={p.featured_gallery || p.gallery![0]} alt="" loading="lazy" />
                  )}
                </div>
                <div className="body">
                  {p.icon_url ? <img src={p.icon_url} alt="" /> : <span style={{ width: 40 }} />}
                  <div style={{ minWidth: 0 }}>
                    <h3>{p.title}</h3>
                    <p
                      className="small muted"
                      style={{
                        display: "-webkit-box",
                        WebkitLineClamp: 2,
                        WebkitBoxOrient: "vertical",
                        overflow: "hidden",
                      }}
                    >
                      {p.description}
                    </p>
                    <p className="small muted" style={{ marginTop: 6 }}>
                      {compactNumber(p.downloads)} downloads, {compactNumber(p.follows)} followers
                    </p>
                  </div>
                </div>
              </button>
            ))}
          </div>
        )}
      </section>
    </>
  );
}
