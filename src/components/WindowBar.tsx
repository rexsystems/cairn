import { useEffect, useState } from "react";
import { getCurrentWindow } from "@tauri-apps/api/window";
import { CairnMark } from "../assets/CairnMark";
import { useStore } from "../store";

export function WindowBar() {
  const { info, toast, route } = useStore();
  const [active, setActive] = useState(false);
  const [maximized, setMaximized] = useState(false);
  useEffect(() => {
    // Keep platform chrome until the webview is ready. macOS keeps its traffic lights.
    if (info?.os !== "windows" && info?.os !== "linux") return;
    const win = getCurrentWindow();
    let disposed = false;
    const sync = async () => {
      const value = await win.isMaximized();
      if (!disposed) setMaximized(value);
    };
    void win
      .setDecorations(false)
      .then(() => {
        if (!disposed) {
          setActive(true);
          void sync().catch(console.warn);
        }
      })
      .catch(console.warn);
    const resize = () => void sync().catch(console.warn);
    window.addEventListener("resize", resize);
    return () => {
      disposed = true;
      window.removeEventListener("resize", resize);
    };
  }, [info?.os]);

  if (!active) return null;
  const toggle = maximized ? "Restore" : "Maximize";
  const failed = (e: unknown) => toast(String(e), true);
  return (
    <header className="window-bar">
      <div className="window-drag" data-tauri-drag-region>
        <CairnMark size={20} />
        <strong>{route.name.charAt(0).toUpperCase() + route.name.slice(1)}</strong>
        <span>{info?.version}</span>
      </div>
      <button title="Minimize" aria-label="Minimize" onClick={() => getCurrentWindow().minimize().catch(failed)}>
        <svg viewBox="0 0 16 16">
          <path d="M2 9h12" />
        </svg>
      </button>
      <button title={toggle} aria-label={toggle} onClick={() => getCurrentWindow().toggleMaximize().catch(failed)}>
        <svg viewBox="0 0 16 16">
          <path d={maximized ? "M5 5V2h9v9h-3M2 5h9v9H2Z" : "M3 3h10v10H3Z"} />
        </svg>
      </button>
      <button
        className="window-close"
        title="Close"
        aria-label="Close window"
        onClick={() => getCurrentWindow().close().catch(failed)}
      >
        <svg viewBox="0 0 16 16">
          <path d="M3 3l10 10M13 3L3 13" />
        </svg>
      </button>
    </header>
  );
}
