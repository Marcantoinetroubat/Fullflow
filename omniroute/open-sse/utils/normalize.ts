import { encodeSSE, parseSSE, type SSEEvent } from "../handlers/sseParser";

export function joinUrl(baseUrl: string, suffix: string): string {
  return `${baseUrl.replace(/\/+$/, "")}/${suffix.replace(/^\/+/, "")}`;
}

export type SseTranslate = (event: SSEEvent) => Array<string | null> | null;

/**
 * Wrap an upstream byte stream into a canonical OpenAI-style SSE stream.
 * The translator returns raw `data:` payloads; `[DONE]` is always emitted.
 */
export function toSSEStream(
  upstream: ReadableStream<Uint8Array>,
  translate: SseTranslate,
): ReadableStream<Uint8Array> {
  let done = false;
  return new ReadableStream<Uint8Array>({
    async start(controller) {
      try {
        for await (const event of parseSSE(upstream)) {
          if (event.data === "[DONE]") {
            done = true;
            controller.enqueue(encodeSSE("[DONE]"));
            continue;
          }
          const payloads = translate(event);
          if (!payloads) continue;
          for (const payload of payloads) {
            if (payload === null) continue;
            if (payload === "[DONE]") done = true;
            controller.enqueue(encodeSSE(payload));
          }
        }
        if (!done) controller.enqueue(encodeSSE("[DONE]"));
        controller.close();
      } catch (error) {
        controller.error(error);
      }
    },
    cancel(reason) {
      upstream.cancel(reason).catch(() => undefined);
    },
  });
}

export function sseResponse(stream: ReadableStream<Uint8Array>): Response {
  return new Response(stream, {
    status: 200,
    headers: {
      "content-type": "text/event-stream; charset=utf-8",
      "cache-control": "no-cache, no-transform",
      connection: "keep-alive",
      "x-accel-buffering": "no",
    },
  });
}

export function mapAnthropicFinish(reason: string | undefined): string {
  switch (reason) {
    case "max_tokens":
      return "length";
    case "tool_use":
      return "tool_calls";
    default:
      return "stop";
  }
}

export function mapGeminiFinish(reason: string | undefined): string {
  switch (reason) {
    case "MAX_TOKENS":
      return "length";
    case "SAFETY":
    case "RECITATION":
    case "BLOCKLIST":
      return "content_filter";
    default:
      return "stop";
  }
}
