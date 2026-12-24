import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, input, output } from '@angular/core';

import { toBlocks } from './answer-blocks';
import { Source } from './api';

/**
 * Shows an answer with its citations as links. The model cites passages in search order, such as [4] then [1],
 * so the links are numbered again as 1, 2, 3 in the order they are read. The server sends sources in that order.
 */
@Component({
  selector: 'app-answer-text',
  imports: [NgTemplateOutlet],
  templateUrl: './answer-text.html',
  styleUrl: './answer-text.css',
})
export class AnswerText {
  readonly text = input.required<string>();
  readonly sources = input<Source[]>([]);
  readonly opened = output<Source>();

  protected readonly placeOf = placeOf;
  protected readonly blocks = computed(() => toBlocks(this.text()));

  private readonly links = computed(
    () =>
      new Map(this.sources().map((source, index) => [source.number, { source, label: index + 1 }])),
  );

  /** Undefined for a number without a source, which stays plain text. */
  protected linkFor(number: number) {
    return this.links().get(number);
  }
}

export function placeOf(source: Source): string {
  return source.page ? `${source.fileName}, page ${source.page}` : source.fileName;
}
