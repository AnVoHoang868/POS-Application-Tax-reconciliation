import type { Message } from "../types/message";
import { MessageList } from "./MessageList";
import { ChatInput } from "./ChatInput";

interface Props {
  title: string;
  messages: Message[];
  running: boolean;
  panelOpen: boolean;
  onOpenSidebar: () => void;
  onTogglePanel: () => void;
  onSend: (text: string) => void;
  onStop: () => void;
  onRetry: (errorMessageId: string) => void;
  onApprove: (id: string, approved: boolean) => void;
}

export function ChatArea({ title, messages, running, panelOpen, onOpenSidebar, onTogglePanel, onSend, onStop, onRetry, onApprove }: Props) {
  return (
    <main className="flex min-w-0 flex-1 flex-col">
      <header className="flex items-center gap-2 border-b border-neutral-200 px-3 py-2 dark:border-neutral-800">
        <button type="button" className="icon-btn wide:hidden" aria-label="Mở danh sách trò chuyện" onClick={onOpenSidebar}>☰</button>
        <h1 className="flex-1 truncate text-sm font-medium">{title}</h1>
        <button type="button" className="icon-btn" aria-label={panelOpen ? "Ẩn bảng agent" : "Hiện bảng agent"} aria-pressed={panelOpen} onClick={onTogglePanel}>▤</button>
      </header>
      <MessageList messages={messages} onRetry={onRetry} onApprove={onApprove} />
      <div className="border-t border-neutral-200 p-3 dark:border-neutral-800">
        <ChatInput running={running} onSend={onSend} onStop={onStop} />
      </div>
    </main>
  );
}
