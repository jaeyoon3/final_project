// Keep an accidentally uploaded regular build offline on GitHub Pages too.
export function onPages() {
  return /(^|\.)github\.io\.?$/i.test(globalThis.location?.hostname ?? '')
}

export const demo = (typeof __PAGES_DEMO__ !== 'undefined' && __PAGES_DEMO__) || onPages()
