// Document text is evidence for the candidate, never evidence of a company's hiring plans.
const serverRole = /백엔드|서버|인프라|클라우드|플랫폼|back[ -]?end|devops|\b(?:server|SRE|cloud|platform)\b/i
const angles = [
  {
    tag:'SSD', role:/백엔드|서버|인프라|데이터|스토리지|펌웨어|플랫폼|back[ -]?end|devops|\b(?:SRE|DBA|SSD|storage|data)\b/i,
    words:'스토리지 SSD 인덱스 커서 페이지네이션 p95 쿼리 IOPS 지연시간 디스크',
    idea:'저장장치 성능과 사용자가 느끼는 응답 시간은 다릅니다. 데이터를 읽는 과정에서 어디가 느렸고 어떻게 확인했는지 보여 주세요.',
    question:'SSD 속도가 빨라져도 API 응답이 느리다면 DB 쿼리와 애플리케이션 중 어디부터 측정할 건가요?',
  },
  {
    tag:'AI 에이전트', role:/백엔드|서버|클라우드|플랫폼|인프라|데이터|머신러닝|인공지능|back[ -]?end|devops|\b(?:SRE|LLM|AI|ML|cloud|data)\b/i,
    words:'클라우드 AI 에이전트 캐시 트래픽 분산 비용 지연 재시도 대기열 AWS Redis',
    idea:'요청이 몰릴 때 저장량과 응답 시간이 어떻게 달라지는지 생각해 보세요. 캐시나 재시도를 설계했다면 비용과 응답 속도 사이에서 고른 기준이 좋은 소재입니다.',
    question:'같은 요청이 반복될 때 다시 계산할 정보와 캐시에 보관할 정보를 어떤 기준으로 나누겠어요?',
  },
  {
    tag:'공정', role:/공정|반도체|생산|수율|제조|품질|파운드리|소자|회로|공급망|foundry|semiconductor/i,
    words:'수율 공정 반도체 생산 품질 양산 불량 공정조건 센서 검증',
    idea:'양산이 시작되면 같은 품질을 반복해서 유지할 수 있는지가 중요합니다. 시험 조건을 통제하고 이상 원인을 좁혀 본 경험을 찾아보세요.',
    question:'양산 전후의 품질을 비교할 때 어떤 조건과 표본 크기를 맞춰야 하나요?',
  },
  {
    tag:'GPUaaS', role:serverRole,
    words:'GPUaaS GPU NPU DPU XPU 가속기 자원 할당 대기열 멱등 중복 재시도 타임아웃 상태 API 지연 응답시간 p95 latency',
    idea:'여러 가속기를 한 플랫폼에서 제공한다는 대목을 보세요. 백엔드 입장에서는 자원 할당이 끝난 뒤 응답만 유실된 경우와 할당 자체가 실패한 경우를 구별하는 일이 중요합니다.',
    question:'가속기 할당 API가 시간 초과로 같은 요청을 다시 받았습니다. 서버는 무엇을 조회해 중복 할당을 막고 어떤 상태를 돌려줘야 할까요?',
  },
  {
    tag:'플랫폼', role:serverRole,
    matches:item=>item.kind==='ADDED' && item.tags.includes('AI') && item.tags.includes('백엔드'),
    words:'플랫폼 인증 권한 연동 API 토큰 로그 접근제어 감사',
    idea:'보고서에 AI 플랫폼 설명이 추가됐습니다. 여러 서비스가 같은 API를 사용한다면 호출 권한을 어디서 확인하고 어떤 기록을 남길지 생각해 보세요.',
    question:'여러 팀이 AI 플랫폼을 함께 쓴다면 다른 팀의 작업 결과를 조회하지 못하도록 서버에서 무엇을 검증하겠어요?',
  },
]

function evidenceScore(words, text) {
  const lower=text.normalize('NFKC').toLowerCase()
  const terms=new Set(lower.match(/[a-z][a-z0-9]*/g))
  return words.toLowerCase().split(' ').filter(w=>/[가-힣]/.test(w)?lower.includes(w):terms.has(w)).length
}

