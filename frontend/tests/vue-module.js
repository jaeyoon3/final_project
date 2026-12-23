import { readFileSync } from 'node:fs'
import { compileScript, compileTemplate, parse } from '@vue/compiler-sfc'

// Render the real template in Node without a running dev server or an extra DOM dependency.
export function vueModule(file) {
  const filename = file.pathname.split('/').at(-1)
  const { descriptor } = parse(readFileSync(file, 'utf8'), { filename })
  const content = descriptor.scriptSetup || descriptor.script
    ? compileScript(descriptor, { id: filename, inlineTemplate: true }).content
    : compileTemplate({ source: descriptor.template.content, filename, id: filename }).code + '\nexport default {render}'
  const source = content.replace(/from ['"]([^'"]+)['"]/g, (_, path) => {
    const resolved = path.endsWith('.vue') ? vueModule(new URL(path, file))
      : path.startsWith('.') ? new URL(path, file).href : import.meta.resolve(path)
    return 'from "' + resolved + '"'
  })
  return 'data:text/javascript;base64,' + Buffer.from(source).toString('base64')
}
