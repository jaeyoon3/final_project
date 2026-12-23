// GuideDisclosureEvidence.appendPair emits one heading and two labelled excerpts.
// Only split the receipt pair and the tag. Topics and descriptions can contain both · and →.
const pair = /^(\d{14})\s*→\s*(\d{14})\s*·\s*(.+)$/
const tagged = /^(ADDED|CHANGED|REMOVED|NUMBER)\s*·\s*(.+)$/
const countChange = /^[^·]+·\s*\d+\s*(?:개|곳|건)\s*→\s*\d+\s*(?:개|곳|건)$/

function hasSubsection(label, value) {
  return label === '연구 주제' || label === '연구 활동' ||
    (/^\[.+\]$/.test(label) && /^\(.+\)$/.test(value))
}

// Use the headings emitted by DartReportXml, not the first or last middle dot.
// Both the subject and the change summary may contain their own separators.
export function splitChangeDescription(description) {
  const fallback = { topic:description, section:'', summary:'' }
  if (countChange.test(description)) {
    const [topic, summary] = description.split(/\s*·\s*/)
    return { topic, section:'', summary }
  }
  const fields = description.split(' · ')
  const start = fields.findIndex((field,i) => i > 0 &&
    (['본문','항목'].includes(fields[i+1]) ||
    /(?:연구개발활동|연구개발실적|기타참고사항|사업의?개요)$/.test(field.replaceAll(' ',''))))
  if (start < 1) return fallback
  const scoped = fields[start+1] === '항목' || (fields[start+1] === '본문' && fields.length === start + 4)
  const end = start + (scoped || hasSubsection(fields[start+1], fields[start+2]) ? 3 : 2)
  if (end >= fields.length) return fallback
  return {
    topic:fields.slice(0,start).join(' · '),
    section:fields.slice(start,end).join(' · '),
    summary:fields.slice(end).join(' · '),
  }
}

// GuideDisclosureEvidence.resolve emits receipt rows followed by report excerpts.
const filing = /^\[공시 접수\]\s*(\d{14})\s*·\s*(\d{4}-\d{2}-\d{2})\s*·\s*(.+)$/
const excerpt = /^\[보고서 발췌\]\s*(\d{14})\s*·\s*(.+?)\s+·\s+(.+)$/

function readSource(line) {
  const receipt = line.match(filing)
  if (receipt) {
    const [, id, date, title] = receipt
    return { type:'filings', entry:{ id, date, title } }
  }
  const match = line.match(excerpt)
  if (!match) return
  const [, id, topic, body] = match
  // Split only known DartReportXml locators. An excerpt can itself contain " · ".
  const fields = body.split(' · ')
  let end = 0
  if (fields[1] === '본문') end = 2
  else if (hasSubsection(fields[1], fields[2])) end = 3
  else if (fields.length === 2) end = 1
  if (fields.length <= end) end = 0
  return { type:'excerpts', entry:{
    id, topic, section:fields.slice(0,end).join(' · '), text:fields.slice(end).join(' · '),
  } }
}

function readChange(lines, index) {
  const header = lines[index].trim().match(pair)
  if (!header || header[1] === header[2]) return
  const [, previousId, currentId, detail] = header
  const change = detail.match(tagged)
  // The server emits count changes without a tag. Unknown formats stay as plain text.
  if (!change && !countChange.test(detail)) return
  const previous = lines[index + 1].trim().match(/^이전 발췌\s*:\s*(.+)$/)?.[1]
  const current = lines[index + 2].trim().match(/^현재 발췌\s*:\s*(.+)$/)?.[1]
  if (!previous || !current) return
  return {
    type: 'change', previousId, currentId,
    kind: change?.[1] ?? 'NUMBER', description: change?.[2] ?? detail,
    previous, current,
  }
}

export function parseCompanyEvidence(quote) {
  if (typeof quote !== 'string' || !quote.trim()) return []
  const lines = quote.split(/\r\n?|\n/)
  const blocks = []
  let start = 0
  function appendText(end) {
    const text = lines.slice(start, end).join('\n')
    if (text.trim()) blocks.push({ type:'text', text })
  }
  for (let i = 0; i < lines.length; i++) {
    const source = readSource(lines[i].trim())
    if (source) {
      appendText(i)
      let group = blocks.at(-1)
      if (group?.type !== 'sources' || (source.type === 'filings' && group.excerpts.length)) {
        group = { type:'sources', filings:[], excerpts:[] }
        blocks.push(group)
      }
      group[source.type].push(source.entry)
      start = i + 1
      continue
    }
    if (i + 2 >= lines.length) continue
    const change = readChange(lines, i)
    if (!change) continue
    appendText(i)
    blocks.push(change)
    i += 2
    start = i + 1
  }
  appendText(lines.length)
  return blocks
}
