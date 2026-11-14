import type { Conversation } from "../types/conversation";

interface Props {
  open: boolean;
  conversations: Conversation[];
  activeId: string | null;
  onNew: () => void;
  onSelect: (id: string) => void;
  onOpenSettings: () => void;
}

const GROUPS = ["Hôm nay", "Hôm qua", "Cũ hơn"] as const;

function groupOf(c: Conversation): (typeof GROUPS)[number] {
  const startOfDay = (ms: number) => new Date(new Date(ms).toDateString()).getTime();
  const days = (startOfDay(Date.now()) - startOfDay(c.updatedAt)) / 86_400_000;
  return days < 1 ? "Hôm nay" : days < 2 ? "Hôm qua" : "Cũ hơn";
}

export function Sidebar({ open, conversations, activeId, onNew, onSelect, onOpenSettings }: Props) {
  return (
    <aside
      aria-label="Cuộc trò chuyện"
      className={`pane ${open ? "flex" : "hidden"} fixed inset-y-0 left-0 z-20 w-[260px] border-r shadow-xl wide:static wide:flex wide:shadow-none`}
    >
      <div className="p-3">
        <button type="button" className="btn w-full" onClick={onNew}>+ Cuộc trò chuyện mới</button>
      </div>
      <nav className="flex-1 overflow-y-auto px-2 text-sm">
        {GROUPS.map((group) => {
          const items = conversations.filter((c) => groupOf(c) === group);
          if (items.length === 0) return null;
          return (
            <section key={group} className="mb-3">
              <h2 className="px-2 py-1 text-xs font-medium uppercase tracking-wide text-neutral-500">{group}</h2>
              <ul>
                {items.map((c) => (
                  <li key={c.id}>
                    <button type="button" onClick={() => onSelect(c.id)} aria-current={c.id === activeId ? "page" : undefined}
                      className="btn-ghost w-full truncate text-left aria-[current]:bg-neutral-200 dark:aria-[current]:bg-neutral-800">
                      {c.title}
                    </button>
                  </li>
                ))}
              </ul>
            </section>
          );
        })}
        {conversations.length === 0 && <p className="px-2 py-1 text-neutral-400">Chưa có cuộc trò chuyện</p>}
      </nav>
      <div className="border-t border-neutral-200 p-3 dark:border-neutral-800">
        <button type="button" className="btn-ghost w-full text-left" onClick={onOpenSettings}>⚙ Cài đặt</button>
      </div>
    </aside>
  );
}
