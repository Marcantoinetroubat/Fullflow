import { openAIChunk } from "../translator";
import type { ChatCompletionRequest, ProviderTarget } from "../types";
import { joinUrl, sseResponse, toSSEStream } from "../utils/normalize";

export async function executeOpenAICompatible(
  target: ProviderTarget,
  request: ChatCompletionRequest,
  signal?: AbortSignal,
): Promise<Response> {
  const headers: Record<string, string> = {
    "content-type": "application/json",
    ...target.headers,
  };
  if (target.apiKey) headers.authorization = `Bearer ${target.apiKey}`;

  const upstream = await fetch(joinUrl(target.baseUrl, "chat/completions"), {
    method: "POST",
    headers,
    body: JSON.stringify({ ...request, model: target.model, stream: true }),
    signal,
  });

  if (!upstream.ok || !upstream.body) return upstream;

  const contentType = upstream.headers.get("content-type") ?? "";
  if (!contentType.includes("text/event-stream")) {
    const payload = (await upstream.json()) as {
      choices?: Array<{ message?: { content?: string }; finish_reason?: string }>;
      usage?: { prompt_tokens?: number; completion_tokens?: number; total_tokens?: number };
    };
    const choice = payload.choices?.[0];
    const text = choice?.message?.content ?? "";
    const stream = new ReadableStream<Uint8Array>({
      start(controller) {
        const encoder = new TextEncoder();
        const chunks: string[] = [];
        if (text) {
          chunks.push(JSON.stringify(openAIChunk(target.model, { role: "assistant", content: text })));
        }
        chunks.push(
          JSON.stringify(openAIChunk(target.model, {}, choice?.finish_reason ?? "stop")),
        );
        for (const chunk of chunks) {
          controller.enqueue(encoder.encode(`data: ${chunk}\n\n`));
        }
        controller.enqueue(encoder.encode("data: [DONE]\n\n"));
        controller.close();
      },
    });
    return sseResponse(stream);
  }

  return sseResponse(toSSEStream(upstream.body, (event) => [event.data]));
}
