// Writes a long, deliberately repetitive manual: 20 similar machines, one per page, and the questions about it.
// Only the top of each page names the machine, so a chunk from further down does not say which one it describes.
import { writeFileSync } from 'node:fs';
import { toPdf } from './pdf.mjs';

const here = new URL('.', import.meta.url);
const kinds = ['Dough mixer', 'Deck oven', 'Bread slicer', 'Proving cabinet', 'Dish washer'];
const models = ['Alba', 'Boreal', 'Cirrus', 'Delta'];
const machines = kinds.flatMap((kind) => models.map((model) => `${kind} ${model}`));
const facts = machines.map((name, i) => ({
  name,
  page: i + 1,
  weight: 60 + ((i * 37) % 83),
  rinse: 5 + ((i * 7) % 23),
  oil: 110 + i * 15,
  jam: `E${21 + ((i * 11) % 60)}`,
  heat: `H${21 + ((i * 17) % 60)}`,
  belt: `BX-${3000 + ((i * 389) % 997)}`,
  warranty: 13 + ((i * 9) % 41),
  extension: 6100 + ((i * 53) % 97),
}));

function wrap(text, width = 100) {
  const lines = [''];
  for (const word of text.split(' ')) {
    if (lines.at(-1).length + word.length > width) lines.push('');
    lines[lines.length - 1] += (lines.at(-1) && ' ') + word;
  }
  return lines.join('\n');
}

const page = (m) =>
  [
    `${m.name}: operating instructions`,
    `The ${m.name} is made by Northgate Bakery Machines, a made-up company. It weighs ${m.weight} kilograms, so two ` +
      'people are needed to move it. Place it on a level floor and leave a hand of space on every side for air. ' +
      'Connect it to its own socket. Never use an extension lead, and keep the cable away from water and hot surfaces.',
    'Before the first use, remove all packing material and wipe the inside with a damp cloth. Let it run empty for a ' +
      'short time. A slight smell is normal and disappears by itself. Only people who have read these pages may use ' +
      'the machine. Tie back long hair, take off rings and keep sleeves close to the arm.',
    'Press the green button to start and the red button to stop. The machine stops by itself when the cover is ' +
      'opened. Do not reach inside until every part has come to rest. Do not fill it above the line marked on the ' +
      'inside, because too much weight wears out the motor.',
    'Daily routine. Check that nothing was left inside by the shift before you. Listen to the first minute of work: a ' +
      'steady hum is fine, while knocking or grinding is not. Keep the floor around the machine dry and free of flour. ' +
      'Write the start time in the log beside the machine, and note anything unusual. Never leave it running alone.',
    'Safety. The guard must always be in place. Do not wear gloves near turning parts, because they can be pulled in. ' +
      'Children and visitors stay behind the yellow line. If somebody is hurt, press the red button first, then get ' +
      'help. Only trained staff may open the side panel, and only after the plug has been pulled.',
    `Cleaning. Switch the machine off and pull the plug. Take out the loose parts and leave them in warm water for ` +
      `${m.rinse} minutes. Do not use steel wool or bleach. Dry everything well before putting it back, and leave the ` +
      'cover open overnight so that no damp stays inside.',
    `Upkeep. The bearings need a few drops of food-safe oil after every ${m.oil} hours of use. Look at the cable and ` +
      'the seals once a month. Have an electrician test the machine once a year and keep the report.',
    `Faults. Code ${m.jam} means that something is blocking the moving parts: switch off, pull the plug and clear it ` +
      `by hand. Code ${m.heat} means that the motor is too hot: let it cool down for half an hour. If a code comes ` +
      'back three times in one day, stop using the machine and call us.',
    `Spare parts. The drive belt has the order number ${m.belt}. Use original parts only, because others may slip. ` +
      'Belts are sent by post. A worn belt squeaks when the machine starts.',
    `Guarantee and help. This machine is covered for ${m.warranty} months from the day of delivery. Damage from ` +
      `water, falls or missing upkeep is not covered. For help, call Northgate and ask for extension ${m.extension}. ` +
      'Have the serial number ready, which is on the plate at the back. Old machines can be returned for recycling.',
  ]
    .map((paragraph) => wrap(paragraph))
    .join('\n');

