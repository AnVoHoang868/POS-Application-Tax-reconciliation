import { useEffect, useMemo, useState } from "react";
import { Sidebar } from "./components/Sidebar";
import { ChatArea } from "./components/ChatArea";
import { AgentPanel } from "./components/AgentPanel";
import { SettingsDialog } from "./components/SettingsDialog";
import { useChat } from "./hooks/useChat";
import { useSettings } from "./hooks/useSettings";
import { mockAgent } from "./services/mockAgent";
import { createRealAgent } from "./services/realAgent";
import type { ToolInfo } from "./types/agent";

const WIDE = "(min-width: 900px)"; // keep in sync with --breakpoint-wide in index.css

export default function App() {
  const { settings, settingsRef, update, login, logout } = useSettings();
  const service = useMemo(
    () => (settings.mode === "real" ? createRealAgent(() => settingsRef.current) : mockAgent),
    [settings.mode, settingsRef],
  );
  const chat = useChat(service);
  const [tools, setTools] = useState<ToolInfo[]>([]);
  useEffect(() => { void service.listTools().then(setTools); }, [service]);

  const [sidebarOpen, setSidebarOpen] = useState(false); // only matters below 900px
  const [panelOpen, setPanelOpen] = useState(() => window.matchMedia(WIDE).matches);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const closeDrawers = () => {
    setSidebarOpen(false);
    if (!window.matchMedia(WIDE).matches) setPanelOpen(false);
  };

  return (
    <div className="flex h-full">
      <Sidebar
        open={sidebarOpen}
        conversations={chat.conversations}
        activeId={chat.active?.id ?? null}
        onNew={() => { chat.newChat(); closeDrawers(); }}
        onSelect={(id) => { chat.select(id); closeDrawers(); }}
        onOpenSettings={() => setSettingsOpen(true)}
      />
      <ChatArea
        title={chat.active?.title ?? "Cuộc trò chuyện mới"}
        messages={chat.active?.messages ?? []}
        running={chat.running}
        panelOpen={panelOpen}
        onOpenSidebar={() => setSidebarOpen(true)}
        onTogglePanel={() => setPanelOpen((v) => !v)}
        onSend={chat.send}
        onStop={chat.stop}
        onRetry={chat.retry}
        onApprove={chat.approve}
      />
      <AgentPanel
        open={panelOpen}
        status={chat.status}
        steps={chat.steps}
        tools={tools}
        source={settings.mode === "real" ? `backend ${settings.apiBase}` : "giả lập"}
      />
      {(sidebarOpen || panelOpen) && (
        <button type="button" aria-label="Đóng bảng" onClick={closeDrawers} className="fixed inset-0 z-10 bg-black/40 wide:hidden" />
      )}
      <SettingsDialog
        open={settingsOpen}
        onClose={() => setSettingsOpen(false)}
        settings={settings}
        onChange={update}
        onLogin={login}
        onLogout={logout}
      />
    </div>
  );
}
