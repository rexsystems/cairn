import { lazy, Suspense, useEffect, useRef, useState } from "react";
import { StoreProvider, useStore, type Route } from "./store";
import { Icon, type IconName } from "./components/Icon";
import { Avatar, InstanceIcon, Loading, Progress } from "./components/ui";
import { api } from "./api";
import { Home } from "./pages/Home";
import { Library } from "./pages/Library";
import { InstancePage } from "./pages/Instance";
import { CreateInstance } from "./pages/CreateInstance";
import { GlobalSearch } from "./components/GlobalSearch";
import { PrivacyPrompt } from "./components/PrivacyPrompt";
import { WindowBar } from "./components/WindowBar";
import { UpdateBanner } from "./components/UpdateBanner";
import { InstallDialog } from "./components/InstallDialog";
import { PreLaunchDialog } from "./components/PreLaunchDialog";
import { DiscordJoin } from "./components/DiscordJoin";
import { hideRecent, loadHiddenRecent, pruneHiddenRecent, recentInstances, saveHiddenRecent, type HiddenRecent } from "./lib/recent";

// Loaded on first visit: Accounts pulls in three.js for the skin view and Discover the
// markdown renderer, which together are most of the bundle.
const Discover = lazy(() => import("./pages/Discover").then((m) => ({ default: m.Discover })));
const Accounts = lazy(() => import("./pages/Accounts").then((m) => ({ default: m.Accounts })));
const Friends = lazy(() => import("./pages/Friends").then((m) => ({ default: m.Friends })));
const SettingsPage = lazy(() => import("./pages/Settings").then((m) => ({ default: m.SettingsPage })));

const NAV: { name: Route["name"]; label: string; icon: IconName }[] = [
  { name: "home", label: "Home", icon: "home" },
  { name: "library", label: "Library", icon: "library" },
  { name: "discover", label: "Discover", icon: "discover" },
  { name: "friends", label: "Friends", icon: "friends" },
  { name: "accounts", label: "Accounts", icon: "user" },
  { name: "settings", label: "Settings", icon: "settings" },
];

function Wordmark() {
  return (
    <div className="wordmark">
      <svg viewBox="0 0 392 105" fill="currentColor" role="img" aria-label="Cairn" width="104">
        <defs>
                  <g id="brand-letters">
                    <path d="M12 0H82V11H94V32H68V22H27V73H68V63H94V84H82V96H12V84H0V11H12Z" />
                    <path
                      fillRule="evenodd"
                      d="M112 23H175V34H185V96H114V86H103V61H114V51H159V42H112ZM129 68V78H159V68Z"
                    />
                    <path d="M199 30H226V96H199Z" />
                    <path d="M240 23H265V34H277V23H304V47H279V56H266V96H240Z" />
                    <path d="M314 23H340V33H351V23H381V34H392V96H366V46H352V55H340V96H314Z" />
                  </g>
                </defs>
                <use href="#brand-letters" y="9" className="depth" />
                <use href="#brand-letters" y="5" className="depth" />
                <use href="#brand-letters" />
                <path d="M199 5H226V24H199Z" fill="#b65c19" />
                <path d="M199 0H226V19H199Z" fill="#ffae32" />
              </svg>
    </div>
  );
}

