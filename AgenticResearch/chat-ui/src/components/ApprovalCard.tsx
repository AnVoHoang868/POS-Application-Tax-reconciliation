interface Props {
  action: string;
  params: Record<string, unknown>;
  decision: "pending" | "approved" | "rejected";
  onDecide: (approved: boolean) => void;
}

export function ApprovalCard({ action, params, decision, onDecide }: Props) {
  return (
    <div role="group" aria-label="Yêu cầu phê duyệt"
      className="max-w-[85%] rounded-lg border border-amber-300 bg-amber-50 p-3 text-sm dark:border-amber-700 dark:bg-amber-950">
      <div className="mb-1 text-xs font-medium uppercase tracking-wide text-amber-700 dark:text-amber-400">Trợ lý xin phép thực hiện</div>
      <p className="font-medium">{action}</p>
      <pre className="my-2 overflow-x-auto rounded bg-white/60 p-2 text-xs dark:bg-black/30">{JSON.stringify(params, null, 2)}</pre>
      {decision === "pending" ? (
        <div className="flex gap-2">
          <button type="button" className="btn" onClick={() => onDecide(true)}>Đồng ý</button>
          <button type="button" className="btn-ghost" onClick={() => onDecide(false)}>Từ chối</button>
        </div>
      ) : (
        <p className="text-neutral-600 dark:text-neutral-400">{decision === "approved" ? "✓ Đã đồng ý" : "✕ Đã từ chối"}</p>
      )}
    </div>
  );
}
