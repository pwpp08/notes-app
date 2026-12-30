// A trial of NVIDIA's free models for the tutor. The prompts stay the ones in gemini.ts: what would
// go to Gemini is put into the shape NVIDIA reads, and the answer back into Gemini's, so the app
// reads both alike. No network and no key in here.

import type { Action, buildRequest } from "./gemini.ts";

export const NVIDIA_API = "https://integrate.api.nvidia.com/v1/chat/completions";
/** The header a person's NVIDIA key comes in, and the one naming the model they chose. */
export const NVIDIA_KEY = "x-nvidia-key";
export const NVIDIA_MODEL = "x-nvidia-model";

/**
 * The general models that read pictures and had a free endpoint on build.nvidia.com on
 * 25 December 2026. NVIDIA changes what it hosts, so this list and the one in the app
 * (ai/Nvidia.kt) are all that needs changing. The first is used when none is named.
 */
export const NVIDIA_MODELS = [
  "nvidia/nemotron-3.5-super-vl-120b-a12b",
  "qwen/qwen4-35b-a3b",
  "thinkingmachines/inkling-2-mini",
  "nvidia/nemotron-3.5-lightning-30b-a3b",
];

/** Fast specialized NVIDIA endpoints from the architecture spec. */
export const NVIDIA_EMBED_MODEL = "nvidia/nemotron-3.5-embed-1b";
export const NVIDIA_ASR_MODEL = "nvidia/parakeet-tdt-0.6b";

/** Tutor and visual questions allowed on NVIDIA. Cards, scans, figures and transcripts stay with Gemini. */
export const NVIDIA_ACTIONS: Action[] = ["next", "find", "explain", "check", "chat", "visual3d"];

export function nvidiaRequest(model: string, request: ReturnType<typeof buildRequest>) {
  const messages: { role: string; content: unknown }[] = [{ role: "system", content: request.systemInstruction.parts[0].text }];
  for (const { role, parts } of request.contents) {
    const content = (parts as { text?: string; inlineData?: { mimeType: string; data: string } }[]).map((p) =>
      p.inlineData ? { type: "image_url", image_url: { url: `data:${p.inlineData.mimeType};base64,${p.inlineData.data}` } } : { type: "text", text: p.text }
    );
    // An answer given earlier is only words, and servers of this kind want them as one string.
    messages.push(role === "model" ? { role: "assistant", content: content.map((c) => "text" in c ? c.text : "").join("") } : { role: "user", content });
  }
  return {
    model,
    messages,
    stream: true,
    // What the model thinks counts in here too. How much it thinks is left to each model: they
    // name that setting differently, and some refuse to have it turned off.
    max_tokens: 16384,
  };
}

const event = (text: string, finishReason?: string) =>
  `data: ${JSON.stringify({ candidates: [{ content: { parts: [{ text }] }, ...(finishReason && { finishReason }) }] })}\n\n`;

/** NVIDIA's event stream as Gemini's. What the model thinks is left out. */
export function asGemini(stream: ReadableStream<Uint8Array>): ReadableStream<Uint8Array> {
  let rest = "";
  const read = (line: string, out: TransformStreamDefaultController<string>) => {
    if (!line.startsWith("data:")) return;
    let choice;
    try {
      choice = JSON.parse(line.slice(5)).choices?.[0];
    } catch {
      return; // "[DONE]"
    }
    if (!choice) return;
    const text = typeof choice.delta?.content === "string" ? choice.delta.content : "";
    const end = choice.finish_reason;
    if (text || end) out.enqueue(event(text, end ? (end === "stop" ? "STOP" : end === "length" ? "MAX_TOKENS" : "OTHER") : undefined));
    // A line the app passes over, so that it does not give up while the model thinks.
    else out.enqueue(": thinking\n\n");
  };
  return stream
    .pipeThrough(new TextDecoderStream() as TransformStream<Uint8Array, string>)
    .pipeThrough(
      new TransformStream<string, string>({
        transform(chunk, out) {
          const lines = (rest + chunk).split("\n");
          rest = lines.pop()!;
          for (const line of lines) read(line, out);
        },
        flush(out) {
          read(rest, out);
        },
      }),
    )
    .pipeThrough(new TextEncoderStream());
}
