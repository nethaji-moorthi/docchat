export type Part = { kind: 'text' | 'bold'; text: string } | { kind: 'citation'; number: number };

export interface Item {
  marker: string;
  level: number;
  parts: Part[];
}

export type Block =
  { kind: 'paragraph' | 'heading'; parts: Part[] } | { kind: 'list'; items: Item[] };

const INLINE = /\*\*(.+?)\*\*|\[(\d{1,3}(?:\s*,\s*\d{1,3})*)\]/g;
const LIST_ITEM = /^(\s*)(?:[*+-]|(\d{1,3}[.)]))\s+(.*)$/;

/**
 * Turns the small part of Markdown that models use into data for the template. Nothing becomes HTML,
 * so markup in an answer is shown as plain text.
 */
export function toBlocks(text: string): Block[] {
  const blocks: Block[] = [];
  let paragraph: string[] = [];
  const endParagraph = () => {
    if (paragraph.length) {
      blocks.push({ kind: 'paragraph', parts: toParts(paragraph.join('\n')) });
      paragraph = [];
    }
  };
  for (const line of text.split(/\r?\n/)) {
    const heading = /^#{1,6}\s+(.*)$/.exec(line);
    const item = LIST_ITEM.exec(line);
    if (item) {
      endParagraph();
      const last = blocks.at(-1);
      const list = last?.kind === 'list' ? last : { kind: 'list' as const, items: [] as Item[] };
      if (list !== last) {
        blocks.push(list);
      }
      list.items.push({
        marker: item[2] ?? '•',
        level: Math.min(3, Math.ceil(item[1].replace(/\t/g, '    ').length / 4)),
        parts: toParts(item[3]),
      });
    } else if (heading) {
      endParagraph();
      blocks.push({ kind: 'heading', parts: toParts(heading[1]) });
    } else if (line.trim()) {
      paragraph.push(line);
    } else {
      endParagraph();
    }
  }
  endParagraph();
  return blocks;
}

function toParts(text: string): Part[] {
  const parts: Part[] = [];
  let from = 0;
  const addText = (end: number) => {
    if (end > from) {
      parts.push({ kind: 'text', text: text.slice(from, end) });
    }
  };
  for (const match of text.matchAll(INLINE)) {
    addText(match.index);
    if (match[1] !== undefined) {
      parts.push({ kind: 'bold', text: match[1] });
    } else {
      match[2].split(',').forEach((n) => parts.push({ kind: 'citation', number: Number(n) }));
    }
    from = match.index + match[0].length;
  }
  addText(text.length);
  return parts;
}
