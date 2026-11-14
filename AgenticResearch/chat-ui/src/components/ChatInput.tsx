import { useRef, useState, type FormEvent, type KeyboardEvent } from "react";

interface Props {
  running: boolean;
  onSend: (text: string) => void;
  onStop: () => void;
}

export function ChatInput({ running, onSend, onStop }: Props) {
  const [text, setText] = useState("");
  const ref = useRef<HTMLTextAreaElement>(null);

  const submit = (e?: FormEvent) => {
    e?.preventDefault();
    const t = text.trim();
    if (!t || running) return;
    onSend(t);
    setText("");
    if (ref.current) ref.current.style.height = "auto";
  };
  const onKeyDown = (e: KeyboardEvent<HTMLTextAreaElement>) => {
    // isComposing: Enter while a Vietnamese IME is composing must not send
    if (e.key === "Enter" && !e.shiftKey && !e.nativeEvent.isComposing) submit(e);
  };

  return (
    <form onSubmit={submit}
      className="mx-auto flex w-full max-w-3xl items-end gap-1 rounded-xl border border-neutral-300 bg-white px-2 py-1.5 focus-within:ring-2 focus-within:ring-accent dark:border-neutral-700 dark:bg-neutral-900">
      <button type="button" className="icon-btn disabled:opacity-40" disabled aria-label="Đính kèm tệp (backend chưa hỗ trợ)" title="Backend chưa nhận tệp đính kèm">
        📎
      </button>
      <textarea
        ref={ref}
        rows={1}
        value={text}
        onChange={(e) => setText(e.target.value)}
        onInput={(e) => { const el = e.currentTarget; el.style.height = "auto"; el.style.height = `${Math.min(el.scrollHeight, 200)}px`; }}
        onKeyDown={onKeyDown}
        placeholder="Hỏi trợ lý… (Enter gửi, Shift+Enter xuống dòng)"
        aria-label="Câu hỏi"
        className="max-h-[200px] flex-1 resize-none bg-transparent px-1 py-1.5 text-sm outline-none"
      />
      {running ? (
        <button type="button" className="btn bg-red-600 hover:bg-red-700" onClick={onStop} aria-label="Dừng trợ lý">■ Dừng</button>
      ) : (
        <button type="submit" className="btn" disabled={!text.trim()} aria-label="Gửi câu hỏi">Gửi</button>
      )}
    </form>
  );
}
