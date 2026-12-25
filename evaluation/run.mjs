// Asks every question in questions.json and scores the answers with fixed rules.
// Usage: node run.mjs <name for the results> [API address]
//        node run.mjs --check             tests the scoring rules
//        node run.mjs --rescore <name>    scores saved answers again after a rule was corrected
import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';

const [name = 'results', api = 'http://localhost:8080/api'] = process.argv.slice(2);
const here = new URL('.', import.meta.url);
// Settings: EVAL_SET=long asks about the long manual. EVAL_SESSION reuses files that an earlier run uploaded.
const long = process.env.EVAL_SET === 'long';
const session = process.env.EVAL_SESSION ?? crypto.randomUUID();
const questions = JSON.parse(readFileSync(new URL(long ? 'questions-long.json' : 'questions.json', here), 'utf8'));
const documents = long ? { 'bakery-machines.pdf': 'documents/bakery-machines.pdf' } : {
  'sunrise-bikes-handbook.pdf': '../frontend/public/sunrise-bikes-handbook.pdf',
  'hotel-guide.pdf': 'documents/hotel-guide.pdf',
  'garden-scan.pdf': 'documents/garden-scan.pdf',
  'pool-photo.jpg': 'documents/pool-photo.jpg',
};
const NOT_FOUND = /could ?n[o']t find|not (mentioned|specified|provided|contain|include|listed|available|stated)|n[o']t (mention|say|specify|contain|include|list|provide|state)|no (information|mention)/i;
const wait = (seconds) => new Promise((resolve) => setTimeout(resolve, seconds * 1000));

async function call(path, method = 'GET', body) {
  const headers = { 'X-Session-Id': session };
  if (typeof body === 'string') {
    headers['Content-Type'] = 'application/json';
  }
  const response = await fetch(api + path, { method, headers, body });
  if (!response.ok) {
    throw new Error(`${method} ${path}: ${response.status} ${await response.text()}`);
  }
  return response;
}

async function askOnce(message) {
  const started = Date.now();
  const result = { answer: '', steps: [], sources: [], error: '' };
  let text;
  try {
    text = await (await call('/chat', 'POST', JSON.stringify({ message }))).text();
  } catch (error) {
    return { ...result, error: error.message, seconds: 0 };
  }
  for (const block of text.split(/\r?\n\r?\n/)) {
    const event = /^event:(.*)$/m.exec(block)?.[1].trim();
    const data = /^data:(.*)$/m.exec(block)?.[1];
    if (event === 'token') result.answer += JSON.parse(data).text;
    if (event === 'tool') result.steps.push(JSON.parse(data).text);
    if (event === 'sources') result.sources = JSON.parse(data).map((s) => [s.fileName, s.page]);
    if (event === 'error') result.error = JSON.parse(data).message;
  }
  return { ...result, seconds: (Date.now() - started) / 1000 };
}

/** The free limit allows only a few questions a minute, so a refusal means waiting, not failing. */
async function ask(message) {
  for (let attempt = 1; ; attempt++) {
    const result = await askOnce(message);
    if (!result.error || attempt === 6) return { ...result, attempts: attempt };
    await wait(20);
  }
}

export function score(question, { answer, sources, error }) {
  const matches = (rule) => new RegExp(rule, 'i').test(answer);
  const right =
    !error &&
    (question.must ?? []).every(matches) &&
    !(question.mustNot ?? []).some(matches) &&
    (!question.refuse || NOT_FOUND.test(answer));
  // Every expected page must be cited. Citing one more is not counted as a mistake.
  const cited = question.refuse
    ? null
    : question.from.every(([file, page]) => sources.some(([f, p]) => f === file && p === page));
  return { right, cited };
}

async function main() {
  const uploaded = (await (await call('/documents')).json()).map((file) => file.fileName);
  for (const [file, path] of Object.entries(documents)) {
    if (uploaded.includes(file)) continue;
    const form = new FormData();
    form.append('file', new Blob([readFileSync(new URL(path, here))]), file);
    await call('/documents', 'POST', form);
  }
  let files;
  do {
    await wait(2);
    files = await (await call('/documents')).json();
  } while (files.some((file) => file.status === 'PROCESSING'));
  const failed = files.filter((file) => file.status !== 'READY');
  if (failed.length) throw new Error(JSON.stringify(failed));

  const results = [];
  for (const question of questions) {
    await call('/messages', 'DELETE');
    if (question.before) await ask(question.before);
    const result = await ask(question.ask);
    results.push({ ...question, result: { ...result, ...score(question, result) } });
    const { right, cited, seconds, answer, error } = results.at(-1).result;
    console.log(`${question.id} ${right ? 'right' : 'WRONG'}, page ${cited ?? '-'}, ${seconds.toFixed(1)} s: ` +
      (error || answer).replace(/\s+/g, ' ').slice(0, 160));
  }
  report(results);
  mkdirSync(new URL('results', here), { recursive: true });
  save(name, results);
}

function save(file, results) {
  writeFileSync(new URL(`results/${file}.json`, here), JSON.stringify(results, null, 2) + '\n');
}

function report(results) {
  const count = (list, test) => `${list.filter(test).length} of ${list.length}`;
  const answerable = results.filter((r) => !r.refuse);
  const times = results.map((r) => r.result.seconds).sort((a, b) => a - b);
  console.log(`\nRight answers: ${count(results, (r) => r.result.right)}`);
  console.log(`Right page cited: ${count(answerable, (r) => r.result.cited)}`);
  const median = (times[(times.length - 1) >> 1] + times[times.length >> 1]) / 2;
  console.log(`Median time: ${median.toFixed(1)} s`);
}

if (process.argv[2] === '--check') {
  // Proves that the rules accept our own right answers and refuse an empty or invented one.
  for (const question of questions) {
    const sources = question.from ?? [];
    if (!score(question, { answer: question.answer, sources }).right) console.log(`Rule ${question.id} rejects its own answer`);
    if (score(question, { answer: 'It is 777 purple.', sources }).right) console.log(`Rule ${question.id} accepts nonsense`);
  }
  console.log(`${questions.length} rules checked`);
} else if (process.argv[2] === '--rescore') {
  const saved = JSON.parse(readFileSync(new URL(`results/${process.argv[3]}.json`, here), 'utf8'));
  const results = questions.map((question) => {
    const { result } = saved.find((old) => old.id === question.id);
    return { ...question, result: { ...result, ...score(question, result) } };
  });
  report(results);
  save(process.argv[3], results);
} else {
  await main();
}
