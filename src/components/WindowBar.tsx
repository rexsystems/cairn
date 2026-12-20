import { useEffect, useState } from "react";
import { getCurrentWindow } from "@tauri-apps/api/window";
import { CairnMark } from "../assets/CairnMark";
import { useStore } from "../store";

/** Whether Cairn should draw its own title bar: only for a frameless window on Windows or Linux. */
export function wantsCustomBar(os: string | undefined, decorated: boolean): boolean {
  return (os === "windows" || os === "linux") && !decorated;
}

export function WindowBar() {
  const { info, toast, route } = useStore();
  const [active, setActive] = useState(false);
  const [maximized, setMaximized] = useState(false);
  const [focused, setFocused] = useState(true);
  const os = info?.os;

  useEffect(() => {
    if (os !== "windows" && os !== "linux") return;
    const win = getCurrentWindow();
    let disposed = false;
    const unlisten: Array<() => void> = [];
    const sync = () =>
      win
        .isMaximized()
        .then((value) => {
          if (!disposed) setMaximized(value);
        })
        .catch(console.warn);
    // The window is created without a frame unless the user picked the system title bar
    // (decided in Rust before the window opens, so Linux never shows two bars).
    void win
      .isDecorated()
      .then((decorated) => {
        if (disposed || !wantsCustomBar(os, decorated)) return;
        setActive(true);
        void sync();
      })
      .catch(console.warn);
    void win
      .onFocusChanged(({ payload }) => setFocused(payload))
      .then((stop) => (disposed ? stop() : unlisten.push(stop)))
      .catch(console.warn);
    const resize = () => void sync();
    window.addEventListener("resize", resize);
    return () => {
      disposed = true;
      window.removeEventListener("resize", resize);
      unlisten.forEach((stop) => stop());
    };
  }, [os]);

  // Linux compositors draw no border or shadow around a frameless window, so outline it.
  useEffect(() => {
    const root = document.documentElement;
    if (active && os === "linux") root.dataset.frame = maximized ? "maximized" : "custom";
    else delete root.dataset.frame;
    return () => {
      delete root.dataset.frame;
    };
  }, [active, os, maximized]);

  if (!active) return null;
  const toggle = maximized ? "Restore" : "Maximize";
  const failed = (e: unknown) => toast(String(e), true);
  return (
    <header className="window-bar" data-inactive={focused ? undefined : ""}>
      <div className="window-drag" data-tauri-drag-region>
        <CairnMark size={20} />
        <strong>{route.name.charAt(0).toUpperCase() + route.name.slice(1)}</strong>
        <span>{info?.version}</span>
      </div>
      <button title="Minimize" aria-label="Minimize" onClick={() => getCurrentWindow().minimize().catch(failed)}>
        <svg viewBox="0 0 16 16">
          <path d="M3 8.5h10" />
        </svg>
      </button>
      <button title={toggle} aria-label={toggle} onClick={() => getCurrentWindow().toggleMaximize().catch(failed)}>
        <svg viewBox="0 0 16 16">
          <path d={maximized ? "M5.5 5.5V3h7.5v7.5h-2.5M3 5.5h7.5V13H3Z" : "M3.5 3.5h9v9h-9Z"} />
        </svg>
      </button>
      <button
        className="window-close"
        title="Close"
        aria-label="Close window"
        onClick={() => getCurrentWindow().close().catch(failed)}
      >
        <svg viewBox="0 0 16 16">
          <path d="M4 4l8 8M12 4l-8 8" />
        </svg>
      </button>
    </header>
  );
}
