<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { v4 as uuidv4 } from 'uuid'
import {defineAsyncComponent} from 'vue'
import {MessagesSquare, BookOpen, Ticket, CalendarDays, FlaskConical, Cloud, Database, Server, Boxes, Plus, RefreshCw, Search, MessageSquare, LogOut, RotateCcw, Menu, ChevronRight, Moon, Sun, CircleHelp, Sparkles, Download, ArrowUpRight, Copy, Layers, ChevronDown, ArrowUp, FileText, X} from '@lucide/vue'
import WordMark from './WordMark.vue'
import CloudArt from './CloudArt.vue'
import GuideDesk from './GuideDesk.vue'
import TicketDesk from './TicketDesk.vue'
import {apiFetch} from '@/api/auth.js'
import {articles,search as guideSearch, isDemo,standalone,demoKey,hasSecret,detectProduct,products} from '../guides.js'
const EngineeringLab=defineAsyncComponent(()=>import('./EngineeringLab.vue'))
import AppointmentPanel from './AppointmentPanel.vue'
import { fetchConversationDrafts, streamChat } from '@/api/chat.js'
import { createConversation, fetchConversations, fetchHistory } from '@/api/conversations.js'

const props = defineProps({ username:String, legacy:Boolean, userId: { type: String, required: true } })
const POINTER_KEY = 'enterprise.course-ui.active-conversation.v3.' + props.userId
const conversationId = ref('')
const messages = ref([])
const conversations = ref([])
const conversationCursor = ref(null)
const historyCursor = ref(null)
const historyBusy = ref(false)
const historyReady = ref(false)
const historyVerified = ref(false)
const serverProcessing = ref(false)
const listBusy = ref(false)
const listNotice = ref('')
const inputMessage = ref('')
const isSending = ref(false)
const isSyncing = ref(false)
const status = ref('正在读取会话……')
const draftNotice = ref('')
const storageNotice = ref('')
const drafts = ref([])
const draftsVerified = ref(false)
const verifiedAt = ref('')
const messageList = ref(null)
const appointmentBusy = ref(false)
const online = ref(isDemo || navigator.onLine)
const search = ref('')
const sidebarOpen = ref(false)

const followingLatest = ref(true)
const copyNotice = ref('')
const visibleConversations = computed(() => conversations.value.filter(item => item.title.toLowerCase().includes(search.value.trim().toLowerCase())))
const currentTitle = computed(() => conversations.value.find(item => item.conversationId === conversationId.value)?.title || '新会话')
const pendingCount = computed(() => drafts.value.filter(item => item.status === 'PENDING_CONFIRMATION').length)
function fillPrompt(text) { inputMessage.value = text; nextTick(() => document.getElementById('chat-message')?.focus()) }
function trackScroll() { const el = messageList.value; if (el) followingLatest.value = el.scrollHeight - el.scrollTop - el.clientHeight < 80 }
let copyTimer
async function copyReply(text) { clearTimeout(copyTimer);copyTimer=setTimeout(()=>copyNotice.value='',3000);try { await navigator.clipboard.writeText(text); copyNotice.value = '回复已复制。' } catch { copyNotice.value = '无法自动复制，请选中文字后复制。' } }
function wentOffline() { if(isDemo)return; online.value = false; historyVerified.value = false; draftsVerified.value = false; activeController?.abort(); status.value = '网络已断开。恢复连接后会同步结果，不会自动重发消息。' }
function wentOnline() { if(isDemo)return; online.value = true; if (!busy.value && conversationId.value) void synchronizeHistory(); else if (!conversationId.value) void initialize() }

const busy = computed(() => isSending.value || isSyncing.value || appointmentBusy.value || historyBusy.value)
const canSend = computed(() => online.value && historyReady.value && historyVerified.value && !busy.value && !serverProcessing.value)
let activeController = null
let disposed = false
let pollTimer

