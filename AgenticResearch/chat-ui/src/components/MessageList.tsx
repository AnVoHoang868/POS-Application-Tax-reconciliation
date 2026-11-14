import { useEffect, useRef } from "react";
import type { Message } from "../types/message";
import { MessageBubble } from "./MessageBubble";

interface Props {
  messages: Message[];
  onRetry: (errorMessageId: string) => void;
  onApprove: (id: string, approved: boolean) => void;
}

export function MessageList({ messages, onRetry, onApprove }: Props) {
  const bottom = useRef<HTMLDivElement>(null);
  const last = messages[messages.length - 1];
  const lastLength = last && "content" in last ? last.content.length : 0;
  useEffect(() => {
    bottom.current?.scrollIntoView({ block: "end" }); // block body: some browsers return a Promise here
  }, [messages.length, lastLength]);

  if (messages.length === 0) {
    return (
      <div className="flex flex-1 items-center justify-center p-4 text-center text-sm text-neutral-400">
        Hỏi về số liệu cửa hàng ("Doanh thu hôm nay?") hoặc quy định thuế ("Ngưỡng doanh thu chịu thuế GTGT?")
      </div>
    );
  }
  return (
    <div className="flex-1 overflow-y-auto" role="log" aria-live="polite" aria-label="Tin nhắn">
      <div className="mx-auto flex max-w-3xl flex-col gap-3 p-4">
        {messages.map((m) => <MessageBubble key={m.id} message={m} onRetry={onRetry} onApprove={onApprove} />)}
        <div ref={bottom} />
      </div>
    </div>
  );
}
