export type ChatRole = "system" | "user" | "assistant" | "tool";

export type MessageContent =
  | string
  | Array<{ type: string; text?: string; [key: string]: unknown }>;

export interface ChatMessage {
  role: ChatRole;
  content: MessageContent;
  name?: string;
  tool_call_id?: string;
}

export interface ChatCompletionRequest {
  model: string;
  messages: ChatMessage[];
  stream?: boolean;
  temperature?: number;
  max_tokens?: number;
  [key: string]: unknown;
}

export type ProviderProtocol = "openai" | "anthropic" | "gemini";

export interface ProviderTarget {
  id: string;
  name: string;
  protocol: ProviderProtocol;
  baseUrl: string;
  apiKey?: string;
  headers?: Record<string, string>;
  model: string;
}

export interface ChatAttempt {
  provider: string;
  model: string;
  ok: boolean;
  status?: number;
  error?: string;
}

export interface Usage {
  prompt_tokens: number;
  completion_tokens: number;
  total_tokens: number;
}

export interface OpenAIChunkChoice {
  index: number;
  delta: { role?: "assistant"; content?: string };
  finish_reason: string | null;
}

export interface OpenAIChunk {
  id: string;
  object: "chat.completion.chunk";
  created: number;
  model: string;
  choices: OpenAIChunkChoice[];
  usage?: Usage;
}

export interface TranslationResult {
  content?: string;
  finish?: string;
  usage?: Usage;
  done?: boolean;
}
