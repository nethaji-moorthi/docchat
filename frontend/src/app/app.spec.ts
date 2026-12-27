import { TestBed } from '@angular/core/testing';

import { Api } from './api';
import { App } from './app';

describe('App', () => {
  const api = { status: vi.fn(), documents: vi.fn(), messages: vi.fn() };

  beforeEach(() => {
    vi.resetAllMocks();
    api.documents.mockResolvedValue([]);
    api.messages.mockResolvedValue([]);
    TestBed.configureTestingModule({ providers: [{ provide: Api, useValue: api }] });
  });

  async function show(status: 'up' | 'elsewhere'): Promise<HTMLElement> {
    api.status.mockResolvedValue(status);
    const fixture = TestBed.createComponent(App);
    await fixture.whenStable();
    return fixture.nativeElement;
  }

  it('opens where DocChat is offered', async () => {
    const page = await show('up');
    expect(page.querySelector('main')).not.toBeNull();
    expect(page.textContent).toContain('For adults (18+) and professional use only.');
  });

  it('explains why it cannot be used elsewhere, and loads nothing', async () => {
    const page = await show('elsewhere');
    expect(page.querySelector('[role=status]')?.textContent).toContain(
      'not offered in your region',
    );
    expect(page.querySelector('main')).toBeNull();
    const links = [...page.querySelectorAll('[role=status] a')].map((a) => a.getAttribute('href'));
    expect(links).toEqual(['docchat-demo.mp4', 'https://github.com/nethaji-moorthi/docchat']);
    expect(page.textContent).toContain('For adults (18+) and professional use only.');
    expect(api.documents).not.toHaveBeenCalled();
  });
});
