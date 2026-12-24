// Turns hotel-guide.txt into a PDF with one section per page.
import { readFileSync, writeFileSync } from 'node:fs';
import { toPdf } from './pdf.mjs';

const here = new URL('.', import.meta.url);
const pages = readFileSync(new URL('hotel-guide.txt', here), 'utf8').replaceAll('\r', '').trim().split('\n#\n');
writeFileSync(new URL('documents/hotel-guide.pdf', here), toPdf(pages), 'latin1');
console.log(`${pages.length} pages`);
