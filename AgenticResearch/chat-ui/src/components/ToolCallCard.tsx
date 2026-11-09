import type { ToolCall } from "../types/message";

const STATUS: Record<ToolCall["status"], { label: string; dot: string }> = {
  running: { label: "đang chạy", dot: "bg-amber-500 animate-pulse" },
  done: { label: "xong", dot: "bg-green-500" },
  failed: { label: "lỗi", dot: "bg-red-500" },
};

export function ToolCallCard({ toolCall }: { toolCall: ToolCall }) {
  const s = STATUS[toolCall.status];
  return (
    <details className="max-w-[85%] rounded-lg border border-neutral-200 bg-neutral-50 text-sm dark:border-neutral-800 dark:bg-neutral-900">
      <summary className="flex cursor-pointer items-center gap-2 px-3 py-2 focus-visible:ring-2 focus-visible:ring-accent focus-visible:outline-none">
        <span aria-hidden="true" className={`h-2 w-2 rounded-full ${s.dot}`} />
        <span className="font-mono">{toolCall.name}</span>
        <span className="text-neutral-500">· {s.label}</span>
      </summary>
      <div className="space-y-2 border-t border-neutral-200 px-3 py-2 dark:border-neutral-800">
        <Field label="Tham số" value={toolCall.input} />
        {toolCall.status !== "running" && <Field label={toolCall.status === "failed" ? "Lỗi" : "Kết quả"} value={toolCall.error ?? toolCall.output} />}
      </div>
    </details>
  );
}

function Field({ label, value }: { label: string; value: unknown }) {
  return (
    <div>
      <div className="mb-1 text-xs font-medium uppercase tracking-wide text-neutral-500">{label}</div>
      <pre className="overflow-x-auto rounded bg-neutral-100 p-2 text-xs dark:bg-neutral-800">
        {typeof value === "string" ? value : JSON.stringify(value ?? null, null, 2)}
      </pre>
    </div>
  );
}
