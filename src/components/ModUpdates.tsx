import { useEffect, useState } from "react";
import { api, type NoVersion, type UpdateCheck, type UpdateInfo, type UpdateResult } from "../api";
import { useStore } from "../store";
import { loaderLabel } from "../format";
import { Icon } from "./Icon";
import { Loading, Modal } from "./ui";

type Problem = UpdateResult["problems"][number];

const plural = (n: number, one: string, many = one + "s") => `${n} ${n === 1 ? one : many}`;

/** "Minecraft 1.21.5 with Fabric", or just the version for vanilla. */
export function targetLabel(mcVersion: string, loader: string) {
  return loader === "vanilla" ? `Minecraft ${mcVersion}` : `Minecraft ${mcVersion} with ${loaderLabel[loader] ?? loader}`;
}

/** Disables each listed mod; returns how many were switched off. */
export async function disableMods(instanceId: string, mods: NoVersion[]) {
  let n = 0;
  for (const m of mods) {
    await api.toggleContent(instanceId, m.kind, m.fileName);
    n++;
  }
  return n;
}

/** The mods that stayed on their old file because nothing exists for this version. */
export function NoVersionNotice({ instanceId, target, mods, onDisabled }: {
  instanceId: string; target: string; mods: NoVersion[]; onDisabled: (mods: NoVersion[]) => void;
}) {
  const { toast } = useStore();
  const [all, setAll] = useState(false);
  const [busy, setBusy] = useState(false);
  if (!mods.length) return null;
  const shown = all ? mods : mods.slice(0, 6);
  const disable = async () => {
    setBusy(true);
    try {
      const n = await disableMods(instanceId, mods);
      toast(`Disabled ${plural(n, "mod")}`);
      onDisabled(mods);
    } catch (e) { toast(String(e), true); } finally { setBusy(false); }
  };
  return (
    <div className="notice warn" role="status">
      <Icon name="warn" />
      <div style={{ flex: 1, minWidth: 0 }}>
        <b>{plural(mods.length, "mod")} {mods.length === 1 ? "has" : "have"} no version for {target}</b>
        <p className="small muted">These stay on the file you have, which may not load. Disable them or wait for their authors.</p>
        <ul className="no-version-list">
          {shown.map((m) => (
            <li key={m.kind + m.fileName}>
              <span>{m.title}</span>
              <span className="muted"> {m.currentVersion} · {m.source === "curseforge" ? "CurseForge" : "Modrinth"}</span>
            </li>
          ))}
        </ul>
        {mods.length > shown.length && (
          <button className="btn btn-quiet btn-sm" onClick={() => setAll(true)}>Show all {mods.length}</button>
        )}
      </div>
      <button className="btn" onClick={disable} disabled={busy}>{busy ? "Disabling..." : mods.length === 1 ? "Disable it" : "Disable them"}</button>
    </div>
  );
}

/** Dependencies an update wanted but could not bring along. */
export function UpdateProblems({ problems }: { problems: Problem[] }) {
  if (!problems.length) return null;
  return (
    <div className="notice warn" role="status">
      <Icon name="warn" />
      <div style={{ flex: 1, minWidth: 0 }}>
        <b>{plural(problems.length, "dependency", "dependencies")} could not be updated</b>
        <ul className="no-version-list">
          {problems.map((p, i) => <li key={i}><span>{p.title}</span><span className="muted">: {p.message}</span></li>)}
        </ul>
      </div>
    </div>
  );
}

/**
 * Shown after the Minecraft version or loader changes: moves every mod that has a build
 * for the new target and lists the ones that do not.
 */
export function VersionChangeDialog({ instanceId, name, mcVersion, loader, onClose, onChanged }: {
  instanceId: string; name: string; mcVersion: string; loader: string; onClose: () => void; onChanged: () => void;
}) {
  const { toast } = useStore();
  const target = targetLabel(mcVersion, loader);
  const [check, setCheck] = useState<UpdateCheck | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [updating, setUpdating] = useState(false);
  const [result, setResult] = useState<UpdateResult | null>(null);

  useEffect(() => {
    let live = true;
    api.checkUpdates(instanceId).then((c) => { if (live) setCheck(c); }).catch((e) => { if (live) setError(String(e)); });
    return () => { live = false; };
  }, [instanceId]);

  const mods: UpdateInfo[] = check?.updates ?? [];
  const missing = check?.noVersion ?? [];
  const update = async () => {
    setUpdating(true);
    try {
      const r = await api.applyUpdates(instanceId, mods);
      setResult(r);
      onChanged();
    } catch (e) { toast(String(e), true); } finally { setUpdating(false); }
  };
  const afterDisable = (gone: NoVersion[]) => {
    setCheck((c) => c && { ...c, noVersion: c.noVersion.filter((m) => !gone.includes(m)) });
    onChanged();
  };

  const nothingToDo = check && !mods.length && !missing.length;
  return (
    <Modal wide title={`Mods for ${target}`} onClose={onClose} footer={
      result || nothingToDo || error
        ? <button className="btn btn-play" onClick={onClose} data-autofocus>Done</button>
        : (
          <>
            <button className="btn" onClick={onClose}>Not now</button>
            <button className="btn btn-play" onClick={update} disabled={!check || !mods.length || updating} data-autofocus>
              <Icon name="update" />{updating ? "Updating..." : `Update ${plural(mods.length, "file")}`}
            </button>
          </>
        )
    }>
      <div className="stack" style={{ gap: 12 }}>
        {!check && !error && <Loading label={`Looking for ${target} versions of the content in ${name}`} />}
        {error && <p className="field-error">Cairn could not check for new versions: {error}</p>}
        {nothingToDo && <p className="muted">Everything in {name} already works with {target}.</p>}
        {check && !result && mods.length > 0 && (
          <div>
            <p><b>{plural(mods.length, "file")}</b> {mods.length === 1 ? "has" : "have"} a version for {target}.</p>
            <p className="small muted">{mods.slice(0, 8).map((u) => `${u.title} ${u.newVersion}`).join(", ")}{mods.length > 8 ? ` and ${mods.length - 8} more` : ""}</p>
          </div>
        )}
        {result && (
          <p><b>Updated {plural(result.updated, "file")}</b> for {target}.{missing.length ? " The mods below still have no version for it." : ""}</p>
        )}
        {result && <UpdateProblems problems={result.problems} />}
        <NoVersionNotice instanceId={instanceId} target={target} mods={missing} onDisabled={afterDisable} />
      </div>
    </Modal>
  );
}
