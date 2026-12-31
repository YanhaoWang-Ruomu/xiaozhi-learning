<script setup>
import {computed,ref,watch} from 'vue'
import {Search, Bookmark, ArrowLeft, ArrowUpRight, ChevronRight, MessagesSquare, Ticket, BookOpen} from '@lucide/vue'
import {products,articles,search} from '../guides.js'
const props=defineProps({userId:String,selected:Object})
const emit=defineEmits(['ask','ticket','back'])
const query=ref(''),product=ref(''),savedOnly=ref(false),saved=ref([]),error=ref('')
const key='cloudstack.favourites.'+props.userId
try {
 const values=JSON.parse(localStorage.getItem(key)||'[]')
 if(Array.isArray(values)) saved.value=values
} catch { error.value='暂时无法读取收藏。' }
function toggle(item) {
  saved.value=saved.value.includes(item.id)?saved.value.filter(k=>k!==item.id):[...saved.value,item.id]
  try {localStorage.setItem(key,JSON.stringify(saved.value))} catch {error.value='收藏仅在当前页面有效。'}
}
const current=ref(null)
watch(()=>props.selected,value=>current.value=value?.article||null,{immediate:true})
const results=computed(()=> (query.value.trim()?search(query.value):articles)
  .filter(a=>(!product.value||product.value===a.product)&&(!savedOnly.value||saved.value.includes(a.id))))
</script>
<template>
<div class="guides">
  <p v-if="error" role="status">{{error}}</p>
  <template v-if="!current">
    <div class="row spread"><h1>知识库</h1><button :class="{selected:savedOnly}" :aria-pressed="savedOnly" @click="savedOnly=!savedOnly"><Bookmark/>我的收藏 · {{saved.length}}</button></div>
    <label class="field"><Search/><input type="search" v-model="query" aria-label="搜索知识库" placeholder="搜索问题、关键词或错误码，如 ORA-12514" maxlength="200"></label>
    <div class="row wrap"><button v-for="(name,code) in {'':'全部',...products}" :key="code" :class="{selected:code===product}" :aria-pressed="code===product" @click="product=code">{{name}}</button></div>
    <p class="muted">共 {{results.length}} 篇指南</p>
    <div class="card list">
      <div class="row" v-for="a in results" :key="a.id">
        <button class="article" @click="current=a"><BookOpen/><span><small>{{products[a.product]}}</small><strong>{{a.title}}</strong>{{a.body}}</span><ChevronRight/></button>
        <button class="icon" :aria-label="(saved.includes(a.id)?'取消收藏 ':'收藏 ')+a.title" :aria-pressed="saved.includes(a.id)" @click="toggle(a)"><Bookmark :fill="saved.includes(a.id)?'currentColor':'none'"/></button>
      </div>
      <p v-if="!results.length" class="muted">没有找到匹配的指南。<button @click="query='';product='';savedOnly=false">查看全部</button></p>
    </div>
  </template>
  <template v-else>
    <div class="row spread"><button @click="current=null;emit('back')"><ArrowLeft/>返回知识库</button><button @click="toggle(current)"><Bookmark/>{{saved.includes(current.id)?'取消收藏':'收藏指南'}}</button></div>
    <article class="card">
      <span class="tag">{{products[current.product]}}</span><h1>{{current.title}}</h1>
      <p v-for="line in current.body.split('。').filter(s=>s.trim())" :key="line">{{line}}。</p>
      <a v-if="current.url" :href="current.url" target="_blank" rel="noopener noreferrer">阅读官方文档 <ArrowUpRight/></a>
      <small v-else>云栈 · 课程服务说明</small>
      <div class="row wrap"><button class="primary" @click="emit('ask',current.title)"><MessagesSquare/>带入对话</button><button @click="emit('ticket',current.title)"><Ticket/>转为工单</button></div>
    </article>
  </template>
</div>
</template>
<style scoped>
.guides{display:grid;gap:20px;grid-template-columns:minmax(0,1fr)}
.field{background:var(--paper);border-radius:12px;border:1px solid var(--line);display:flex;align-items:center;padding:3px 16px;color:var(--muted)}
.field input{border:0;box-shadow:none}
.field:focus-within{border-color:var(--brand)}
.list{padding-block:2px}
.list>.row+.row{border-top:1px solid var(--line)}
.article{color:var(--muted);text-align:left;border:0;flex:1;min-width:0;padding:17px 0;gap:18px;background:none}
.article span{display:block;flex:1;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;font-weight:400}
.article strong{display:block;color:var(--ink);font-size:16px;white-space:normal;margin:4px 0}
.article:hover strong,.article>svg:first-child,[aria-pressed=true]{color:var(--brand)}
article.card{padding:clamp(20px,5vw,54px)}
article h1{margin:20px 0}
article p{margin:12px 0;line-height:2;font-size:16px}
article a{display:inline-flex;align-items:center;gap:6px;margin-top:10px}
article .row{border-top:1px solid var(--line);padding-top:24px;margin-top:30px}
</style>
