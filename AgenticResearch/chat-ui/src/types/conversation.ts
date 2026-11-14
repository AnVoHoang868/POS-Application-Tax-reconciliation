import type { Message } from "./message";

export interface Conversation {
  id: string;
  title: string; // first user message, truncated
  messages: Message[];
  createdAt: number;
  updatedAt: number;
}
