import { useEffect, useState } from "react";
import { api } from "../api";

/** Minecraft version Horizon plays until the app says which one the installed build plays. */
export const HORIZON_MC_FALLBACK = "26.4.1";

let known: string | null = null;
let asking: Promise<string> | null = null;

function ask(): Promise<string> {
  if (!asking) {
    asking = Promise.resolve()
      .then(() => api.horizonMcVersion())
      .then((v) => (known = v || HORIZON_MC_FALLBACK))
      .catch(() => {
        asking = null;
        return HORIZON_MC_FALLBACK;
      });
  }
  return asking;
}

/** Horizon follows new Minecraft releases, so the version comes from the installed build. */
export function useHorizonMcVersion(): string {
  const [version, setVersion] = useState(known ?? HORIZON_MC_FALLBACK);
  useEffect(() => {
    let alive = true;
    ask().then((v) => alive && setVersion(v));
    return () => { alive = false; };
  }, []);
  return version;
}

/** Whether an instance with this loader and Minecraft version can play with Horizon. */
export function horizonSupported(loader: string, mcVersion: string, horizonVersion: string): boolean {
  return loader === "vanilla" && mcVersion === horizonVersion;
}
