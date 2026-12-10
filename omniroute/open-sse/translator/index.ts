import type {
  ChatCompletionRequest,
  ChatMessage,
  MessageContent,
  OpenAIChunk,
  TranslationResult,
} from "../types";

export function contentToText(content: MessageContent): string {
  if (typeof content === "string") return content;
  return content
    .map((part) => (typeof part.text === "string" ? part.text : ""))
    .filter(Boolean)
    .join("\n");
}

function nonSystemMessages(messages: ChatMessage[]): ChatMessage[] {
  return messages.filter((message) => message.role !== "system");
}

function systemText(messages: ChatMessage[]): string {
  return messages
    .filter((message) => message.role === "system")
    .map((message) => contentToText(message.content))
    .join("\n\n");
}

export function openAIChunk(
  model: string,
  delta: { content?: string; role?: "assistant" },
  finish: string | null = null,
  id = `chatcmpl-omniroute-${Date.now()}`,
): OpenAIChunk {
  return {
    id,
    object: "chat.completion.chunk",
    created: Math.floor(Date.now() / 1000),
    model,
    choices: [{ index: 0, delta, finish_reason: finish }],
  };
}

export function toAnthropicRequest(
  request: ChatCompletionRequest,
  model: string,
): Record<string, unknown> {
  const system = systemText(request.messages);
  return {
    model,
    max_tokens: typeof request.max_tokens === "number" ? request.max_tokens : 1024,
    temperature: typeof request.temperature === "number" ? request.temperature : 0.7,
    stream: true,
    ...(system ? { system } : {}),
    messages: nonSystemMessages(request.messages).map((message) => ({
      role: message.role === "assistant" ? "assistant" : "user",
      content: contentToText(message.content),
    })),
  };
}

export function anthropicEventToResult(
  data: string,
): TranslationResult & { chunk?: OpenAIChunk; model?: string } {
  if (data === "[DONE]") return { done: true };
  let payload: Record<string, unknown>;
  try {
    payload = JSON.parse(data) as Record<string, unknown>;
  } catch {
    return {};
  }

  const type = typeof payload.type === "string" ? payload.type : "";

  if (type === "error") {
    const error = payload.error as { message?: string } | undefined;
    throw new Error(error?.message ?? "Anthropic stream error");
  }

  if (type === "content_block_delta") {
    const delta = payload.delta as { text?: string } | undefined;
    if (typeof delta?.text === "string" && delta.text.length > 0) {
      return { content: delta.text };
    }
    return {};
  }

  if (type === "message_delta") {
    const delta = payload.delta as { stop_reason?: string } | undefined;
    const usage = payload.usage as
      | { input_tokens?: number; output_tokens?: number }
      | undefined;
    if (usage) {
      const prompt = usage.input_tokens ?? 0;
      const completion = usage.output_tokens ?? 0;
      return {
        finish: delta?.stop_reason ?? "stop",
        usage: {
          prompt_tokens: prompt,
          completion_tokens: completion,
          total_tokens: prompt + completion,
        },
      };
    }
    return { finish: delta?.stop_reason ?? "stop" };
  }

  if (type === "message_stop") return { done: true };
  return {};
}

export function toGeminiRequest(
  request: ChatCompletionRequest,
  model: string,
): Record<string, unknown> {
  void model;
  const system = systemText(request.messages);
  return {
    ...(system ? { systemInstruction: { parts: [{ text: system }] } } : {}),
    contents: nonSystemMessages(request.messages).map((message) => ({
      role: message.role === "assistant" ? "model" : "user",
      parts: [{ text: contentToText(message.content) }],
    })),
    generationConfig: {
      temperature: typeof request.temperature === "number" ? request.temperature : 0.7,
      maxOutputTokens: typeof request.max_tokens === "number" ? request.max_tokens : 1024,
    },
  };
}

export function geminiChunkToResult(
  data: string,
): TranslationResult & { chunk?: OpenAIChunk; model?: string } {
  if (data === "[DONE]") return { done: true };
  let payload: Record<string, unknown>;
  try {
    payload = JSON.parse(data) as Record<string, unknown>;
  } catch {
    return {};
  }

  const error = payload.error as { message?: string } | undefined;
  if (error) throw new Error(error.message ?? "Gemini stream error");

  const candidates = payload.candidates as
    | Array<{
        content?: { parts?: Array<{ text?: string }> };
        finishReason?: string;
      }>
    | undefined;
  const candidate = candidates?.[0];
  const text =
    candidate?.content?.parts
      ?.map((part) => (typeof part.text === "string" ? part.text : ""))
      .join("") ?? "";

  const usageMetadata = payload.usageMetadata as
    | { promptTokenCount?: number; candidatesTokenCount?: number; totalTokenCount?: number }
    | undefined;

  if (candidate?.finishReason || usageMetadata) {
    const prompt = usageMetadata?.promptTokenCount ?? 0;
    const completion = usageMetadata?.candidatesTokenCount ?? 0;
    return {
      ...(text ? { content: text } : {}),
      ...(candidate?.finishReason ? { finish: candidate.finishReason } : {}),
      ...(usageMetadata
        ? {
            usage: {
              prompt_tokens: prompt,
              completion_tokens: completion,
              total_tokens: usageMetadata.totalTokenCount ?? prompt + completion,
            },
          }
        : {}),
    };
  }

  return text ? { content: text } : {};
}
