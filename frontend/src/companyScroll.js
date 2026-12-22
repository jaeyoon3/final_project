const observers = new WeakMap()

// Measure both the column and the rendered name, including late font loads.
export const vCompanyScroll = {
  mounted(el) {
    const text = el.firstElementChild
    function measure() {
      const width = el.clientWidth
      const overflow = text.offsetWidth - width
      if (width > 0 && overflow > 0) {
        el.style.setProperty('--name-shift', -overflow + 'px')
        el.style.setProperty('--name-duration', Math.max(3, overflow / 24) + 's')
      } else {
        el.style.removeProperty('--name-shift')
        el.style.removeProperty('--name-duration')
      }
    }
    measure()
    if (typeof ResizeObserver === 'undefined') return
    const observer = new ResizeObserver(measure)
    observer.observe(el)
    observer.observe(text)
    observers.set(el, observer)
  },
  unmounted(el) {
    observers.get(el)?.disconnect()
    observers.delete(el)
  },
}