function AccountSwitcher() {
  const { accounts, setAccounts, go, toast } = useStore();
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);
  const active = accounts.find((a) => a.active);
  useEffect(() => {
    if (!open) return;
    const close = (e: MouseEvent) => { if (!ref.current?.contains(e.target as Node)) setOpen(false); };
    const esc = (e: KeyboardEvent) => { if (e.key === "Escape") setOpen(false); };
    document.addEventListener("mousedown", close);
    document.addEventListener("keydown", esc);
    return () => { document.removeEventListener("mousedown", close); document.removeEventListener("keydown", esc); };
  }, [open]);
  return (
    <div ref={ref} style={{ position: "relative" }}>
      <button className="switcher" aria-label={active ? "Switch account, " + active.username : "Add account"} aria-haspopup="menu" aria-expanded={open} onClick={() => (accounts.length ? setOpen(!open) : go({ name: "accounts" }))}>
        <Avatar account={active} small />
        <span style={{ minWidth: 0, flex: 1 }}>
          <span className="switcher-name" style={{ display: "block" }}>{active ? active.username : "No account"}</span>
          <span className="small muted">{active ? (active.kind === "microsoft" ? "Microsoft" : "Offline") : "Add an account"}</span>
        </span>
        <Icon name="chevron" size={14} />
      </button>
      {open && (
        <div className="popover" role="menu" style={{ bottom: "calc(100% + 6px)", left: 0, right: 0 }}>
          {accounts.map((a) => (
            <button key={a.id} role="menuitemradio" aria-checked={a.active} className="menu-item" onClick={async () => {
              try { setAccounts(await api.setActiveAccount(a.id)); setOpen(false); toast(`Playing as ${a.username}`); }
              catch (e) { toast(String(e), true); }
            }}>
              <Avatar account={a} small />
              <span style={{ flex: 1, minWidth: 0 }}>
                <span className="switcher-name" style={{ display: "block" }}>{a.username}</span>
                <span className="small muted">{a.kind === "microsoft" ? "Microsoft" : "Offline"}</span>
              </span>
              {a.active && <span style={{ color: "var(--moss)" }}><Icon name="check" label="Active" /></span>}
            </button>
          ))}
          <hr className="divider" style={{ margin: "6px 0" }} />
          <button role="menuitem" className="menu-item" onClick={() => { setOpen(false); go({ name: "accounts" }); }}>
            <Icon name="user" /> Manage accounts
          </button>
        </div>
      )}
    </div>
  );
}

function Rail() {
  const [compact, setCompact] = useState(() => {
    try { return localStorage.getItem("cairn.compactRail") === "true"; } catch { return false; }
  });
  const toggleRail = () => {
    setCompact(!compact);
    try { localStorage.setItem("cairn.compactRail", String(!compact)); } catch { /* Session only */ }
  };
  const { route, go, instances, games, setShowSearch, toast } = useStore();
  const [hidden, setHidden] = useState<HiddenRecent>(loadHiddenRecent);
  const updateHidden = (h: HiddenRecent) => { setHidden(h); saveHiddenRecent(h); };
  useEffect(() => {
    if (!instances) return;
    const pruned = pruneHiddenRecent(instances, hidden);
    if (Object.keys(pruned).length !== Object.keys(hidden).length) updateHidden(pruned);
  }, [instances]);
  const { shown: recent, hiddenCount } = recentInstances(instances ?? [], hidden);
  const current = route.name === "instance" ? "library" : route.name;
  return (
    <nav className={compact ? "rail rail-compact" : "rail"} aria-label="Main">
      <div className="rail-brand">
        <Wordmark />
        <button className="rail-toggle" onClick={toggleRail} aria-expanded={!compact}
          title={compact ? "Expand sidebar" : "Collapse sidebar"} aria-label={compact ? "Expand sidebar" : "Collapse sidebar"}>
          <svg width="20" height="20" viewBox="0 0 20 20" fill="none" stroke="currentColor" strokeWidth="1.7" aria-hidden="true">
            <rect x="2" y="3" width="16" height="14" rx="2" /><path d="M8 3v14" />
          </svg>
        </button>
      </div>
      <div className="nav">
        <button className="nav-item rail-search" aria-label="Search library" onClick={() => setShowSearch(true)} title="Search library (Ctrl+K)">
          <Icon name="search" size={20} />
          <span>Search</span><kbd>Ctrl K</kbd>
        </button>
        {NAV.map((n) => (
          <button key={n.name} title={n.label} aria-label={n.label} className={"nav-item nav-" + n.name} aria-current={current === n.name ? "page" : undefined} onClick={() => go({ name: n.name } as Route)}>
            <Icon name={n.icon} size={20} />
            <span>{n.label}</span>
            {n.name === "library" && instances && instances.length > 0 && <span className="nav-badge">{instances.length}</span>}
          </button>
        ))}

      </div>
      {(recent.length > 0 || hiddenCount > 0) && (
        <div className="rail-section">Recent instances</div>
      )}
      <div className="rail-recent">
        {recent.map((i) => (
          <div key={i.id} className="recent-row">
            <button title={i.name} aria-label={i.name} className="nav-item" aria-current={route.name === "instance" && route.id === i.id ? "page" : undefined} onClick={() => go({ name: "instance", id: i.id })}>
              <InstanceIcon name={i.name} src={i.iconPath} small />
              <span style={{ overflow: "hidden", textOverflow: "ellipsis", whiteSpace: "nowrap", flex: 1 }}>{i.name}</span>
              {games[i.id] && games[i.id].state !== "exited" && <span className="chip chip-moss" style={{ height: 20 }}>{games[i.id].state === "running" ? "Running" : "Starting"}</span>}
            </button>
            <button className="recent-hide" aria-label={`Hide ${i.name} from recent instances`} title="Hide from recent"
              onClick={() => { updateHidden(hideRecent(hidden, i)); toast(`Hid ${i.name} from recent instances. It comes back when you play it.`); }}>
              <Icon name="close" size={14} />
            </button>
          </div>
        ))}
        {hiddenCount > 0 && (
          <button className="rail-unhide" onClick={() => updateHidden({})} title="Show the instances you hid here again">
            Show {hiddenCount} hidden
          </button>
        )}
      </div>
      <div className="rail-bottom">
        <AccountSwitcher />
      </div>
    </nav>
  );
}

