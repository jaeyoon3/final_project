import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { weekdayGrid } from '../domain/calendar/weekdayGrid.js'

// The fixed calendar year fits two half-year panels. A rolling market period can start
// mid-month, so keep it continuous and initially scroll to the latest week instead.
export function useJobGrassLayout(props) {
  const viewport = ref(null)
  const media = props.company ? globalThis.matchMedia?.('(max-width: 760px)') : null
  const compact = ref(media?.matches ?? false)
  const update = () => { compact.value = media.matches }
  const blocks = computed(() => {
    if (!compact.value) return [props.year]
    const { dates } = props.year
    const july = dates.findIndex(date => date.endsWith('-07-01'))
    if (july <= 0) return [props.year]
    return [weekdayGrid(dates.slice(0, july)), weekdayGrid(dates.slice(july))]
  })

  let previousOverflow = 0
  let observer
  function alignLatest() {
    const strip = viewport.value
    const overflow = strip.scrollWidth - strip.clientWidth
    if (overflow > 0 && previousOverflow <= 0 && !strip.contains(document.activeElement)) {
      strip.scrollLeft = overflow
    }
    previousOverflow = overflow
  }

  onMounted(() => {
    if (props.company) {
      media?.addEventListener('change', update)
      return
    }
    if (typeof ResizeObserver === 'undefined') return
    alignLatest()
    observer = new ResizeObserver(alignLatest)
    observer.observe(viewport.value)
  })
  onBeforeUnmount(() => {
    media?.removeEventListener('change', update)
    observer?.disconnect()
  })

  return { viewport, blocks }
}
