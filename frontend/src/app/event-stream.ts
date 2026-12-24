export interface StreamEvent {
  name: string;
  data: string;
}

/**
 * Reads server-sent events from a fetch response. Network packets do not match events: one may hold
 * several events, half of one, or half of a character, so unfinished parts wait for the next packet.
 */
export async function* readEvents(body: ReadableStream<Uint8Array>): AsyncGenerator<StreamEvent> {
  const reader = body.getReader();
  const decoder = new TextDecoder();
  let pending = '';
  try {
    while (true) {
      const { done, value } = await reader.read();
      if (done) {
        return;
      }
      pending += decoder.decode(value, { stream: true });
      let gap: RegExpExecArray | null;
      while ((gap = /\r?\n\r?\n/.exec(pending))) {
        const event = parseEvent(pending.slice(0, gap.index));
        pending = pending.slice(gap.index + gap[0].length);
        if (event) {
          yield event;
        }
      }
    }
  } finally {
    // Also runs when the caller stops early, which tells the server to stop too.
    await reader.cancel().catch(() => undefined);
  }
}

function parseEvent(text: string): StreamEvent | null {
  let name = 'message';
  const data: string[] = [];
  for (const line of text.split(/\r?\n/)) {
    if (line.startsWith('event:')) {
      name = line.slice(6).trim();
    } else if (line.startsWith('data:')) {
      data.push(line.slice(5).replace(/^ /, ''));
    }
  }
  return data.length ? { name, data: data.join('\n') } : null;
}
