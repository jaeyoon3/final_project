// Use a complete opening sentence when it fits. Never clip a qualification mid-sentence.
function opening(value) {
  return value?.trim().replace(/\s+/g, ' ').split(/(?<=[.!?。])\s+/, 1)[0] || ''
}

function writingFocus(experience, advice) {
  const title = experience.title.trim()
  const practice = advice?.suggestion.startsWith('[가상 사례]') && !title.includes('[가상 사례]')
  const label = practice ? '[가상 사례] ' + title : title
  const direction = opening(advice?.reason)
  if (direction && label.length + direction.length <= 60) return label + ' · ' + direction
  return '‘' + label + '’에서 직접 맡은 일과 결과를 짚어 보세요.'
}

// Keep the original ranking for ties. A question belongs to the experience it cites.
export function guideStrategy(guide, writing = []) {
  const { companyIssues = [], recommendedExperiences = [], interviewQuestions = [] } = guide
  const candidates = recommendedExperiences.map(experience => {
    const issue = companyIssues.find(item => experience.companyIssueIds?.includes(item.id))
    const question = interviewQuestions.find(item => item.experienceRef === experience.id)
    const advice = writing.find(item => item.verified && item.experienceRef === experience.id)
    return { experience, issue, question, advice }
  })
  const best = candidates.find(c => c.issue && c.question && c.advice)
    || candidates.find(c => c.issue && c.question)
    || candidates.find(c => c.question)
    || candidates[0]
  const issue = best ? best.issue : companyIssues[0]
  const rows = []
  if (issue) {
    const summary = opening(issue.summary)
    rows.push({ label:'기업 동향', text:summary && summary.length <= 55 ? summary : issue.title })
  }
  if (best) rows.push({ label:'지원서', text:writingFocus(best.experience, best.advice) })
  if (best?.question) rows.push({ label:'예상 질문', text:best.question.question.trim() })
  return rows
}
