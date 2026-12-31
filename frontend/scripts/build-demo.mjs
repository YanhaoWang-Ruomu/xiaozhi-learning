import {build} from 'vite'
import {mkdirSync, readFileSync, writeFileSync} from 'node:fs'

const bundle = await build({mode:'demo',base:'./',build:{
  write:false,cssCodeSplit:false,modulePreload:false,
  rolldownOptions:{input:'src/main.js', output:{format:'es',codeSplitting:false}},
}})
const items = bundle.output
const chunks = items.filter(i=>i.type==='chunk')
const style = items.find(i=>i.fileName.endsWith('.css'))
if (chunks.length!==1 || !style || items.length!==2) throw Error('Demo must be self-contained')
const html = readFileSync('index.html','utf8')
 .replace('</head>',()=>'<style>'+style.source+'</style></head>')
 .replace(/<script type="module"[^>]+><\/script>/,()=>'<script type="module">'+chunks[0].code.replace(/<\/script/gi,'<\\/script')+'</script>')
mkdirSync('dist-demo',{recursive:true})
writeFileSync('dist-demo/oracle-support.html',html)
console.log('Wrote offline demo:',Buffer.byteLength(html),'bytes')
