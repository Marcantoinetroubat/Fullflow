import {
  anthropicEventToResult,
  openAIChunk,
  toAnthropicRequest,
} from "../translator";
import type { ChatCompletionRequest, ProviderTarget } from "../types";
import { joinUrl, mapAnthropicFinish, sseResponse, toSSEStream } from "../utils/normalize";

export async function executeAnthropic(
  target: ProviderTarget,
  request: ChatCompletionRequest,
  signal?: AbortSignal,
): Promise<Response> {
  const headers: Record<string, string> = {
    "content-type": "application/json",
    "anthropic-version": "2023-06-01",
    ...target.headers,
  };
  if (target.apiKey) headers["x-api-key"] = target.apiKey;

  const upstream = await fetch(joinUrl(target.baseUrl, "messages"), {
    method: "POST",
    headers,
    body: JSON.stringify(toAnthropicRequest(request, target.model)),
    signal,
  });

  if (!upstream.ok || !upstream.body) return upstream;

  const stream = toSSEStream(upstream.body, (event) => {
    const result = anthropicEventToResult(event.data);
    if (result.done) return ["[DONE]"];
    const chunks: string[] = [];
    if (result.content) {
      chunks.push(JSON.stringify(openAIChunk(target.model, { content: result.content })));
    }
    if (result.finish) {
      chunks.push(
        JSON.stringify(
          openAIChunk(target.model, {}, mapAnthropicFinish(result.finish)),
        ),
      );
    }
    return chunks;
  });

  return sseResponse(stream);
}
