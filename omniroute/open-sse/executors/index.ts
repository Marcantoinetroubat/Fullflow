import type { ChatCompletionRequest, ProviderTarget } from "../types";
import { executeAnthropic } from "./anthropic";
import { executeGemini } from "./gemini";
import { executeOpenAICompatible } from "./openai";

export function executeTarget(
  target: ProviderTarget,
  request: ChatCompletionRequest,
  signal?: AbortSignal,
): Promise<Response> {
  switch (target.protocol) {
    case "anthropic":
      return executeAnthropic(target, request, signal);
    case "gemini":
      return executeGemini(target, request, signal);
    case "openai":
    default:
      return executeOpenAICompatible(target, request, signal);
  }
}
