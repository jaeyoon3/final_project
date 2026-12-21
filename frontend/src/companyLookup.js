// Only first pages of public company metadata are kept, never a user's favorites.
export function companyCache(now=Date.now) {
  const recent = new Map()
  return {
    read(key) {
      const item = recent.get(key)
      if (!item) return null
      recent.delete(key)
      if (now() >= item.expiry) return null
      recent.set(key,item)
      return item.page
    },
    save(key,page) {
      recent.delete(key)
      recent.set(key,{page,expiry:now()+30000})
      if (recent.size>24) recent.delete(recent.keys().next().value)
    },
  }
}
export const lookupCache=companyCache()

// Use the registered DART name on every page. Leave partial names and other firms intact.
export function companyKeyword(input) {
  const keyword = input.trim()
  return /^(?:LG ?(?:CNS|씨엔에스)|엘지 ?씨엔에스)$/i.test(keyword) ? 'LG씨엔에스' : keyword
}

export function searchDelay(text) {
  // Initial consonants and incomplete syllables should not fire extra requests.
  if (/[ㄱ-ㅎㅏ-ㅣᄀ-ᇿ]$/u.test(text)) return 160
  if (text.length<=1 || /^\d{8}$/.test(text)) return 0
  return 65
}

export function maySelect(event) {
  return !event.isComposing && event.keyCode!==229 && !event.repeat
}
