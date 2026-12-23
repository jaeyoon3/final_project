import assert from 'node:assert/strict'
import test from 'node:test'
import { parseCompanyEvidence, splitChangeDescription } from '../src/domain/guide/companyEvidence.js'

const previousId = '20260814003699'
const currentId = '20261116001482'
test('common disclosure scopes and patent units keep their headings', () => {
  assert.deepEqual(splitChangeDescription('특허 등록 · 6건 → 7건'), {topic:'특허 등록',section:'',summary:'6건 → 7건'})
  assert.deepEqual(splitChangeDescription('내부통제 · 1. 사업의 개요 · 본문 · 가상증권 · 문구 변경'), {
    topic:'내부통제',section:'1. 사업의 개요 · 본문 · 가상증권',summary:'문구 변경',
  })
  assert.equal(splitChangeDescription('신규사업 · 3. 신규사업 · 본문 · 변경').section, '3. 신규사업 · 본문')
})
const pair = previousId + ' → ' + currentId + ' · '
const samples = [
  ['CHANGED', '서버 SSD PM1763 · 6. 주요계약 및 연구개발활동 · 서버 SSD · 개발 → 양산',
    'ㆍ차세대 인터페이스 PCIe 6.0 기반 서버용 SSD PM1763 개발',
    'ㆍAI 인프라에 최적화된 기업용 SSD PM1763 양산'],
  ['ADDED', '클라우드 AI 에이전트 · 7. 기타 참고사항 · [DS 부문] · (국내외 시장여건 등) · 같은 절에서 클라우드 기반 AI 에이전트의 스토리지 수요를 새로 언급했습니다.',
    '특히 Agentic AI가 확산되며 주요 Hyperscaler 고객사 중심으로 AI향 수요에 기반한 메모리 추가 공급 요청이 지속되었습니다.',
    '또한, NAND 시장에서도 클라우드 기반 Personal AI Agent 서비스 확산에 따른 스토리지 수요 급증과 연계하여 QLC 수요가 대량으로 접수되고 있습니다.'],
  ['CHANGED', '2나노 2세대 모바일 제품 · 7. 기타 참고사항 · [DS 부문] · (영업의 개황 등) · 양산 예정 → 양산 시작',
    '선단 노드는 하반기 예정된 2나노 2세대 모바일 제품 양산 및 4나노 AI/HPC향 제품 양산 본격화 등 견조한 수요를 중심으로 매출 성장이 전망됩니다.',
    '선단 노드는 경쟁사의 공급난 및 가격 인상이 당사의 신규 진입 기회로 작용하고 있으며, 2나노 2세대 모바일 제품 양산 시작 및 4나노 HBM B-die 제품 공급 확대 등 견조한 수요를 중심으로 매출 성장 중입니다.'],
  ['ADDED', 'Galaxy A · A27 5G, A08 · 6. 주요계약 및 연구개발활동 · Galaxy A · 이번 보고서의 같은 절에 ‘A27 5G, A08’ 관련 표현이 추가됐습니다.',
    'ㆍGalaxy A07 5G, A57 5G, A37 5G 출시',
    'ㆍGalaxy A07 5G, A57 5G, A37 5G, A27 5G, A08 출시'],
  ['ADDED', 'OLED 연구개발 실적 · 6. 주요계약 및 연구개발활동 · OLED · 이번 보고서의 같은 절에 ‘폴더블 최초 티타늄 합금 소재 및 초정밀 가공 기술을 적용한 Galaxy Z Fold8 OLED 개발’ 관련 표현이 추가됐습니다.',
    'ㆍPrivacy 기능을 적용한 Galaxy S26 Ultra OLED 개발',
    'ㆍPrivacy 기능을 적용한 Galaxy S26 Ultra OLED 개발ㆍ폴더블 최초 티타늄 합금 소재 및 초정밀 가공 기술을 적용한 Galaxy Z Fold8 OLED 개발'],
]

function serialize([kind, description, previous, current]) {
  return pair + kind + ' · ' + description + '\n이전 발췌: ' + previous + '\n현재 발췌: ' + current
}

test('the full Galaxy model list stays in the topic before the research section', () => {
  assert.deepEqual(splitChangeDescription(samples[3][1]), {
    topic:'Galaxy A · A27 5G, A08',
    section:'6. 주요계약 및 연구개발활동 · Galaxy A',
    summary:'이번 보고서의 같은 절에 ‘A27 5G, A08’ 관련 표현이 추가됐습니다.',
  })
})

test('SSD and DS changes keep the full section path and the transition in the summary', () => {
  assert.deepEqual(splitChangeDescription(samples[0][1]), {
    topic:'서버 SSD PM1763', section:'6. 주요계약 및 연구개발활동 · 서버 SSD', summary:'개발 → 양산',
  })
  assert.deepEqual(splitChangeDescription(samples[2][1]), {
    topic:'2나노 2세대 모바일 제품', section:'7. 기타 참고사항 · [DS 부문] · (영업의 개황 등)', summary:'양산 예정 → 양산 시작',
  })
})

test('spaced middle dots in a topic and summary survive a multi-part research locator', () => {
  const description = '클라우드 · GPUaaS · 6. 주요계약 및 연구개발활동 · 연구 주제 · 클라우드 · 새 표현 NPU · DPU'
  assert.deepEqual(splitChangeDescription(description), {
    topic:'클라우드 · GPUaaS', section:'6. 주요계약 및 연구개발활동 · 연구 주제 · 클라우드', summary:'새 표현 NPU · DPU',
  })
})

test('numeric changes have a summary even without a report section', () => {
  assert.deepEqual(splitChangeDescription('해외 비상장 종속기업 · 273개 → 268개'), {
    topic:'해외 비상장 종속기업', section:'', summary:'273개 → 268개',
  })
})

