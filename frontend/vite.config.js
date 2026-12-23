import { defineConfig, loadEnv } from 'vite'
import vue from '@vitejs/plugin-vue'
import { viteSingleFile } from 'vite-plugin-singlefile'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'

export default defineConfig(({mode, command, isPreview}) => {
  const pages = mode === 'pages'
  const env = loadEnv(mode, process.cwd(), 'VITE_')
  const fixtures = pages || (command === 'serve' && !isPreview &&
    (mode === 'fixtures' || env.VITE_USE_FIXTURES === '1'))
  const proxy = {
    // In development a verified day-list server can run alongside the current login/API session.
    ...(env.VITE_DISCLOSURE_TARGET ? {
      '^/api/v1/companies/[0-9]+/disclosures/changes': { target: env.VITE_DISCLOSURE_TARGET, changeOrigin: true },
      '/api/v1/disclosures/day': { target: env.VITE_DISCLOSURE_TARGET, changeOrigin: true },
    } : {}),
    ...(env.VITE_COMPANY_TARGET ? {
      '/api/v1/disclosures/market': { target: env.VITE_COMPANY_TARGET, changeOrigin: true },
      '/api/v1/companies': { target: env.VITE_COMPANY_TARGET, changeOrigin: true },
    } : {}),
    '/api': { target: env.VITE_API_TARGET || 'http://127.0.0.1:18196', changeOrigin: true },
  }
  return {
    resolve: { alias: { '@catalog': fileURLToPath(new URL(
      fixtures ? './fixtures/catalog.js' : './src/config/catalog.js', import.meta.url,
    )) } },
    define: { __PAGES_DEMO__: JSON.stringify(pages) },
    build: { outDir: pages ? 'dist-pages' : 'dist' },
    publicDir: 'public',
    plugins: [vue(), viteSingleFile(), pages && {
      name: 'pages-notices',
      generateBundle() {
        const fileName = 'THIRD_PARTY_NOTICES.txt'
        this.emitFile({ type: 'asset', fileName, source: readFileSync(fileName) })
      },
    }],
    server: {
      proxy: pages ? undefined : proxy,
      // Google Identity Services needs the local HTTP origin when rendering its popup button.
      headers: mode === 'development' && !fixtures ? {
        'Referrer-Policy': 'no-referrer-when-downgrade',
        'Cross-Origin-Opener-Policy': 'same-origin-allow-popups',
      } : undefined,
    },
    preview: { proxy: pages ? undefined : proxy },
  }
})