const manual = 'bakery-machines.pdf';
writeFileSync(new URL(`documents/${manual}`, here), toPdf(facts.map(page), 9), 'latin1');

const f = (name) => facts.find((m) => m.name === name);
const exact = (value) => `\\b${value}\\b`;
const questions = [];
function add(kind, ask, answer, must, ...sources) {
  questions.push({ id: questions.length + 1, kind, ask, answer, must, from: sources.map((m) => [manual, m.page]) });
}
let m = f('Dough mixer Cirrus');
add('named at the top', 'How heavy is the Cirrus dough mixer?', `${m.weight} kilograms`, [exact(m.weight)], m);
m = f('Bread slicer Boreal');
add('further down', 'How long do I soak the parts of the Boreal bread slicer?', `${m.rinse} minutes`, [exact(m.rinse)], m);
m = f('Deck oven Delta');
add('further down', 'How often must I lubricate the Delta deck oven?', `Every ${m.oil} hours of use`, [exact(m.oil)], m);
m = f('Proving cabinet Alba');
add('further down', 'Which belt do I order for the Alba proving cabinet?', m.belt, [m.belt], m);
m = f('Dish washer Cirrus');
add('further down', 'How long is the guarantee on the Cirrus dish washer?', `${m.warranty} months`, [exact(m.warranty)], m);
m = f('Dough mixer Delta');
add('further down', 'Who do I call about a broken Delta dough mixer?', `Extension ${m.extension}`, [exact(m.extension)], m);
m = f('Bread slicer Alba');
add('further down', 'Which code does the Alba bread slicer show when it overheats?', m.heat, [exact(m.heat)], m);
m = f('Deck oven Boreal');
add('find the machine', `Which machine uses the drive belt ${m.belt}?`, m.name, ['deck oven', 'boreal'], m);
m = f('Proving cabinet Cirrus');
add('find the machine', `Which machine has the help extension ${m.extension}?`, m.name, ['proving cabinet', 'cirrus'], m);
m = f('Dish washer Boreal');
add('find the machine', `Which machine shows the code ${m.jam} when something is stuck?`, m.name, ['dish ?washer', 'boreal'], m);
let [a, b] = [f('Deck oven Alba'), f('Deck oven Cirrus')];
add('two machines', 'Which deck oven has the longer guarantee, Alba or Cirrus, and how long is each?',
  `${a.warranty > b.warranty ? 'Alba' : 'Cirrus'}: Alba ${a.warranty} months, Cirrus ${b.warranty} months`,
  [exact(a.warranty), exact(b.warranty)], a, b);
[a, b] = [f('Dish washer Alba'), f('Bread slicer Delta')];
add('two machines', 'How many kilograms do the Alba dish washer and the Delta bread slicer weigh together?',
  `${a.weight + b.weight} kilograms`, [exact(a.weight + b.weight)], a, b);
for (const ask of ['What does the Alba deck oven cost?', 'How long is the guarantee on the Everest dough mixer?']) {
  questions.push({ id: questions.length + 1, kind: 'not in the document', ask, answer: 'The document does not say', refuse: true });
}
writeFileSync(new URL('questions-long.json', here), JSON.stringify(questions, null, 2) + '\n');

for (const key of ['jam', 'heat', 'belt', 'extension', 'weight', 'warranty', 'oil']) {
  const values = new Set(facts.map((x) => x[key]));
  console.log(`${key}: ${values.size} different values for ${facts.length} machines`);
}
for (const q of questions) console.log(`${q.id}. ${q.ask} -> ${q.answer} (${q.from?.map((s) => s[1]).join(', ') ?? '-'})`);
console.log(`characters on page 1: ${page(facts[0]).length}, lines: ${page(facts[0]).split('\n').length}`);
