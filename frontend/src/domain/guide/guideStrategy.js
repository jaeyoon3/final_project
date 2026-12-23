import {hasIssueGuidance, interviewRows} from './guideContext.js'

// Use a complete opening sentence when it fits. Never clip a qualification mid-sentence.
function opening(value) {
  return value?.trim().replace(/\s+/g, ' ').split(/(?<=[.!?。])\s+/, 1)[0] || ''
}

function writingFocus({experience, advice, issue}) {
  const title = experience.title.trim()
  const practice = advice?.suggestion.startsWith('[가상 사례]') && !title.includes('[가상 사례]')
  const label = practice ? '[가상 사례] ' + title : title
  const fallback = experience.companyIssueIds?.length > 1 ? issue?.roleRelevance : experience.reason
  const direction = advice?.focus?.trim() || opening(advice?.reason) || opening(fallback)
  return direction ? label + ' · ' + direction : label
}

// Legacy results only linked companies to experiences. Keep that summary when unambiguous.
function strategyIssue(guide, experience, item) {
  if (item?.context?.issue || item?.context?.roleOnly || hasIssueGuidance(guide)) return item?.context?.issue
  if (experience.companyIssueIds?.length !== 1) return
  return guide.companyIssues?.find(item => item.id === experience.companyIssueIds[0])
}

// Keep the model's experience order for ties. Never combine two issues on the same experience.
export function guideStrategy(guide, writing = [], questions = interviewRows(guide)) {
  const { companyIssues = [], recommendedExperiences = [] } = guide
  const candidates = recommendedExperiences.flatMap(experience => {
    const suggestions = writing.filter(item => item.verified && item.experienceRef === experience.id)
    const related = questions.filter(item => item.experienceRef === experience.id)
    if (!related.length) {
      const advice = suggestions[0]
      const issue = strategyIssue(guide, experience, advice)
      return [{experience, issue, advice}]
    }
    return related.map(question => {
      const issue = strategyIssue(guide, experience, question)
      const advice = suggestions.find(item => item.companyIssueRef === question.companyIssueRef &&
        (!item.companyIssueRef || item.companyIssueRef === issue?.id))
      return {experience, issue, question, advice}
    })
  })
  const best = candidates.find(c => c.issue && c.question && c.advice)
    || candidates.find(c => c.issue && c.question)
    || candidates.find(c => c.question && c.advice)
    || candidates.find(c => c.question)
    || candidates.find(c => c.advice)
    || candidates[0]
  const issue = best ? best.issue : companyIssues[0]
  const rows = []
  if (issue) {
    const summary = opening(issue.summary)
    rows.push({ label:'기업 동향', text:summary && summary.length <= 55 ? summary : issue.title })
  }
  if (best) rows.push({ label:'지원서', text:writingFocus(best) })
  if (best?.question) rows.push({
    label:best.question.context.roleOnly ? '직무 질문' : '예상 질문', text:best.question.question.trim(),
  })
  return rows
}
