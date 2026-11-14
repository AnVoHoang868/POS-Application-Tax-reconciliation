import { useCallback, useEffect, useRef, useState } from "react";

export interface Settings {
  mode: "mock" | "real";
  apiBase: string;
  token: string; // shortcut: JWT kept in localStorage, fine for a local dev tool; never ship this pattern to users
  email: string;
}

const STORAGE_KEY = "postax-chat-settings";
const DEFAULTS: Settings = { mode: "mock", apiBase: "http://localhost:8002", token: "", email: "" };

function load(): Settings {
  try {
    return { ...DEFAULTS, ...JSON.parse(localStorage.getItem(STORAGE_KEY) ?? "{}") };
  } catch {
    return DEFAULTS;
  }
}

export function useSettings() {
  const [settings, setSettings] = useState<Settings>(load);
  const ref = useRef(settings);
  ref.current = settings;
  useEffect(() => {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(settings));
  }, [settings]);

  const update = useCallback((patch: Partial<Settings>) => setSettings((s) => ({ ...s, ...patch })), []);

  /** POST /api/v1/auth/login; the chat endpoint needs an ADMIN token (permission `ai.use`). */
  const login = useCallback(async (email: string, password: string) => {
    const res = await fetch(`${ref.current.apiBase}/api/v1/auth/login`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ email, password }),
    });
    const body = await res.json().catch(() => null);
    if (!res.ok || !body?.success) throw new Error(body?.message ?? `HTTP ${res.status}`);
    setSettings((s) => ({ ...s, token: body.data.access_token as string, email }));
  }, []);

  const logout = useCallback(() => update({ token: "" }), [update]);

  return { settings, settingsRef: ref, update, login, logout };
}
