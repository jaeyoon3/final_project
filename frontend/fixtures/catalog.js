export const samples = [
  { companyId: 'demo-1', name: '푸른결전자', code: 'D001', sector: '전기·전자', brand: '#153fc3', short: 'PUREUN' },
  { companyId: 'demo-2', name: '온솔반도체', code: 'D002', sector: '반도체', brand: '#d83822', short: 'ONSOL' },
  { companyId: 'demo-3', name: '숲길네트웍스', code: 'D003', sector: '인터넷 서비스', brand: '#008e42', short: 'SUPGIL' },
  { companyId: 'demo-4', name: '솔빛모터스', code: 'D004', sector: '자동차', brand: '#002c5f', short: 'SOLBIT' },
  { companyId: 'demo-5', name: '달숲플랫폼', code: 'D005', sector: '인터넷 서비스', brand: '#5a4535', short: 'DALSUP' },
  { companyId: 'demo-6', name: '새온소재', code: 'D006', sector: '이차전지 소재', brand: '#0869a5', short: 'SAEON' },
]

// Illustrative filings only. These templates are never mixed with an API response.
const examples = [
  ['거래소공시', '기업설명회(IR) 개최', '국내외 기관투자자를 대상으로 기업설명회를 개최합니다. 주요 사업 부문의 경영 현황을 설명한 뒤 질의응답을 진행할 예정입니다.'],
  ['거래소공시', '기업설명회(IR) 개최 안내공시', '해외 투자자와 온라인 간담회를 진행합니다. 발표 자료는 설명회 당일 회사 홈페이지의 투자정보 메뉴에 게시할 예정입니다.'],
  ['거래소공시', '결산실적공시 예고', '연결 기준 영업 실적을 집계해 발표할 예정입니다. 공시 일정에 변동이 생기면 다시 안내하겠습니다.'],
  ['거래소공시', '연결재무제표 기준 영업(잠정)실적', '연결 기준 매출액과 영업이익의 잠정 집계 결과를 공시합니다. 외부감사인의 검토 과정에서 일부 수치가 달라질 수 있습니다.'],
  ['거래소공시', '주주총회 소집결의', '이사회에서 정기 주주총회 개최를 결의했습니다. 재무제표 승인과 이사 선임 등 주요 안건을 주주에게 안내할 예정입니다.'],
  ['거래소공시', '정기주주총회 결과', '정기 주주총회에서 심의한 안건과 표결 결과를 공시합니다. 출석 주식 수와 안건별 찬반 내역을 함께 기재했습니다.'],
  ['기타공시', '감사보고서 제출', '외부감사인으로부터 전년도 감사보고서를 수령했습니다. 연결 및 별도 재무제표에 대한 감사 의견을 함께 제출합니다.'],
  ['기타공시', '특수관계인과의 내부거래', '계열회사와 체결한 용역 계약의 주요 조건을 공개합니다. 거래 기간과 대금 지급 기준은 계약별로 구분해 기재했습니다.'],
  ['기타공시', '대규모기업집단현황공시', '소속 회사의 일반 현황과 계열사 간 출자 관계를 정리했습니다. 직전 공시 이후 달라진 내용은 해당 항목에 별도로 표시했습니다.'],
  ['기타공시', '주식매수선택권 행사', '주식매수선택권의 행사 내역을 공시합니다. 행사 수량과 행사 후 남은 수량을 부여일별로 정리했습니다.'],
  ['주요사항', '주요사항보고서 (자기주식 처분 결정)', '이사회는 임직원 보상에 사용할 자기주식의 처분을 결의했습니다. 지급 대상과 처분 기간은 이사회가 정한 기준에 따릅니다.'],
  ['주요사항', '주요사항보고서 (자기주식 취득 결정)', '이사회에서 자기주식 취득 계획을 승인했습니다. 취득 예정 기간과 방법을 정하고 실제 취득 결과는 별도 보고할 예정입니다.'],
  ['주요사항', '주요사항보고서 (타법인 주식 및 출자증권 양수 결정)', '신규 사업 협력을 위해 다른 법인의 지분을 취득하기로 결정했습니다. 거래 종결일은 계약상 선행 조건의 이행 시점에 따라 달라질 수 있습니다.'],
]

