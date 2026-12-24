import { StreamEvent, readEvents } from './event-stream';

const STREAM =
  'event:token\ndata:{"text":"Café ☕"}\n\nevent:token\r\ndata: line 1\r\ndata: line 2\r\n\r\nevent:done\ndata:{}\n\n';

function packets(bytes: Uint8Array, size: number, onCancel = () => {}): ReadableStream<Uint8Array> {
  let from = 0;
  return new ReadableStream({
    pull(controller) {
      if (from >= bytes.length) {
        controller.close();
      } else {
        controller.enqueue(bytes.slice(from, (from += size)));
      }
    },
    cancel: onCancel,
  });
}

describe('readEvents', () => {
  // One byte at a time splits events, line endings and the letter é.
  for (const size of [1, 7, 10_000]) {
    it(`reads the same events from packets of ${size} bytes`, async () => {
      const events: StreamEvent[] = [];
      for await (const event of readEvents(packets(new TextEncoder().encode(STREAM), size))) {
        events.push(event);
      }
      expect(events).toEqual([
        { name: 'token', data: '{"text":"Café ☕"}' },
        { name: 'token', data: 'line 1\nline 2' },
        { name: 'done', data: '{}' },
      ]);
    });
  }

  it('closes the connection when the reader stops early', async () => {
    const cancelled = vi.fn();
    for await (const _ of readEvents(packets(new TextEncoder().encode(STREAM), 5, cancelled))) {
      break;
    }
    expect(cancelled).toHaveBeenCalled();
  });
});