function TaskTray() {
  const { tasks, dismissTask } = useStore();
  if (!tasks.length) return null;
  return (
    <div className="tray" aria-live="polite">
      {tasks.slice(-3).map((t) => (
        <div key={t.id} className={`task ${t.state === "error" ? "error" : ""}`}>
          <div className="task-title">
            <span style={{ flex: 1, minWidth: 0 }}>{t.title}</span>
            {t.state !== "running" && (
              <button className="btn btn-quiet btn-icon btn-sm" aria-label="Dismiss" onClick={() => dismissTask(t.id)}><Icon name="close" size={14} /></button>
            )}
          </div>
          <div className="task-stage">
            {t.state === "error" ? t.error : t.state === "done" ? "Done" : t.total > 0 ? `${t.stage} (${t.done} of ${t.total})` : t.stage}
          </div>
          {t.state === "running" && <Progress done={t.done} total={t.total} />}
        </div>
      ))}
    </div>
  );
}

function Toasts() {
  const { toasts } = useStore();
  return (
    <div className="toast-region" role="status" aria-live="polite">
      {toasts.map((t) => <div key={t.id} className={`toast ${t.error ? "error" : ""}`}>{t.text}</div>)}
    </div>
  );
}

function Pages() {
  const { route, showCreate, setShowCreate, showSearch, setShowSearch, installRequest, requestInstall } = useStore();
  const key = JSON.stringify(route);
  return (
    <main className="main">
      <UpdateBanner />
      <div className="page" data-page={route.name} key={key}>
        <div className="page-inner page-enter">
          <Suspense fallback={<Loading label="Loading" />}>
          {route.name === "home" && <Home />}
          {route.name === "library" && <Library />}
          {route.name === "instance" && <InstancePage id={route.id} initialTab={route.tab} />}
          {route.name === "discover" && <Discover instanceId={route.instanceId} initialType={route.projectType} openProject={route.projectId} initialQuery={route.query} />}
          {route.name === "friends" && <Friends />}
          {route.name === "accounts" && <Accounts />}
          {route.name === "settings" && <SettingsPage />}
          </Suspense>
        </div>
      </div>
      {showCreate && <CreateInstance onClose={() => setShowCreate(false)} />}
      {showSearch && <GlobalSearch onClose={() => setShowSearch(false)} />}
      {installRequest && <InstallDialog req={installRequest} onClose={() => requestInstall(null)} />}
      <PreLaunchDialog />
      <DiscordJoin />
    </main>
  );
}

function Shell() {
  return (
    <div className="shell">
      <WindowBar />
      <div className="app">
        <Rail />
        <Pages />
      </div>
      <TaskTray />
      <Toasts />
      <PrivacyPrompt />
    </div>
  );
}

export function App() {
  return (
    <StoreProvider>
      <Shell />
    </StoreProvider>
  );
}