// Keep the calendar identical when returning to a company or switching between views.
function shuffled(items, random) {
  const result = [...items]
  for (let i = result.length - 1; i > 0; i--) {
    const j = Math.floor(random() * (i + 1))
    ;[result[i], result[j]] = [result[j], result[i]]
  }
  return result
}

export function sampleFilings(company, selectedYear) {
  const year = Number(selectedYear)
  const sample = samples.find(item => item.companyId === company?.companyId)
  if (!sample || ![2024, 2025, 2026].includes(year)) return []
  const index = samples.indexOf(sample)
  // Calendar seeds stay independent of the names and codes shown in the public demo.
  let seed = [5930, 660, 35420, 5380, 35720, 86520][index] + year * 10000
  const random = () => {
    seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0
    return seed / 4294967296
  }
  const months = Array.from({ length: 12 }, () => [])
  const lastDay = year === 2026 ? 15 : 30
  for (let day = Date.UTC(year, 0, 2); day <= Date.UTC(year, 11, lastDay); day += 86400000) {
    const date = new Date(day)
    if (date.getUTCDay() > 0 && date.getUTCDay() < 6) {
      months[date.getUTCMonth()].push(date.toISOString().slice(0, 10))
    }
  }
  const rows = []
  function add(date, type, title, body) {
    rows.push({ id: sample.companyId + '-' + year + '-' + rows.length, date, type, title, body, link: null })
  }
  const reports = [
    [3, '사업보고서', (year - 1) + '.12', '지난해'],
    [5, '분기보고서', year + '.03', '1분기'],
    [8, '반기보고서', year + '.06', '상반기'],
    [11, '분기보고서', year + '.09', '3분기'],
  ]
  const topics = [
    '온라인 주문 시스템의 결제 과정에서 같은 요청이 반복되는 문제를 확인하고 재시도 정책을 검토했습니다.',
    '주문 처리 단계에 중복 요청을 구별하는 절차를 도입하고 외부 결제 API 연동 테스트를 확대했습니다.',
    '제품 검색 이용량이 늘어 상품 목록을 읽는 데 걸리는 시간과 검색 결과의 중복 여부를 점검했습니다.',
    '상품 검색의 응답 시간을 줄이는 작업과 외부 결제 API의 중복 승인 방지 테스트를 확대했습니다.',
  ]
  for (const [i,[month, title, period, label]] of reports.entries()) {
    const monthDays = months[month - 1]
    const date = monthDays.findLast(day => Number(day.slice(-2)) <= (month === 3 ? 19 : 14))
    add(date, '정기보고서', title + ' (' + period + ')',
      sample.name + '의 ' + label + ' 주요 사업 현황과 연결 재무제표를 보고합니다. ' +
      (index === 0 ? topics[i] : sample.sector + ' 부문의 매출 구성과 연구개발 활동, 주요 시장의 변화를 정리했습니다.'))
  }
  if (index === 5) return rows.reverse()

  // Vary both the number of active weekdays and how many share several reports.
  const activity = [135, 108, 83, 94, 59]
  const target = activity[index] + Math.floor(random() * 9) - 4
  const dates = new Set(rows.map(row => row.date))
  for (const month of months) dates.add(month[Math.floor(random() * month.length)])
  dates.add(months[11].at(-1))
  for (const date of shuffled(months.flat(), random)) {
    if (dates.size >= target) break
    dates.add(date)
  }

  const periodic = new Set(rows.map(row => row.date))
  const annual = new Set()
  const busyDays = shuffled([...dates], random)
  for (const [i, date] of busyDays.entries()) {
    const fraction = i / busyDays.length
    const count = 1 + [0.36, 0.19, 0.09, 0.04, 0.01].filter(limit => fraction < limit).length
    const available = examples.filter(([type, title]) => {
      if (type === '주요사항') return random() < 0.2
      if (title.includes('실적')) return ['01', '04', '07', '10'].includes(date.slice(5, 7))
      if (title.includes('주주총회') || title.includes('감사보고서')) {
        if (date.slice(5, 7) !== '03' || annual.has(title)) return false
        return title.includes('결과') === (Number(date.slice(-2)) >= 20)
      }
      return true
    })
    const needed = count - Number(periodic.has(date))
    for (const example of shuffled(available, random).slice(0, needed)) {
      add(date, ...example)
      annual.add(example[1])
    }
  }
  return rows.sort((a, b) => b.date.localeCompare(a.date))
}
