import {
  geminiChunkToResult,
  openAIChunk,
  toGeminiRequest,
} from "../translator";
import type { ChatCompletionRequest, ProviderTarget } from "../types";
import { joinUrl, mapGeminiFinish, sseResponse, toSSEStream } from "../utils/normalize";

export async function executeGemini(
  target: ProviderTarget,
  request: ChatCompletionRequest,
  signal?: AbortSignal,
): Promise<Response> {
  const key = target.apiKey ?? "";
  const url = new URL(
    joinUrl(
      target.baseUrl,
      `models/${encodeURIComponent(target.model)}:streamGenerateContent`,
    ),
  );
  url.searchParams.set("alt", "sse");
  if (key) url.searchParams.set("key", key);

  const upstream = await fetch(url, {
    method: "POST",
    headers: { "content-type": "application/json", ...target.headers },
    body: JSON.stringify(toGeminiRequest(request, target.model)),
    signal,
  });

  if (!upstream.ok || !upstream.body) return upstream;

  const stream = toSSEStream(upstream.body, (event) => {
    const result = geminiChunkToResult(event.data);
    if (result.done) return ["[DONE]"];
    const chunks: string[] = [];
    if (result.content) {
      chunks.push(JSON.stringify(openAIChunk(target.model, { content: result.content })));
    }
    if (result.finish) {
      chunks.push(
        JSON.stringify(openAIChunk(target.model, {}, mapGeminiFinish(result.finish))),
      );
    }
    return chunks;
  });

  return sseResponse(stream);
}
