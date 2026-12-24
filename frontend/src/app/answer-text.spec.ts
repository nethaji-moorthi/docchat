import { TestBed } from '@angular/core/testing';

import { toBlocks } from './answer-blocks';
import { AnswerText } from './answer-text';
import { Source } from './api';

const SOURCE: Source = {
  number: 1,
  documentId: 'd',
  fileName: 'handbook.pdf',
  page: 3,
  text: 'Within 14 days',
};

async function show(text: string, sources = [SOURCE]) {
  const fixture = TestBed.createComponent(AnswerText);
  fixture.componentRef.setInput('text', text);
  fixture.componentRef.setInput('sources', sources);
  await fixture.whenStable();
  return { fixture, page: fixture.nativeElement as HTMLElement };
}

describe('AnswerText', () => {
  it('shows HTML in an answer as plain text', async () => {
    const attack = '<img src=x onerror="alert(1)"> **<script>alert(2)</script>**';
    const { page } = await show(attack);
    expect(page.querySelector('img, script')).toBeNull();
    expect(page.textContent).toContain('<img src=x onerror="alert(1)">');
    expect(page.querySelector('strong')?.textContent).toBe('<script>alert(2)</script>');
  });

  it('makes a link only for a number that has a source', async () => {
    const { fixture, page } = await show('Paid in 14 days [1, 2].');
    const opened: Source[] = [];
    fixture.componentInstance.opened.subscribe((source) => opened.push(source));
    const links = page.querySelectorAll<HTMLButtonElement>('button.link');
    expect(links.length).toBe(1);
    expect(links[0].getAttribute('aria-label')).toBe('Source 1: handbook.pdf, page 3');
    // Exact, so that formatting the template cannot add spaces to answers
    expect(page.querySelector('p')?.textContent).toBe('Paid in 14 days [1][2].');
    links[0].click();
    expect(opened).toEqual([SOURCE]);
  });

  it('numbers the links 1, 2, 3 in reading order, whatever numbers the model cited', async () => {
    const { page } = await show('A [4]. B [1]. C [4, 3].', [
      { ...SOURCE, number: 4, page: 7 },
      { ...SOURCE, number: 1, page: 2 },
      { ...SOURCE, number: 3, page: 5 },
    ]);
    expect(page.querySelector('p')?.textContent).toBe('A [1]. B [2]. C [1][3].');
    expect(page.querySelectorAll('button')[1].getAttribute('aria-label')).toContain(
      'Source 2: handbook.pdf, page 2',
    );
  });

  it('keeps the number but not the link once a document is deleted', async () => {
    const { page } = await show('A [1].', [{ ...SOURCE, text: null }]);
    expect(page.querySelector('button')).toBeNull();
    expect(page.querySelector('p')?.textContent).toBe('A [1].');
  });

  it('adds no spaces around bold text', async () => {
    const { page } = await show('A(**b**)c');
    expect(page.querySelector('p')?.textContent).toBe('A(b)c');
  });

  it('reads headings, paragraphs and nested lists', () => {
    const blocks = toBlocks(
      '# Title\nFirst line\nsecond line\n\n*   **Refunds**\n    *   14 days\n2. Next',
    );
    expect(blocks.map((block) => block.kind)).toEqual(['heading', 'paragraph', 'list']);
    expect(blocks[1]).toEqual({
      kind: 'paragraph',
      parts: [{ kind: 'text', text: 'First line\nsecond line' }],
    });
    expect(blocks[2]).toMatchObject({
      items: [
        { marker: '•', level: 0, parts: [{ kind: 'bold', text: 'Refunds' }] },
        { marker: '•', level: 1 },
        { marker: '2.', level: 0 },
      ],
    });
  });
});
