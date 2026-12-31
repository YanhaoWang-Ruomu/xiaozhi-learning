import assert from 'node:assert/strict'
import { createHash } from 'node:crypto'
import { readFileSync, writeFileSync } from 'node:fs'
import { createIndex } from '../src/search.js'

const read = path => readFileSync(new URL('../../' + path, import.meta.url), 'utf8')
const sha256 = value => createHash('sha256').update(value).digest('hex')
const base = 'backend/src/main/resources/knowledge/'
const names = read(base + 'catalog.txt').split(/\r?\n/).map(s => s.trim()).filter(s => s && !s.startsWith('#'))
assert.equal(new Set(names).size, names.length, 'Repeated knowledge file')
const files = Object.fromEntries(names.map(name => [name, read(base + name)]))
const { articles, answer, search } = createIndex(files)
const dataset = 'evals/retrieval-v2-enterprise.jsonl'
const cases = read(dataset).trim().split(/\r?\n/).map(line => JSON.parse(line))
assert.equal(cases.length, 40)
assert.equal(new Set(cases.map(c => c.id)).size, cases.length)
assert.equal(new Set(articles.map(a => a.id)).size, articles.length)

const normalize = text => text.replace(/\s+/g, '')
const cites = (e, s) => e.source === s.source && normalize(s.text).includes(normalize(e.quote))
for (const a of articles) {
  assert.ok(files[a.source.substring('knowledge/'.length)].includes(a.body))
  assert.ok(!a.body.includes('来源：'))
  if (a.product !== 'SUPPORT') assert.match(a.url, /^https:\/\/(?:docs\.oracle\.com|dev\.mysql\.com)\//)
  // The knowledge desk's "ask" action sends the title, including any diagnostic number.
  assert.equal(answer(a.title).sources[0]?.index, a.index, a.title)
}
assert.equal(createIndex({ 'sample.txt': '文档\n正文\n来源：https://docs.oracle.com.example.org/' }).articles[0].url, '')
assert.equal(search('ＯＲＡ ‑ １２５４１')[0]?.title.includes('ORA-12541'), true)
assert.equal(search('cloud login')[0]?.source, 'knowledge/oci-access.md')
assert.equal(search('ORA-125').length, 2)
assert.equal(answer('ORA-125').sources.length, 0)
assert.equal(answer('12541 和 12514 如何区分').sources.length, 2)
assert.equal(answer('如何提交工单？天气如何？').sources.length, 0)
assert.equal(answer('ORA-12154 和 ORA-99999').sources.length, 0)
assert.equal(answer('MySQL error 9999').sources.length, 0)
assert.equal(answer('check my latest bill').sources.length, 0)
assert.match(answer('生产系统中断，预约顾问').reply, /立即联系/)

const covered = new Set()
const trials = cases.map(({ id, query, evidence }) => {
  const hits = search(query).slice(0, 3)
  const { sources, reply } = answer(query)
  assert.ok(reply.trim() && sources.length <= 2, id)
  for (const source of sources) {
    const a = articles[source.index]
    assert.equal(source.source, a.source)
    assert.equal(source.text, a.title + '\n' + a.body)
    assert.ok(reply.includes(source.text), 'Reply must include the actual excerpt for ' + id)
  }
  const ranks = evidence.map(e => {
    assert.ok(e.quote.trim().length >= 6)
    const matches = articles.filter(a => cites(e, { source: a.source, text: a.body }))
    assert.ok(matches.length, 'Missing reference: ' + id)
    for (const a of matches) covered.add(a.index)
    return hits.findIndex(a => cites(e, { source: a.source, text: a.body })) + 1
  })
  const supported = evidence.filter(e => sources.some(s => cites(e, s))).length
  return {
    id, top3: hits.map(a => a.id), evidenceRanksAt3: ranks,
    expectedQuotes: evidence.length, returnedQuotes: supported,
    citations: sources.map(s => articles[s.index].id),
    passed: evidence.length > 0
      ? supported === evidence.length && ranks.every(rank => rank > 0)
        && sources.every(s => evidence.some(e => cites(e, s)))
      : !sources.length,
  }
})

const positives = trials.filter(r => r.expectedQuotes)
const negatives = trials.filter(r => !r.expectedQuotes)
const sum = key => positives.reduce((total, r) => total + r[key], 0)
const report = {
  mode: 'LOCAL_EXTRACTIVE_SEARCH',
  scope: 'Fixed authored regression cases used during development. No independent hold-out, live account, model or vector service. Measures local retrieval and excerpt selection only.',
  dataset, datasetSha256: sha256(read(dataset)),
  guidesSha256: sha256(JSON.stringify(files)),
  engineSha256: sha256(read('frontend/src/search.js')),
  documents: names.length, articles: articles.length, articlesWithReferenceEvidence: covered.size,
  positiveCases: positives.length, negativeCases: negatives.length,
  evidenceAt3: positives.reduce((n, r) => n + r.evidenceRanksAt3.filter(Boolean).length, 0),
  expectedQuotes: sum('expectedQuotes'), returnedQuotes: sum('returnedQuotes'),
  negativeFalseAccepts: negatives.filter(r => r.citations.length).length,
  passed: trials.filter(r => r.passed).length, cases: trials.length, trials,
}

if (process.argv[2]) writeFileSync(process.argv[2], JSON.stringify(report, null, 2) + '\n')
console.log('Local knowledge regression: %d/%d cases, %d/%d reference quotes cited, %d/%d negative false accepts.',
  report.passed, report.cases, report.returnedQuotes, report.expectedQuotes, report.negativeFalseAccepts, negatives.length)
assert.equal(covered.size, articles.length, 'Every article should have reference evidence')
assert.equal(positives.length, 34)
assert.equal(negatives.length, 6)
assert.deepEqual(trials.filter(r => !r.passed), [], 'Incorrect, irrelevant or missing evidence')
