import { useRef, useState, type ComponentProps } from "react";
import ReactMarkdown from "react-markdown";
import type { Message } from "../types/message";
import { ToolCallCard } from "./ToolCallCard";
import { ApprovalCard } from "./ApprovalCard";

interface Props {
  message: Message;
  onRetry: (errorMessageId: string) => void;
  onApprove: (id: string, approved: boolean) => void;
}

export function MessageBubble({ message: m, onRetry, onApprove }: Props) {
  if (m.role === "user") {
    return (
      <div className="flex justify-end">
        <div className="max-w-[80%] rounded-2xl rounded-br-sm bg-accent px-4 py-2 text-sm whitespace-pre-wrap text-white">{m.content}</div>
      </div>
    );
  }
  switch (m.kind) {
    case "text":
      return (
        <div className="max-w-[85%] rounded-2xl rounded-bl-sm bg-neutral-100 px-4 py-2 text-sm dark:bg-neutral-800">
          <div className="prose-chat">
            <ReactMarkdown components={{ pre: CodeBlock }}>{m.content}</ReactMarkdown>
            {m.status === "streaming" && <span aria-hidden="true" className="ml-0.5 inline-block h-4 w-1.5 animate-pulse bg-neutral-400 align-middle" />}
          </div>
          {m.citations.length > 0 && (
            <ol className="mt-2 border-t border-neutral-200 pt-2 text-xs text-neutral-600 dark:border-neutral-700 dark:text-neutral-400">
              {m.citations.map((c) => (
                <li key={c.n}>
                  [{c.n}] {c.clause ? `${c.clause}, ` : ""}{c.article}, {c.doc_number} — {c.doc_title}
                </li>
              ))}
            </ol>
          )}
        </div>
      );
    case "thinking":
      return (
        <details className="max-w-[85%] text-sm text-neutral-500">
          <summary className="cursor-pointer rounded px-1 focus-visible:ring-2 focus-visible:ring-accent focus-visible:outline-none">Suy nghĩ</summary>
          <p className="mt-1 whitespace-pre-wrap border-l-2 border-neutral-300 pl-3 dark:border-neutral-700">{m.content}</p>
        </details>
      );
    case "tool_call":
      return <ToolCallCard toolCall={m.toolCall} />;
    case "approval":
      return <ApprovalCard action={m.action} params={m.params} decision={m.decision} onDecide={(ok) => onApprove(m.id, ok)} />;
    case "error":
      return (
        <div role="alert" className="flex max-w-[85%] items-center gap-3 rounded-lg border border-red-300 bg-red-50 px-3 py-2 text-sm text-red-800 dark:border-red-800 dark:bg-red-950 dark:text-red-200">
          <span className="flex-1">{m.content}</span>
          {m.retryOf && <button type="button" className="btn-ghost shrink-0" onClick={() => onRetry(m.id)}>Thử lại</button>}
        </div>
      );
  }
}

/** `<pre>` renderer for react-markdown: adds a copy button to code blocks. */
function CodeBlock({ node: _node, children, ...props }: ComponentProps<"pre"> & { node?: unknown }) {
  const ref = useRef<HTMLPreElement>(null);
  const [copied, setCopied] = useState(false);
  const copy = async () => {
    await navigator.clipboard.writeText(ref.current?.innerText ?? "");
    setCopied(true);
    setTimeout(() => setCopied(false), 1500);
  };
  return (
    <div className="group relative">
      <button type="button" onClick={copy} aria-label="Sao chép mã"
        className="absolute top-1.5 right-1.5 rounded bg-neutral-700 px-2 py-0.5 text-xs text-white opacity-70 hover:opacity-100 focus-visible:opacity-100 focus-visible:ring-2 focus-visible:ring-accent focus-visible:outline-none">
        {copied ? "Đã chép" : "Chép"}
      </button>
      <pre ref={ref} {...props}>{children}</pre>
    </div>
  );
}
