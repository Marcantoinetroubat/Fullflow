// Bun is only a best-effort build helper. Next's Node modules expect a few
// globals to exist before the CLI is evaluated; this module is preloaded by
// scripts/build/build-next-isolated.mjs when process.versions.bun is set.
import { Buffer } from "node:buffer";
import process from "node:process";

const globals = globalThis as unknown as Record<string, unknown>;
globals.process ??= process;
globals.Buffer ??= Buffer;
globals.global ??= globalThis;

export {};
