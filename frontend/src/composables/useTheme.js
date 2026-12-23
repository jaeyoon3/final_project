import { ref, watch, nextTick } from 'vue'
import { demo } from '../config/deployment.js'
import { readStored, saveStored } from '../domain/storage.js'

export function useTheme() {
  const key = demo ? 'forest-pages-dark' : 'forest-dark'
  const dark = ref(readStored(key, false))
  watch(dark, value => {
    document.documentElement.classList.toggle('dark', value)
    saveStored(key, value)
  }, { immediate: true })

  let switching,desiredDark=dark.value
  function toggleTheme(){
    desiredDark=!desiredDark
    switching?.skipTransition()
    const apply=async()=>{dark.value=desiredDark;await nextTick()}
    if(!document.startViewTransition || matchMedia('(prefers-reduced-motion: reduce)').matches){
      apply()
      return
    }
    const root=document.documentElement
    root.classList.add('theme-snapshot')
    const active=switching=document.startViewTransition(apply)
    active.ready.catch(()=>{})
    active.finished.catch(() => {}).finally(()=>{
      if(switching===active){root.classList.remove('theme-snapshot');switching=null}
    })
  }
  return { dark, toggleTheme }
}
