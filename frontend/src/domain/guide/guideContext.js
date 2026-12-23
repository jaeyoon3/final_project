export function hasIssueGuidance(guide) {
  return guide.generation?.promptVersion?.startsWith('guide-prompt-v5-') === true
}

// An issue shared by several experiences must still belong to the one cited here.
export function guideContext(guide, {experienceRef, companyIssueRef}) {
  const experience = guide.recommendedExperiences?.find(item => item.id === experienceRef)
  const linked = typeof companyIssueRef === 'string' && companyIssueRef.trim() &&
    Array.isArray(experience?.companyIssueIds) && experience.companyIssueIds.includes(companyIssueRef)
  const issue = linked ? guide.companyIssues?.find(item => item.id === companyIssueRef) : undefined
  const roleOnly = !issue && (hasIssueGuidance(guide) || typeof companyIssueRef === 'string')
  return {experience, issue, roleOnly}
}

export function interviewRows(guide) {
  return (guide.interviewQuestions || []).map(question => ({
    ...question, context:guideContext(guide, question),
  }))
}
