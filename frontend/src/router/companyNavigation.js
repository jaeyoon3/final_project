export const explorePath = '#/explore'
export const favoritesPath = '#/favorites'
export const guidePath = '#/guides'
export const profilePath = '#/profile'

export function companyIdFromPath(path) {
  const match = /^#\/companies\/([1-9]\d*|demo-\d+)$/.exec(path)
  if (!match) return null
  if (match[1].startsWith('demo-')) return match[1]
  const id = Number(match[1])
  return Number.isSafeInteger(id) ? id : null
}

// A company's star can change while reading it. Only the previous view determines navigation.
export function companyParent(from, signedIn, sample = false) {
  if (from === favoritesPath && (signedIn || sample))
    return { tab: favoritesPath, label: '관심 기업' }
  if (signedIn && /^#\/guides(?:\/\d+\/\d+)?$/.test(from))
    return { tab: guidePath, label: '내 지원 가이드' }
  if (signedIn && from === profilePath)
    return { tab: profilePath, label: '마이페이지' }
  if (from === '' && !sample) return { tab: '', label: '홈' }
  return { tab: explorePath, label: '기업 탐색' }
}
