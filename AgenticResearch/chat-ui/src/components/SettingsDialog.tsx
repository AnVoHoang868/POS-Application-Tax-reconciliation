import { useEffect, useRef, useState, type FormEvent } from "react";
import type { Settings } from "../hooks/useSettings";

interface Props {
  open: boolean;
  onClose: () => void;
  settings: Settings;
  onChange: (patch: Partial<Settings>) => void;
  onLogin: (email: string, password: string) => Promise<void>;
  onLogout: () => void;
}

export function SettingsDialog({ open, onClose, settings, onChange, onLogin, onLogout }: Props) {
  const ref = useRef<HTMLDialogElement>(null);
  const [email, setEmail] = useState(settings.email);
  const [password, setPassword] = useState("");
  const [note, setNote] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    const d = ref.current;
    if (!d) return;
    if (open && !d.open) d.showModal(); // native dialog: focus trap and Escape for free
    else if (!open && d.open) d.close();
  }, [open]);

  const login = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setNote(null);
    try {
      await onLogin(email, password);
      setPassword("");
      setNote("Đăng nhập thành công.");
    } catch (err) {
      setNote(`Đăng nhập thất bại: ${(err as Error).message}`);
    } finally {
      setBusy(false);
    }
  };

  const field = "w-full rounded-lg border border-neutral-300 bg-white px-2 py-1.5 text-sm focus-visible:ring-2 focus-visible:ring-accent focus-visible:outline-none dark:border-neutral-700 dark:bg-neutral-800";
  return (
    <dialog ref={ref} onClose={onClose} aria-labelledby="settings-title"
      className="m-auto w-[min(440px,calc(100vw-2rem))] rounded-xl border border-neutral-200 bg-white p-0 text-neutral-900 backdrop:bg-black/40 dark:border-neutral-800 dark:bg-neutral-900 dark:text-neutral-100">
      <div className="flex items-center justify-between border-b border-neutral-200 px-4 py-3 dark:border-neutral-800">
        <h2 id="settings-title" className="text-sm font-semibold">Cài đặt</h2>
        <button type="button" className="icon-btn" aria-label="Đóng" onClick={onClose}>✕</button>
      </div>
      <div className="space-y-4 p-4 text-sm">
        <fieldset>
          <legend className="mb-1 font-medium">Nguồn trả lời</legend>
          {([["mock", "Giả lập (không cần backend)"], ["real", "Backend thật (PosTax API)"]] as const).map(([mode, label]) => (
            <label key={mode} className="flex items-center gap-2 py-0.5">
              <input type="radio" name="mode" checked={settings.mode === mode} onChange={() => onChange({ mode })} />
              {label}
            </label>
          ))}
        </fieldset>

        <label className="block">
          <span className="mb-1 block font-medium">Địa chỉ backend</span>
          <input className={field} value={settings.apiBase} onChange={(e) => onChange({ apiBase: e.target.value.replace(/\/+$/, "") })} />
        </label>

        {settings.token ? (
          <div className="flex items-center justify-between rounded-lg bg-neutral-100 px-3 py-2 dark:bg-neutral-800">
            <span>Đã đăng nhập: <strong>{settings.email}</strong></span>
            <button type="button" className="btn-ghost" onClick={onLogout}>Đăng xuất</button>
          </div>
        ) : (
          <form onSubmit={login} className="space-y-2">
            <p className="text-neutral-500">Endpoint chat yêu cầu tài khoản ADMIN (quyền ai.use).</p>
            <input className={field} type="email" placeholder="Email" autoComplete="username" value={email} onChange={(e) => setEmail(e.target.value)} required />
            <input className={field} type="password" placeholder="Mật khẩu" autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} required />
            <button type="submit" className="btn w-full" disabled={busy}>{busy ? "Đang đăng nhập…" : "Đăng nhập"}</button>
          </form>
        )}
        {note && <p role="status" className="text-neutral-600 dark:text-neutral-400">{note}</p>}
      </div>
    </dialog>
  );
}