test('ambiguous legacy descriptions stay intact when no section can be identified', () => {
  const description = '서버 SSD · 차세대 제품 · 개발 → 양산'
  assert.deepEqual(splitChangeDescription(description), {topic:description, section:'', summary:''})
})

test('five changes for the same receipt pair keep every title, subsection, arrow and quote in order', () => {
  const quote = samples.map(serialize).join('\n')
  const expected = samples.map(([kind, description, previous, current]) => ({
    type:'change', previousId, currentId, kind, description, previous, current,
  }))
  assert.deepEqual(parseCompanyEvidence(quote), expected)
  assert.deepEqual(parseCompanyEvidence(quote.replaceAll('\n', '\r\n')), expected)
})

test('the opposite passage of an omission can be the server’s explicit missing-quote message', () => {
  const description = '연구소 · 7. 기타 참고사항 · 같은 절에서 언급이 빠졌습니다.'
  const previous = '분야: 자율주행 · 서버'
  const current = '(해당 절의 인용 없음)'
  const quote = serialize(['REMOVED', description, previous, current])
  assert.deepEqual(parseCompanyEvidence(quote), [{
    type:'change', previousId, currentId, kind:'REMOVED', description, previous, current,
  }])
})

test('untagged count changes and older receipt pairs remain distinct', () => {
  const description = '해외 비상장 종속기업 · 273개 → 268개'
  const older = '20260515001127 → ' + previousId + ' · ' + description
  const lines = [serialize(samples[0]), older, '이전 발췌: 273개', '현재 발췌: 268개']
  const blocks = parseCompanyEvidence(lines.join('\n'))
  assert.equal(blocks.length, 2)
  assert.deepEqual(blocks[1], {
    type:'change', previousId:'20260515001127', currentId:previousId,
    kind:'NUMBER', description, previous:'273개', current:'268개',
  })
})

test('plain summaries and interrupted changes are kept without consuming the next valid card', () => {
  const intro = '[보고서 발췌] 20261116001482 · 연구개발'
  const partial = pair + 'ADDED · 신규 사업\n이전 발췌: 기존 사업'
  const body = [intro, serialize(samples[0]), partial, serialize(samples[1]), '검토할 사항'].join('\n')
  const blocks = parseCompanyEvidence(body)
  assert.deepEqual(blocks.map(b => b.type), ['text', 'change', 'text', 'change', 'text'])
  assert.deepEqual(blocks.filter(b => b.type === 'text').map(b => b.text), [intro, partial, '검토할 사항'])
})

test('one source article groups receipt titles and report passages without splitting quoted punctuation', () => {
  const lines = [
    '[공시 접수] 20261116001482 · 2026-11-16 · 분기보고서 · 정정',
    '[공시 접수] 20260814003699 · 2026-08-14 · 반기보고서',
    '[보고서 발췌] 20261116001482 · AI · 6. 주요계약 및 연구개발활동 · 연구 주제 · AI · 연구 · 개발 → 양산',
    '[보고서 발췌] 20261116001482 · 클라우드 · 7. 기타 참고사항 · [DS 부문] · (영업의 개황 등) · 수요가 늘었습니다.',
    serialize(samples[0]),
  ]
  const [sources, change] = parseCompanyEvidence(lines.join('\r\n'))
  assert.equal(sources.type, 'sources')
  assert.deepEqual(sources.filings, [
    { id:currentId, date:'2026-11-16', title:'분기보고서 · 정정' },
    { id:previousId, date:'2026-08-14', title:'반기보고서' },
  ])
  assert.deepEqual(sources.excerpts, [
    { id:currentId, topic:'AI', section:'6. 주요계약 및 연구개발활동 · 연구 주제 · AI', text:'연구 · 개발 → 양산' },
    { id:currentId, topic:'클라우드', section:'7. 기타 참고사항 · [DS 부문] · (영업의 개황 등)', text:'수요가 늘었습니다.' },
  ])
  assert.equal(change.kind, 'CHANGED')
})

test('a single filing, a standalone excerpt and legacy text work without a change pair', () => {
  const raw = '[공시 접수] 2026 · 2026-11-16 · 잘린 번호'
  const [a,b,c] = parseCompanyEvidence([
    '[공시 접수] 20261116001482 · 2026-11-16 · 분기보고서',
    raw,
    '[보고서 발췌] 20261116001482 · 연구 · 1. 사업의 개요 · 본문 · 연구 · 개발',
    '[보고서 발췌] 20261116001482 · 기술 · 경로 · 미상 · 발췌문',
  ].join('\n'))
  assert.equal(a.filings.length,1)
  assert.deepEqual(a.excerpts,[])
  assert.deepEqual(b,{ type:'text', text:raw })
  assert.deepEqual(c.filings,[])
  assert.equal(c.excerpts[0].text,'연구 · 개발')
  assert.equal(c.excerpts[1].text,'경로 · 미상 · 발췌문')
})

test('unsupported or incomplete records render verbatim without guessing the change type', () => {
  const full = serialize(samples[0])
  for (const text of [
    '공시 비교가 없는 구버전의 기업 인용문',
    full.replace(previousId, '20260814'),
    full.replace(previousId, currentId),
    full.replace('CHANGED', 'UNKNOWN'),
    full.replace('이전 발췌:', '현재 발췌:'),
    full.split('\n현재 발췌')[0],
    full.replace(samples[0][3], ''),
  ]) assert.deepEqual(parseCompanyEvidence(text), [{ type:'text', text }])
  for (const quote of [null, undefined, '', '  ']) assert.deepEqual(parseCompanyEvidence(quote), [])
})
