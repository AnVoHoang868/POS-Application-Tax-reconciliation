import type { AgentStatus, PlanStep, ToolInfo } from "../types/agent";

interface Props {
  open: boolean;
  status: AgentStatus;
  steps: PlanStep[];
  tools: ToolInfo[];
  source: string;
}

const STATUS: Record<AgentStatus, { label: string; dot: string }> = {
  idle: { label: "Rảnh", dot: "bg-neutral-400" },
  thinking: { label: "Đang suy nghĩ", dot: "bg-blue-500 animate-pulse" },
  using_tool: { label: "Đang dùng công cụ", dot: "bg-amber-500 animate-pulse" },
  waiting_approval: { label: "Chờ phê duyệt", dot: "bg-purple-500" },
  error: { label: "Lỗi", dot: "bg-red-500" },
};
const STEP_ICON: Record<PlanStep["status"], string> = { pending: "○", running: "◐", done: "●", failed: "✕" };

export function AgentPanel({ open, status, steps, tools, source }: Props) {
  const s = STATUS[status];
  return (
    <aside aria-label="Trạng thái agent"
      className={`pane ${open ? "flex" : "hidden"} fixed inset-y-0 right-0 z-20 w-[320px] overflow-y-auto border-l shadow-xl wide:static wide:shadow-none`}>
      <Section title="Trạng thái">
        <p className="flex items-center gap-2 text-sm" role="status">
          <span aria-hidden="true" className={`h-2.5 w-2.5 rounded-full ${s.dot}`} />
          {s.label}
        </p>
        <p className="mt-1 text-xs text-neutral-500">Nguồn: {source}</p>
      </Section>
      <Section title="Kế hoạch">
        {steps.length === 0 ? <p className="text-sm text-neutral-400">Chưa có kế hoạch</p> : (
          <ol className="space-y-1 text-sm">
            {steps.map((st) => (
              <li key={st.id} className={`flex gap-2 ${st.status === "failed" ? "text-red-600" : st.status === "pending" ? "text-neutral-400" : ""}`}>
                <span aria-hidden="true" className={st.status === "running" ? "animate-pulse" : ""}>{STEP_ICON[st.status]}</span>
                <span className="sr-only">{st.status}</span>
                {st.title}
              </li>
            ))}
          </ol>
        )}
      </Section>
      <Section title={`Công cụ (${tools.length})`}>
        <ul className="space-y-2 text-sm">
          {tools.map((t) => (
            <li key={t.name}>
              <div className="font-mono text-xs">{t.name}</div>
              <div className="text-xs text-neutral-500">{t.description}</div>
            </li>
          ))}
        </ul>
      </Section>
    </aside>
  );
}

function Section({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section className="border-b border-neutral-200 p-3 last:border-b-0 dark:border-neutral-800">
      <h2 className="mb-2 text-xs font-medium uppercase tracking-wide text-neutral-500">{title}</h2>
      {children}
    </section>
  );
}
