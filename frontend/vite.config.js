import {readFileSync} from 'node:fs'
import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'

export default defineConfig({
    define: { __GUIDES__: JSON.stringify(Object.fromEntries(
        readFileSync(new URL('../backend/src/main/resources/knowledge/catalog.txt',import.meta.url),'utf8')
          .split(/\r?\n/).map(s=>s.trim()).filter(s=>s && !s.startsWith('#')).map(name=>
            [name,readFileSync(new URL('../backend/src/main/resources/knowledge/'+name,import.meta.url),'utf8')])
    )) },
    plugins: [vue()],
    server: {
        host: '127.0.0.1',
        port: 5173,
        strictPort: true,
        proxy: {
            '/api': {
                target: 'http://127.0.0.1:8081',
                changeOrigin: true,
                timeout: 210000,
                proxyTimeout: 210000,
            },
        },
    },
    resolve: {
        alias: {
            '@': fileURLToPath(new URL('./src', import.meta.url)),
        },
    },
})