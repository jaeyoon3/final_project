import test from 'node:test'
import assert from 'node:assert/strict'
import {careerFocus, writingPoint} from '../src/domain/application/careerFocus.js'
import {recommend} from '../src/domain/documents/portfolio.js'
import {verifiedHighlights} from '../src/domain/company/updates.js'
const current={rceptNo:'20261116001482',sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20261116001482'}
const previous={rceptNo:'20260814003699',sourceUrl:'https://dart.fss.or.kr/dsaf001/main.do?rcpNo=20260814003699'}
const ssd={topic:'서버 SSD',description:'개발 → 양산',section:'연구개발',previousQuote:'개발',currentQuote:'양산',tags:['SSD','서버']}
const cloud={...ssd,topic:'클라우드 AI',tags:['AI 에이전트']}
const chip={...ssd,topic:'반도체',tags:['공정']}
const pair={current,previous,highlights:[ssd,cloud,chip]}
const pages=['Spring Boot 결제 API에 멱등성 키를 적용하고 중복 승인을 막았습니다.','커서 페이지네이션으로 검색 응답 시간 p95를 180ms에서 72ms로 줄였습니다.']
const reports=[{id:current.rceptNo},{id:previous.rceptNo}]
test('business changes are independent of numeric issues and require a cited pair',()=>{
  assert.equal(verifiedHighlights(pair,reports).length,3)
  assert.deepEqual(verifiedHighlights(pair,reports.toReversed()),[])
  assert.deepEqual(verifiedHighlights({...pair,previous:current},reports),[])
  assert.deepEqual(verifiedHighlights({...pair,current:{...current,sourceUrl:'https://example.org/'}},reports),[])
  assert.deepEqual(verifiedHighlights({...pair,highlights:[{...ssd,section:''},{...ssd,currentQuote:ssd.previousQuote}]},reports),[])
})
test('role, posting and PDF drive different angles, never attach to an unrelated receipt',()=>{
  const choose=(role,posting='',pdf=pages)=>careerFocus(pair,current.rceptNo,role,posting,pdf)
  assert.equal(choose('IT 백엔드').item,ssd)
  assert.equal(choose('IT 백엔드','클라우드 캐시').item,cloud)
  assert.equal(choose('서버 개발','','AWS 트래픽 비용 최적화'.split(',')).item,cloud)
  assert.equal(choose('공정 기술').item,chip)
  assert.equal(choose('영업'),null)
  assert.equal(careerFocus(pair,previous.rceptNo,'백엔드'),null)
  assert.equal(careerFocus(null,current.rceptNo,'백엔드'),null)
})
test('report topic guides PDF ranking but the job posting has priority',()=>{
  const focus=careerFocus(pair,current.rceptNo,'IT 백엔드','',pages)
  const guide=recommend(pages,'IT 백엔드','',ssd.currentQuote,focus.words)
  assert.equal(guide.page,2)
  assert.match(writingPoint(focus,guide.quote),/180ms에서 72ms/)
  assert.doesNotMatch(writingPoint(focus,'MySQL에서 커서 페이지네이션을 구현했습니다.'),/180ms/)
  const pay=recommend(pages,'IT 백엔드','멱등성 결제 API',ssd.currentQuote,focus.words)
  assert.equal(pay.page,1)
  assert.equal(writingPoint(focus,pay.quote),null)
})

const gpu={topic:'클라우드/인프라 · GPUaaS',kind:'CHANGED',tags:['GPUaaS','클라우드','인프라','백엔드'],
  previousQuote:'대규모 학습과 실시간 추론',currentQuote:'GPU, NPU, DPU, XPU 가속기를 단일 플랫폼에서 제공'}
const platform={topic:'AI 플랫폼',kind:'ADDED',tags:['AI','플랫폼','백엔드'],
  previousQuote:'사업 개요',currentQuote:'AI 플랫폼 설명'}
const infrastructure={current,previous,highlights:[platform,gpu]}

test('accelerator provisioning highlights retries and points to the applicant’s matching experience',()=>{
  for (const role of ['IT 백엔드','서버 개발','Backend Engineer','Cloud Server']) {
    const focus=careerFocus(infrastructure,current.rceptNo,role,'',pages)
    assert.equal(focus.item,gpu)
    assert.match(focus.question,/중복 할당/)
  }
  const focus=careerFocus(infrastructure,current.rceptNo,'백엔드','',pages)
  const guide=recommend(pages,'백엔드','',gpu.currentQuote,focus.words)
  assert.equal(guide.page,1)
  assert.match(writingPoint(focus,guide.quote),/재시도/)
  assert.doesNotMatch(writingPoint(focus,guide.quote),/p95|180ms|72ms/)
  assert.equal(writingPoint(focus,'팀 회고를 진행하고 문서를 작성했습니다.'),null)
  assert.equal(careerFocus(infrastructure,current.rceptNo,'영업'),null)
  assert.equal(careerFocus(infrastructure,previous.rceptNo,'백엔드'),null)
})

test('latency examples use only the selected PDF quote and keep resource design hypothetical',()=>{
  const focus=careerFocus(infrastructure,current.rceptNo,'서버','가속기 지연',pages)
  const point=writingPoint(focus,pages[1])
  assert.match(point,/180ms에서 72ms/)
  assert.match(point,/할당 API라면/)
  assert.doesNotMatch(writingPoint(focus,'서버 지연을 측정했습니다.'),/p95|\d+ms/)
  assert.match(writingPoint(focus,'API 요청 상태를 저장했습니다.'),/설계한다면/)
})

test('only matching AI platform additions suggest access control, and removals cannot imply a launch',()=>{
  const focus=careerFocus(infrastructure,current.rceptNo,'백엔드','인증 권한',pages)
  assert.equal(focus.item,platform)
  assert.match(writingPoint(focus,'인증 토큰을 검증했습니다.'),/권한/)
  assert.doesNotMatch(focus.idea,/출시|채용|공개|도입/)
  for(const item of [{...platform,kind:'REMOVED'},{...gpu,kind:'REMOVED'},
    {...platform,tags:['플랫폼','백엔드']},{...platform,kind:'CHANGED'}]){
    assert.equal(careerFocus({...infrastructure,highlights:[item]},current.rceptNo,'백엔드'),null)
  }
})