function savePointer() {
  try { localStorage.setItem(POINTER_KEY, conversationId.value) }
  catch { storageNotice.value = '浏览器未能保存当前会话位置；仍可从服务端会话列表选择。' }
}
async function scrollToBottom(force = false) {
  await nextTick()
  if (messageList.value && !messages.value.length) { messageList.value.scrollTop = 0; return }
  if (messageList.value && (force || followingLatest.value)) { messageList.value.scrollTop = messageList.value.scrollHeight; followingLatest.value = true }
}
async function refreshConversations(more = false) {
  if (listBusy.value) return
  listBusy.value = true
  try {
    const data = await fetchConversations(more ? conversationCursor.value : null)
    if (disposed) return
    conversations.value = more ? [...new Map([...conversations.value, ...data.items].map(item => [item.conversationId, item])).values()] : data.items
    conversationCursor.value = data.nextCursor
    listNotice.value = '按创建时间从新到旧排列。'
  } catch (error) { listNotice.value = error.message }
  finally { listBusy.value = false }
}
async function synchronizeDrafts() {
  if (isSyncing.value || !conversationId.value) return
  const id = conversationId.value
  isSyncing.value = true
  draftsVerified.value = false
  draftNotice.value = '正在查询当前会话草稿……'
  try {
    const list = await fetchConversationDrafts(id)
    if (disposed || id !== conversationId.value) return
    drafts.value = list
    draftsVerified.value = true
    verifiedAt.value = new Date().toLocaleTimeString()
    draftNotice.value = `本次查询到 ${list.length} 份草稿。`
  } catch {
    if (!disposed && id === conversationId.value) draftNotice.value = '同步失败，当前草稿状态未核实，请再次同步。'
  } finally { if (!disposed && id === conversationId.value) isSyncing.value = false }
}
async function readHistory(more = false) {
  const id = conversationId.value
  const before = more ? historyCursor.value : null
  const oldHeight = messageList.value?.scrollHeight || 0
  const data = await fetchHistory(id, before)
  if (disposed || id !== conversationId.value) return
  messages.value = more ? [...new Map([...data.messages, ...messages.value].map(item => [item.id, item])).values()] : data.messages
  historyCursor.value = data.nextCursor
  serverProcessing.value = data.processing
  historyReady.value = true
  historyVerified.value = true
  await nextTick()
  if (more && messageList.value) messageList.value.scrollTop += messageList.value.scrollHeight - oldHeight
  else await scrollToBottom()
}
async function synchronizeHistory(more = false) {
  if (busy.value || !conversationId.value) return
  historyBusy.value = true
  try {
    await readHistory(more)
    status.value = serverProcessing.value ? '后台仍在回复，将自动查询完成结果；请勿重复发送。' : '已读取会话历史。'
    await synchronizeDrafts()
  } catch (error) { historyVerified.value = false; status.value = error.message }
  finally { historyBusy.value = false }
}
async function selectConversation(id) {
  if (busy.value) return
  if (inputMessage.value.trim() && !window.confirm('切换会话将清空尚未发送的输入，继续吗？')) return
  historyBusy.value = true
  mode.value=''; copyNotice.value=''
  conversationId.value = id
  sidebarOpen.value = false
  followingLatest.value = true
  messages.value = []
  drafts.value = []
  inputMessage.value = ''
  historyReady.value = false
  historyVerified.value = false
  serverProcessing.value = false
  historyCursor.value = null
  draftsVerified.value = false
  verifiedAt.value = ''
  status.value = '正在读取此会话……'
  savePointer()
  try {
    await readHistory()
    await synchronizeDrafts()
    status.value = serverProcessing.value ? '后台仍在回复，将自动查询完成结果。' : '已读取当前会话的服务端历史和草稿。'
  } catch (error) { status.value = error.message }
  finally { historyBusy.value = false }
}
async function newChat() {
  if (busy.value) return
  if (inputMessage.value.trim() && !window.confirm('新建会话将清空尚未发送的输入，继续吗？')) return
  historyBusy.value = true
  let created
  try { created = await createConversation(uuidv4()); await refreshConversations() }
  catch (error) { status.value = error.message }
  finally { historyBusy.value = false }
  if (created) { inputMessage.value = ''; await selectConversation(created.conversationId) }
}
async function initialize() {
  if (busy.value) return
  historyBusy.value = true
  let id = ''
  try {
    try { id = localStorage.getItem(POINTER_KEY) || '' }
    catch { storageNotice.value = '浏览器会话位置无法读取，请从列表选择已有会话。' }
    const page = await fetchConversations()
    if (disposed) return
    conversations.value = page.items
    conversationCursor.value = page.nextCursor
    if (!id) id = page.items[0]?.conversationId || (await createConversation(uuidv4())).conversationId
    await refreshConversations()
  } catch (error) { status.value = error.message; id = '' }
  finally { historyBusy.value = false }
  if (id) await selectConversation(id)
}
async function sendMessage() {
  let text = inputMessage.value.trim()
  if (hasSecret(text)) {status.value='请删除凭据、密钥或连接串后再发送。';return}
  if (text && mode.value && !text.toUpperCase().includes(mode.value)) text=products[mode.value]+' · '+text
  if (!canSend.value || !text) return
  if (text.length > 2000) { status.value = '消息最多 2000 字符。'; return }
  const id = conversationId.value
  copyNotice.value=''
  followingLatest.value = true
  isSending.value = true
  inputMessage.value = ''
  messages.value.push({ id: uuidv4(), role: 'user', content: text, sources: [], state: 'complete' })
  messages.value.push({ id: uuidv4(), role: 'assistant', content: '', sources: [], state: 'streaming' })
  const bot = messages.value.at(-1)
  activeController = new AbortController()
  status.value = '正在查询资料…'
  scrollToBottom()
  try {
    const result = await streamChat({ conversationId: id, message: text, signal: activeController.signal,
      onEvent(name, data) {
        if (disposed || conversationId.value !== id) return
        if (name === 'token') {
          if (bot.content.length + data.text.length > 200000) throw new Error('回复过长，接收已中断。')
          bot.content += data.text
          scrollToBottom()
        }
        if (name === 'sources') bot.sources = data.sources
        if (name === 'status' && typeof data.message === 'string') status.value = data.message
      },
    })
    if (disposed) return
    bot.content = result.reply
    bot.sources = result.sources
    bot.state = 'complete'
    status.value = '回复已完成并保存到服务端。'
  } catch (error) {
    if (disposed) return
    bot.state = 'interrupted'
    status.value = error.message || '网络请求失败。'
  } finally {
    activeController = null
    if (!disposed) {
      try {
        await readHistory()
        if (serverProcessing.value) status.value = '连接已结束，后台仍在处理。正在定期同步历史，请勿重复提交。'
      } catch { historyVerified.value = false; status.value += ' 历史同步失败，请手动同步后再继续。' }
      await synchronizeDrafts()
      await refreshConversations()
      isSending.value = false
    }
  }
}
function onInputKey(event) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing && event.keyCode !== 229) {
    event.preventDefault()
    sendMessage()
  }
}
onMounted(() => {
  window.addEventListener('offline', wentOffline)
  window.addEventListener('online', wentOnline)
  initialize()
  pollTimer = setInterval(() => {
    if (online.value && !document.hidden && (serverProcessing.value || !historyVerified.value) && conversationId.value && !busy.value) synchronizeHistory()
  }, 5000)
})
onBeforeUnmount(() => {
  disposed = true
  window.removeEventListener('offline', wentOffline)
  window.removeEventListener('online', wentOnline)
  activeController?.abort()
  clearInterval(pollTimer);clearTimeout(copyTimer)
})
const emit = defineEmits(['logout','import'])
const tabs = [
  {id:'chat',name:'智能咨询',icon:MessagesSquare},
  {id:'guides',name:'知识库',icon:BookOpen},
  {id:'tickets',name:'支持工单',icon:Ticket},
  {id:'booking',name:'顾问预约',icon:CalendarDays},
  ...isDemo ? [] : [{id:'lab',name:'AI 工程实验室',icon:FlaskConical}],
]
const page=ref('chat'), selectedGuide=ref(null), ticketSeed=ref(null)
const drawer=ref(null), command=ref(null), keyword=ref(''), help=ref(null)
const shortcut=/Mac|iPhone|iPad/.test(navigator.platform)?'⌘ K':'Ctrl K'
const mode=ref(''), round=ref(0), submitted=ref(0), night=ref(false), feedback=ref('')
const prompts = [
 ['OCI 云基础设施','OCI 控制台找不到计算实例，应该怎么排查？',Cloud,'sky','OCI'],
 ['Oracle Database','连接时遇到 ORA-12514，如何解决？',Database,'violet','DATABASE'],
 ['MySQL','登录报错 1045，应该检查什么？',Server,'aqua','MYSQL'],
 ['Fusion Cloud','在哪里查看计划流程的输出？',Boxes,'amber','FUSION'],
 ['OCI 云基础设施','如何定位 OCI 账单费用突然增加的原因？',Cloud,'sky','OCI'],
 ['Oracle Database','ORA-12154 提示别名无法解析，怎么办？',Database,'violet','DATABASE'],
 ['MySQL','MySQL 报错 2003，连接被拒绝怎么办？',Server,'aqua','MYSQL'],
 ['Fusion Cloud','Fusion 计划流程缺少 Output 时怎么办？',Boxes,'amber','FUSION'],
]
const quickPrompts=computed(()=>prompts.slice(round.value*4,round.value*4+4))
const frequent = ['OCI 控制台无法登录','OCI 账单费用突然增加','如何登记本地工单','确认顾问预约'].map(title=>articles.find(a=>a.title===title)).filter(Boolean)
const navTitle=computed(()=>tabs.find(t=>t.id===page.value)?.name)
const matched=computed(()=>guideSearch(keyword.value).slice(0,6))
const matchChats=computed(()=>conversations.value.filter(c=>c.title.toLowerCase().includes(keyword.value.trim().toLowerCase())).slice(0,3))
function openSearch() { keyword.value='';command.value.showModal();nextTick(()=>command.value.querySelector('input').focus()) }
function keyboard(event) {
  if ((event.metaKey||event.ctrlKey) && event.key.toLowerCase()==='k') {
    event.preventDefault();if (!help.value?.open) openSearch()
  }
  if(event.key==='Escape')sidebarOpen.value=false
}
function go(id) {
  page.value=id; sidebarOpen.value=false; command.value?.close?.()
  if(id==='chat') nextTick(()=>{if(followingLatest.value) scrollToBottom()})
}
function guide(article) {selectedGuide.value={article};go('guides');nextTick(()=>{drawer.value.scrollTop=0})}
function ask(text,product='') {
  if(inputMessage.value.trim() && inputMessage.value!==text && !window.confirm('替换当前尚未发送的问题？'))return
  go('chat');mode.value=product;fillPrompt(text)
}
function ticket(text) {
  if(!text)text=currentTitle.value
  ticketSeed.value={product:detectProduct(text),title:text.slice(0,120),description:text.slice(0,1500)}
  go('tickets')
}
function original(index) {return messages.value.slice(0,index).reverse().find(m=>m.role==='user')?.content}
function related(src) {
  return articles.find(a=>a.source.split('/').pop()===src.source.split('/').pop() && (src.text.includes(a.title)||src.text.includes(a.body)))
}
function toggleTheme() {
  night.value=!night.value
  try{localStorage.setItem('cloudstack.theme',night.value?'night':'day')}catch{}
}
function reset() {
  if(!window.confirm('清除本浏览器的演示会话、工单、收藏和预约，恢复示例数据？'))return
  try {
    for(const k of [demoKey,POINTER_KEY,'cloudstack.favourites.'+props.userId])localStorage.removeItem(k)
    for(const c of conversations.value)sessionStorage.removeItem('enterprise.course-ui.appointment.pending.'+c.conversationId)
    sessionStorage.removeItem('enterprise.ticket.pending.'+props.userId)
    location.reload()
  } catch {feedback.value='浏览器未允许清除本地存储。'}
}
function exitDemo(){location.hash='';location.reload()}
function download() {
  const data=messages.value.map(m=>(m.role==='user'?'我':'技术助手')+'：'+m.content+
    m.sources.map(s=>'\n参考：'+s.source+'\n'+s.text).join('')).join('\n\n')
  const href=URL.createObjectURL(new Blob([data],{type:'text/plain;charset=utf-8'}))
  const a=document.createElement('a');a.href=href;a.download='support-conversation.txt';a.click()
  setTimeout(()=>URL.revokeObjectURL(href),500)
}
async function countTickets() {
  try {
    const response=await apiFetch('/api/support-tickets?status=SUBMITTED&limit=100',{signal:AbortSignal.timeout(12000)})
    if(response.ok) submitted.value=(await response.json()).length
  } catch {submitted.value=0}
}
onMounted(()=>{
  window.addEventListener('keydown',keyboard)
  try{night.value=localStorage.getItem('cloudstack.theme')==='night'}catch{}
  countTickets()
})
onBeforeUnmount(()=>window.removeEventListener('keydown',keyboard))
</script>
<template>
<div class="shell" :data-theme="night?'dark':'light'" :class="{expanded:sidebarOpen}">
 <button v-if="sidebarOpen" class="shade" aria-label="关闭侧栏" @click="sidebarOpen=false"></button>
 <aside class="rail">
   <WordMark/>
   <button class="primary new" :disabled="busy" @click="go('chat');newChat()"><Plus/>新建会话</button>
   <nav aria-label="服务导航">
     <button v-for="tab in tabs" :key="tab.id" :aria-current="page===tab.id?'page':undefined" @click="go(tab.id)">
       <component :is="tab.icon"/>{{tab.name}}
       <span v-if="tab.id==='booking' && (pendingCount||appointmentBusy)" class="counter">{{pendingCount||'!'}}</span>
       <span v-if="tab.id==='tickets' && submitted" class="counter" title="已提交工单">{{submitted>=100?'99+':submitted}}</span>
     </button>
   </nav>
   <div class="recents row spread">最近会话<button class="icon" :disabled="listBusy||busy" aria-label="刷新会话列表" title="刷新会话列表" @click="refreshConversations(false)"><RefreshCw :size="14"/></button></div>
   <label class="rail-search"><Search :size="15"/><input type="search" v-model="search" placeholder="搜索会话" aria-label="搜索已加载会话"></label>
   <div class="history">
     <button class="conversation-choice" v-for="c in visibleConversations" :key="c.conversationId" :title="c.title" :disabled="busy" :class="{here:c.conversationId===conversationId && messages.length && page==='chat'}" @click="go('chat');selectConversation(c.conversationId)"><MessageSquare :size="15"/><span>{{c.title}}</span></button>
     <p v-if="search && !visibleConversations.length">已加载的会话中没有匹配项。</p>
     <button v-if="conversationCursor" :disabled="listBusy" @click="refreshConversations(true)">更早的会话</button>
     <p v-if="listNotice && listNotice!=='按创建时间从新到旧排列。'">{{listNotice}}</p>
   </div>
   <button v-if="legacy" @click="emit('import')">导入本浏览器旧会话</button>
   <div class="profile row"><span class="avatar">{{isDemo?'访':username?.slice(0,1)?.toUpperCase()}}</span><div><b>{{ username }}</b><small>{{ isDemo?'本地工作区':'个人工作区' }}</small></div>
     <button v-if="!isDemo" class="icon" title="退出登录" aria-label="退出登录" @click="emit('logout')"><LogOut/></button>
     <button v-else class="icon" title="重置演示" aria-label="重置演示" @click="reset"><RotateCcw/></button>
   </div>
 </aside>
 <main class="work">
  <header class="bar row">
    <button class="icon mobile" aria-label="打开导航" :aria-expanded="sidebarOpen" @click="sidebarOpen=true"><Menu/></button>
    <span class="crumb">服务工作台 <ChevronRight :size="15"/></span><strong>{{navTitle}}</strong>
    <div class="bar-actions row">
      <button class="cmd" aria-label="全局搜索" @click="openSearch"><Search :size="16"/><span>搜索</span><kbd>{{shortcut}}</kbd></button>
      <span class="indicator" :class="{offline:!online}"><i></i>{{isDemo?'本地演示':online?'已连接':'离线'}}</span>
      <button class="icon" :aria-label="night?'浅色模式':'深色模式'" :title="night?'浅色模式':'深色模式'" @click="toggleTheme"><Sun v-if="night"/><Moon v-else/></button>
      <button class="icon" aria-label="使用帮助" title="使用帮助" @click="help.showModal()"><CircleHelp/></button>
    </div>
  </header>
  <div v-if="feedback||storageNotice" class="warning" role="alert">{{feedback||storageNotice}} <button @click="feedback='';storageNotice=''">知道了</button></div>
  <section v-show="page==='chat'" class="chat" :class="{home:!messages.length}">
    <div v-if="!messages.length" class="hero">
      <CloudArt/>
      <div class="hero-copy">
        <div class="eyebrow"><Sparkles :size="17"/> Oracle 技术支持助手</div>
        <h1>你好，有什么可以帮你？</h1>
        <p>查阅产品文档，排查技术问题，跟进支持请求。</p>
      </div>
    </div>
    <div v-if="messages.length" class="chat-top row">
      <h2>{{currentTitle}}</h2>
      <button class="icon" title="同步聊天历史" aria-label="同步聊天历史" :disabled="busy" @click="synchronizeHistory()"><RefreshCw/></button>
      <button class="icon" title="导出对话" aria-label="导出对话" @click="download"><Download/></button>
    </div>
    <div v-show="messages.length" ref="messageList" class="message-list" @scroll.passive="trackScroll">
      <button v-if="historyCursor" :disabled="busy" @click="synchronizeHistory(true)">加载更早消息</button>
      <article v-for="(m,i) in messages" :key="m.id" :class="m.role==='user'?'user-message':'bot-message'">
        <div class="message-by row" v-if="m.role==='assistant'"><span class="mini"><Sparkles :size="17"/></span>云栈助手<small v-if="isDemo">本地检索</small></div>
        <div class="message-text">{{m.content || (m.state==='interrupted'?'回复已中断':'正在整理资料…')}}</div>
        <details class="sources" v-if="m.sources?.length">
          <summary>参考资料 · {{m.sources.length}}</summary>
          <div v-for="s in m.sources" :key="s.source+s.index">
            <strong>{{s.source}} · {{s.index+1}}</strong><p>{{s.text}}</p>
            <button v-if="related(s)" @click="guide(related(s))">查看完整指南 <ArrowUpRight/></button>
          </div>
        </details>
        <div v-if="m.role==='assistant'&&m.state==='complete'" class="row tools wrap">
          <button @click="copyReply(m.content)"><Copy/>复制</button>
          <button @click="ticket(original(i))"><Ticket/>转为工单</button>
          <button @click="go('booking')"><CalendarDays/>预约顾问</button>
        </div>
      </article>
    </div>
    <div class="compose-area">
      <button v-if="!followingLatest&&messages.length" class="latest" @click="scrollToBottom(true)">回到最新消息 ↓</button>
      <div v-if="!online || !historyVerified || serverProcessing || isSending || /失败|中断|已停止|过长|最多|请删除/.test(status)" class="state row" :role="online?'status':'alert'">
        {{online?status:'网络已断开。恢复后会同步历史，不会重发。'}}
        <button v-if="!historyVerified && online" :disabled="busy" @click="conversationId?synchronizeHistory():initialize()">同步聊天历史</button>
        <button v-if="isSending" @click="activeController?.abort()">停止接收</button>
      </div>
      <button v-if="appointmentBusy||pendingCount" class="state" @click="go('booking')">查看待处理的顾问预约 →</button>
      <div v-if="copyNotice" class="state" role="status">{{copyNotice}}</div>
      <form class="composer" @submit.prevent="sendMessage">
        <textarea id="chat-message" v-model="inputMessage" :disabled="!canSend" aria-label="描述你的需求" placeholder="描述遇到的问题，或输入错误码，例如 ORA-12514…" maxlength="2000" @keydown="onInputKey" rows="2"></textarea>
        <div class="row compose-bar">
          <label class="product-picker"><Layers :size="16"/><select aria-label="选择咨询产品" v-model="mode">
            <option value="">自动识别产品</option>
            <option v-for="p in prompts.slice(0,4)" :key="p[4]" :value="p[4]">{{p[0]}}</option>
          </select><ChevronDown :size="14"/></label>
          <span class="send-tip">{{inputMessage?inputMessage.length+' / 2000':'Enter 发送 · Shift + Enter 换行'}}</span>
          <button type="submit" class="primary send" :disabled="!canSend||!inputMessage.trim()" aria-label="发送消息"><ArrowUp :size="22"/></button>
        </div>
      </form>
    </div>
    <template v-if="!messages.length">
      <div class="section-title row spread"><h2>从常见问题开始</h2><button class="flat" @click="round=1-round"><RefreshCw :size="15"/>换一批</button></div>
      <div class="quick-prompts">
        <button v-for="p in quickPrompts" :key="p[1]" @click="ask(p[1],p[4])">
          <span class="product-icon" :class="p[3]"><component :is="p[2]" :size="22" /></span>
          <strong>{{p[0]}}</strong><span>{{p[1]}}</span><ArrowUpRight class="tip" :size="16"/>
        </button>
      </div>
      <div class="section-title row spread"><h2>推荐指南</h2><button class="flat" @click="guide(null)">全部知识库 <ChevronRight :size="15"/></button></div>
      <div class="guide-links">
        <button v-for="a in frequent" :key="a.id" @click="guide(a)"><FileText/>{{a.title}}<ChevronRight :size="15"/></button>
      </div>
    </template>
    <footer>{{isDemo?'本地检索 · 数据仅保存在此浏览器':'AI 回复请结合原始文档核实'}} · 独立课程项目，请勿输入凭据</footer>
  </section>
  <section class="pane" ref="drawer" v-show="page==='guides'"><GuideDesk :user-id="userId" :selected="selectedGuide" @ask="ask" @ticket="ticket" @back="selectedGuide=null"/></section>
  <section class="pane" v-show="page==='tickets'"><TicketDesk :active="page==='tickets'" :user-id="userId" :seed="ticketSeed" @changed="countTickets"/></section>
  <section class="pane" v-show="page==='booking'">
    <AppointmentPanel v-if="historyReady" :key="conversationId" :conversation-id="conversationId" :drafts="drafts" :verified="draftsVerified" :verified-at="verifiedAt" :notice="draftNotice" :synchronize="synchronizeDrafts" :blocked="!online||isSending||historyBusy||isSyncing||!historyVerified||serverProcessing" @busy="appointmentBusy=$event"/>
    <p v-else>需要先载入会话。<button @click="go('chat')">查看连接状态</button></p>
  </section>
  <section class="pane" v-if="page==='lab' && !isDemo"><EngineeringLab :user-id="userId"/></section>
 </main>
 <dialog ref="command" class="palette" @click.self="command.close()">
   <div class="modal-content">
    <div class="row"><Search/><input v-model="keyword" placeholder="搜索指南、错误码或会话…" aria-label="搜索指南或会话" maxlength="200" @keydown.enter="matched.length?guide(matched[0]):null"/><button class="icon" aria-label="关闭搜索" @click="command.close()"><X/></button></div>
    <small>知识库</small><button v-for="a in matched" :key="a.id" @click="guide(a)"><BookOpen/>{{a.title}}</button>
    <small v-if="matchChats.length">已加载的会话</small><button v-for="c in matchChats" :key="c.conversationId" :disabled="busy" @click="go('chat');selectConversation(c.conversationId)"><MessageSquare/>{{c.title}}</button>
    <p v-if="!matched.length&&!matchChats.length">没有匹配项，请尝试更短的词语。</p>
   </div>
 </dialog>
 <dialog ref="help" @click.self="help.close()">
   <div class="modal-content">
    <div class="row spread"><h2>使用云栈支持台</h2><button class="icon" aria-label="关闭帮助" @click="help.close()"><X/></button></div>
    <p>输入产品名称或错误码，从回答中的参考资料查证。按 Ctrl / ⌘ + K 可随时查找指南和已加载的会话。</p>
    <p>点击“转为工单”带入问题。先保存草稿，再核对提交。预约按墨尔本时间显示，需在对应会话中再次确认。</p>
    <p v-if="isDemo">演示使用本地文档检索，不调用云模型。会话和工单保存在此浏览器。点击侧栏底部的重置按钮可恢复示例。</p>
    <p>这是独立的行业实训作品。工单和预约不会发送至 Oracle，也不代表官方合作或服务承诺。</p>
    <button v-if="isDemo && !standalone" @click="exitDemo">返回账号登录</button>
   </div>
 </dialog>
</div>
</template>