export function careerFocus(comparison, receipt, role, posting='', pages=[]) {
  if (!receipt || !role?.trim() || receipt!==comparison?.current?.rceptNo || !comparison.previous) return null
  const pdf = pages.join(' ').slice(0,150000)
  let best = null
  for(const item of comparison.highlights ?? []) {
    if(item.kind==='REMOVED')continue
    const angle=angles.find(a=>item.tags.includes(a.tag) && a.role.test(role) && (!a.matches || a.matches(item)))
    if(!angle) continue
    const score=100*evidenceScore(angle.words,role)+15*evidenceScore(angle.words,posting)+evidenceScore(angle.words,pdf)
    if(!best || score>best.score)best={...angle, item, score, previous:comparison.previous, current:comparison.current}
  }
  return best
}

export function writingPoint(focus, quote) {
  if (!focus || !evidenceScore(focus.words,quote)) return null
  if (focus.tag==='GPUaaS') {
    if (/멱등|중복|재시도|타임아웃/.test(quote)) {
      return 'PDF에 적은 사례에서 같은 요청을 어떻게 구별했고 처리 결과를 어떻게 확인했는지 설명하세요. 이어서 가속기 할당 요청이 재시도될 때도 같은 방식이 통할지 근거를 들어 보세요.'
    }
    if (/p95|지연|응답시간|latency/i.test(quote)) {
      const metric=quote.match(/p95[가-힣 ]*(\d+(?:\.\d+)?\s*ms)에서\s*(\d+(?:\.\d+)?\s*ms)/i)
      const measured=metric ? 'p95가 '+metric[1]+'에서 '+metric[2]+'로 바뀌었을 때 두 측정의 요청량과 데이터 규모가 같았는지 적어 보세요.' : 'PDF에서 다룬 지연을 어느 구간에서 측정했는지 설명하세요.'
      return measured+' 가속기 할당 API라면 대기열에서 보낸 시간과 실제 할당 시간을 어떻게 나눠 볼지도 제안해 보세요.'
    }
    return 'PDF에서 본인이 맡은 처리 단계를 먼저 설명하세요. 가속기 할당 API를 설계한다면 요청이 대기 중인지, 완료됐는지, 실패했는지를 어떻게 알릴지도 덧붙여 보세요.'
  }
  if (focus.tag==='플랫폼') return 'PDF에 적은 기능에서 직접 맡은 부분을 설명하세요. 여러 팀이 같은 플랫폼을 쓴다면 요청자의 권한과 작업 소유자를 어떻게 대조할지도 제안해 보세요.'
  if (focus.tag==='SSD' && /커서|페이지네이션|인덱스|쿼리|p95/i.test(quote)) {
    const metric=quote.match(/p95[가-힣 ]*(\d+(?:\.\d+)?\s*ms)에서\s*(\d+(?:\.\d+)?\s*ms)/i)
    const opening=metric ? '검색 응답 시간의 95백분위수(p95)를 '+metric[1]+'에서 '+metric[2]+'로 줄인 결과부터 쓰세요.' : '조회가 느려진 상황과 원인을 찾은 과정부터 쓰세요.'
    return opening+' 같은 조건에서 어떤 값을 비교했는지 설명한 뒤, '+focus.item.topic+' 소식을 계기로 저장장치부터 쿼리까지 지연 원인을 구분하는 데 관심을 갖게 됐는지 돌아보세요. 직접 사용해 본 제품처럼 쓰지 마세요.'
  }
  if(focus.tag==='SSD')return '읽기와 쓰기 중 어느 쪽에서 지연이 생겼는지, 원인을 좁힐 때 어떤 지표를 봤는지 적어 보세요. 제품의 성능과 본인이 측정한 결과는 구분하세요.'
  if(focus.tag==='AI 에이전트')return '요청 한 건이 저장소에 접근하는 횟수를 기준으로 설명해 보세요. 부하가 커질 때 지연이나 중복 처리를 줄인 방법을 본인의 역할과 함께 적으세요.'
  return '정상 범위를 벗어난 지표와 그때 바꾼 조건을 짝지어 쓰세요. 반복 검증에서 같은 결과가 나왔는지도 덧붙이세요.'
}
