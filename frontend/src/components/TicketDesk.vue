<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import { v4 as uuid } from 'uuid'
import {
  Archive, ArrowLeft, Check, ChevronRight, CircleAlert, Cloud, Copy, Database,
  FileText, HardDrive, Layers3, MessageSquarePlus, Plus, RefreshCw, Search,
  Send, ShieldCheck, TicketCheck, X
} from '@lucide/vue'
import { apiFetch } from '@/api/auth.js'
import { hasSecret } from '@/guides.js'

const props = defineProps({
  active: Boolean,
  seed: { type: Object, default: null },
  userId: { type: String, default: '' }
})
const emit = defineEmits(['changed'])
const base = '/api/support-tickets'
const pageSize = 12
const products = { OCI: 'Oracle Cloud Infrastructure', DATABASE: 'Oracle Database', MYSQL: 'MySQL', FUSION: 'Fusion Applications' }
const icons = { OCI: Cloud, DATABASE: Database, MYSQL: HardDrive, FUSION: Layers3 }
const categories = { ACCESS: '访问问题', CONFIGURATION: '配置问题', BILLING: '账单咨询', INCIDENT: '故障报告' }
const prompts = {
  ACCESS: '说明登录方式、错误码和影响范围。请勿提供账号密码、验证码或密钥。',
  CONFIGURATION: '说明测试环境、版本、预期结果与复现步骤。请移除连接串和内部地址。',
  BILLING: '说明账单周期、产品和异常费用类型。请勿填写支付信息或完整发票。',
  INCIDENT: '说明开始时间、受影响的服务、现象和报错。请仅使用脱敏的演示数据。'
}
const incident = /生产.{0,10}(中断|故障|宕机|不可用|泄露)|数据泄露|outage|breach/i
function detectCategory(text) {
  if (incident.test(text)) return 'INCIDENT'
  if (/账单|费用|计费|发票|预算|扣费|billing/i.test(text)) return 'BILLING'
  if (/登录|权限|认证|访问|\b1045\b|access denied/i.test(text)) return 'ACCESS'
  return 'CONFIGURATION'
}
const impacts = { LOW: '低 · 一般咨询', MEDIUM: '中 · 部分功能受影响', HIGH: '高 · 需要人工关注' }
const states = { DRAFT: '草稿', SUBMITTED: '已提交', CLOSED: '已关闭' }
const events = { CREATED: '已保存草稿', SUBMITTED: '已提交至本地服务台', FOLLOWUP: '已追加说明', CLOSED: '已关闭工单' }
const actions = { submit: '确认提交', close: '确认关闭', followups: '确认追加' }
const labels = { create: '草稿已保存，请核对后再提交。', submit: '工单已提交到本地服务台。', close: '工单已关闭，记录已保留。', followups: '已追加说明。' }
const clock = new Intl.DateTimeFormat('zh-CN', { month: '2-digit', day: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false })
const format = value => clock.format(new Date(value))
const formDefaults = () => ({ product: 'OCI', category: 'ACCESS', impact: 'MEDIUM', title: '', description: '' })
const mode = ref('list'), rows = ref([]), selected = ref(null)
const heading = ref(null), titleField = ref(null), cancelButton = ref(null)
const filter = ref(''), query = ref(''), more = ref(false)
const loading = ref(false), writing = ref(false), stale = ref(false)
const notice = ref(''), error = ref(''), confirm = ref('')
const form = ref(formDefaults()), notes = ref({}), queuedSeed = ref(null)
const urgent = computed(() => form.value.impact === 'HIGH' || form.value.category === 'INCIDENT' ||
  incident.test(form.value.title + ' ' + form.value.description))
const dirty = computed(() => JSON.stringify(form.value) !== JSON.stringify(formDefaults()))
const note = computed({
  get: () => notes.value[selected.value?.ticketId] || '',
  set: value => { notes.value[selected.value.ticketId] = value }
})
const pending = ref(null)
const locked = computed(() => writing.value || !!pending.value)
const storageKey = props.userId && 'enterprise.ticket.pending.' + props.userId
let controller, timer, disposed = false, readNumber = 0
function verify(row) {
  if (!row || row.scope !== 'LOCAL_COURSE_DEMO' || !Object.hasOwn(states, row.status) ||
      !Object.hasOwn(products, row.product) || !Object.hasOwn(categories, row.category) || !Object.hasOwn(impacts, row.impact) ||
      !['ticketId', 'requestId', 'title', 'description'].every(k => typeof row[k] === 'string' && row[k]) ||
      ![row.createdAt, row.updatedAt].every(t => Number.isFinite(Date.parse(t))) ||
      !Array.isArray(row.timeline) || !row.timeline.every(e => Object.hasOwn(events, e.type) && Number.isFinite(Date.parse(e.at)))) {
    throw new Error('工单数据无法核实。')
  }
  return row
}
async function request(path, body, signal) {
  const response = await apiFetch(base + path, {
    signal: signal || AbortSignal.timeout(20000), cache: 'no-store', method: body ? 'POST' : 'GET',
    ...(body ? { headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) } : {})
  })
  if (!response.ok) {
    const messages = { 400: '请核实内容、字段长度和脱敏情况。', 401: '请重新登录。', 403: '安全校验过期，请刷新。', 404: '当前账号下未找到工单。', 409: '工单状态或内容已变化，请刷新后核实。' }
    const message = messages[response.status] || '暂时无法连接工单服务。'
    throw Object.assign(new Error(message), { status: response.status })
  }
  return response.json()
}
function endRead() {
  clearTimeout(timer)
  ++readNumber
  controller?.abort()
  loading.value = false
}
async function read(action) {
  if (!props.active || writing.value || disposed) return
  endRead()
  const current = readNumber
  const currentController = new AbortController()
  controller = currentController
  const deadline = setTimeout(() => currentController.abort(), 20000)
  loading.value = true
  error.value = ''
  confirm.value = ''
  try {
    const apply = await action(controller.signal)
    if (current === readNumber) apply()
  } catch (e) {
    if (current === readNumber) {
      stale.value = true
      error.value = e.status ? e.message : '无法核实最新数据，请检查网络后刷新。'
    }
  } finally {
    clearTimeout(deadline)
    if (current === readNumber) loading.value = false
  }
}
function list(append = false) {
  if (hasSecret(query.value)) {
    error.value = '请移除凭据和连接串后再搜索。'
    loading.value = false
    return
  }
  const params = new URLSearchParams({ limit: pageSize })
  if (query.value.trim()) params.set('q', query.value.trim())
  if (filter.value) params.set('status', filter.value)
  if (append) params.set('before', rows.value.at(-1).ticketId)
  return read(async signal => {
    const incoming = (await request('?' + params, null, signal)).map(verify)
    return () => {
      rows.value = append ? [...rows.value, ...incoming] : incoming
      more.value = incoming.length === pageSize
      stale.value = false
    }
  })
}
function search(delay = 0) {
  endRead()
  rows.value = []
  more.value = false
  notice.value = ''
  if (delay) {
    loading.value = true
    timer = setTimeout(() => list(), delay)
  } else list()
}
function detail(row) {
  const path = '/' + encodeURIComponent(row.ticketId)
  return read(async signal => {
    const ticket = verify(await request(path, null, signal))
    if (ticket.ticketId !== row.ticketId) throw new Error()
    return () => {
      selected.value = ticket
      stale.value = false
    }
  })
}
function refresh() {
  if (mode.value === 'list') list()
  else if (selected.value) detail(selected.value)
}
function show(view, row = null) {
  endRead()
  mode.value = view
  selected.value = row
  notice.value = error.value = confirm.value = ''
  stale.value = false
  nextTick(() => {
    if (props.active) (view === 'form' ? titleField : heading).value?.focus()
  })
  if (view !== 'form') refresh()
}
function prefill(data) {
  if (dirty.value) {
    queuedSeed.value = data
  } else {
    const title = String(data.title || '').slice(0, 120)
    const description = String(data.description || '').slice(0, 1500)
    form.value = {
      ...formDefaults(), title, description, category: detectCategory(title + ' ' + description),
      product: Object.hasOwn(products, data.product) ? data.product : 'OCI'
    }
    queuedSeed.value = null
  }
  show('form')
}
let reviewTrigger
function cancelReview() {
  if (!confirm.value) return
  confirm.value = ''
  nextTick(() => reviewTrigger?.focus())
}
function review(action, trigger) {
  error.value = notice.value = ''
  if (action === 'followups' && (!note.value.trim() || hasSecret(note.value))) {
    error.value = '请补充问题详情，并移除密钥、密码和连接串。'
    return
  }
  reviewTrigger = trigger
  confirm.value = action
  nextTick(() => cancelButton.value?.focus())
}

// Retain the exact idempotency key only for unresolved requests; never auto-replay a write.
function journal(op) {
  pending.value = op
  if (!storageKey) return
  try {
    if (op) sessionStorage.setItem(storageKey, JSON.stringify(op))
    else sessionStorage.removeItem(storageKey)
  } catch { /* In-memory retry remains available if session storage is disabled. */ }
}
function matches(op, row) {
  if (op.action === 'create') return Object.entries(op.body).every(([key, value]) => row[key] === value)
  if (row.ticketId !== op.id) return false
  if (op.action === 'followups') return row.timeline.some(e => e.type === 'FOLLOWUP' && e.requestId === op.body.requestId && e.message === op.body.message)
  if (op.action === 'close') return row.status === 'CLOSED'
  return row.status === 'SUBMITTED' || row.timeline.some(e => e.type === 'SUBMITTED')
}
function finish(op, row) {
  if (op.action === 'create') form.value = formDefaults()
  if (op.action === 'followups') delete notes.value[op.id]
  journal(null)
  selected.value = row
  mode.value = 'detail'
  confirm.value = error.value = ''
  stale.value = false
  notice.value = row.status === 'CLOSED' ? labels.close : op.action === 'create' && row.status !== 'DRAFT' ? '已核实原工单状态。' : labels[op.action]
  emit('changed')
  nextTick(() => { if (props.active) heading.value?.focus() })
}
function reconcile() {
  const op = pending.value
  if (!op) return
  read(async signal => {
    const result = await request(op.id ? '/' + encodeURIComponent(op.id) : '?limit=100', null, signal)
    const row = op.id ? verify(result) : result.map(verify).find(t => matches(op, t))
    return () => {
      if (row && matches(op, row)) finish(op, row)
      else if (row?.status === 'CLOSED') {
        journal(null)
        selected.value = row
        mode.value = 'detail'
        notice.value = '工单已关闭，未找到本次操作记录。'
      } else {
        notice.value = '暂未查到对应结果。如需重试，将沿用同一请求编号。'
      }
    }
  })
}
async function commit(op) {
  if (writing.value || loading.value || !props.active || disposed) return
  if (!Object.hasOwn(labels, op.action)) return
  const path = op.action === 'create' ? '' : '/' + encodeURIComponent(op.id) + '/' + op.action
  writing.value = true
  journal(op)
  error.value = notice.value = confirm.value = ''
  try {
    const ticket = verify(await request(path, op.body))
    if (disposed) return
    if (!matches(op, ticket)) throw new Error()
    finish(op, ticket)
  } catch (e) {
    if (disposed) return
    if ([400, 401, 403, 404, 409].includes(e.status)) {
      journal(null)
      error.value = e.message
      stale.value = op.action !== 'create'
    } else error.value = '操作结果暂不明确，请先核实。'
  } finally { writing.value = false }
}
function save() {
  if (locked.value) return
  const title = form.value.title.trim(), description = form.value.description.trim()
  if (!title || !description || hasSecret(title + '\n' + description)) {
    error.value = '请填写完整标题和描述，移除密钥、密码和连接串。'
    return
  }
  commit({ action: 'create', body: { ...form.value, title, description, requestId: uuid() } })
}
function submit() {
  if (locked.value || stale.value || !confirm.value) return
  const body = { confirmed: true }
  if (confirm.value === 'followups') Object.assign(body, { message: note.value.trim(), requestId: uuid() })
  commit({ id: selected.value.ticketId, action: confirm.value, body })
}
async function copyId() {
  const id = selected.value.ticketId
  try {
    await navigator.clipboard.writeText(id)
    if (selected.value?.ticketId === id) notice.value = '工单编号已复制。'
  } catch { error.value = '请手动选中工单编号复制。' }
}
function validOperation(op) {
  const text = (v, max) => typeof v === 'string' && v.trim() && v.length <= max && !hasSecret(v)
  const key = v => typeof v === 'string' && /^[a-zA-Z0-9-]{8,64}$/.test(v)
  if (!op?.body || !Object.hasOwn(labels, op.action)) return false
  const b = op.body
  if (op.action === 'create') return !op.id && key(b.requestId) && text(b.title, 120) && text(b.description, 1500)
    && Object.hasOwn(products, b.product) && Object.hasOwn(categories, b.category) && Object.hasOwn(impacts, b.impact)
  if (!key(op.id) || b.confirmed !== true) return false
  return op.action !== 'followups' || (key(b.requestId) && text(b.message, 1000))
}
if (storageKey) {
  try {
    const op = JSON.parse(sessionStorage.getItem(storageKey) || 'null')
    if (validOperation(op)) {
      pending.value = op
      if (op.action === 'create') {
        const { requestId, ...fields } = op.body
        form.value = fields
        mode.value = 'form'
      } else if (op.action === 'followups') notes.value[op.id] = op.body.message
    }
  } catch { /* An unreadable journal cannot trigger a write. */ }
}
watch(() => props.seed, value => {
  if (!value) return
  if (locked.value || !props.active) queuedSeed.value = value
  else prefill(value)
}, { immediate: true })
watch(() => props.active, active => {
  if (!active) { endRead(); confirm.value = ''; return }
  if (writing.value) return
  if (pending.value) reconcile()
  else if (queuedSeed.value) prefill(queuedSeed.value)
  else refresh()
}, { immediate: true })
onBeforeUnmount(() => { disposed = true; endRead() })
</script>
<template>
  <section class="desk" aria-label="支持工单" @keydown.esc="cancelReview">
    <button v-if="mode !== 'list'" class="desk-back" :disabled="locked" @click="show('list')">
      <ArrowLeft :size="16" /> 返回工单列表
    </button>
    <header class="desk-header">
      <div>
        <h1 ref="heading" tabindex="-1">{{ { list: '我的工单', form: '新建工单', detail: '工单详情' }[mode] }}</h1>
        <p class="muted">工单仅在本地服务台流转，不会发送至 Oracle 官方支持。</p>
      </div>
      <div class="row">
        <button v-if="mode !== 'form'" class="icon" aria-label="刷新工单" title="刷新工单" :disabled="locked || loading" @click="refresh">
          <RefreshCw :size="17" />
        </button>
        <button v-if="mode === 'list'" class="primary" :disabled="locked" @click="show('form')">
          <Plus :size="17" />{{ dirty ? '继续填写' : '新建工单' }}
        </button>
      </div>
    </header>
    <div class="desk-status" aria-live="polite">
      <p v-if="error" role="alert" class="desk-error"><CircleAlert :size="16" />{{ error }}</p>
      <p v-else-if="notice" class="desk-note">{{ notice }}</p>
      <p v-else-if="loading" class="muted">正在同步工单…</p>
      <p v-else-if="writing" class="muted">正在保存，请稍候…</p>
    </div>
    <div v-if="pending && !writing" class="card desk-pending">
      <strong>上次操作仍待核实</strong>
      <p>请先同步记录，避免重复操作。重试会沿用原请求与内容。</p>
      <span>{{ pending.body.title || pending.id }} · {{ { create:'保存草稿', close:'关闭工单', submit:'提交工单', followups:'追加说明' }[pending.action] }}</span>
      <p v-if="pending.body.message">{{ pending.body.message }}</p>
      <div class="desk-actions">
        <button :disabled="loading" @click="reconcile">核实结果</button>
        <button class="primary" :disabled="loading" @click="commit(pending)">重试原请求</button>
      </div>
    </div>
    <template v-if="mode === 'list'">
      <div class="card desk-table">
        <div class="desk-filter">
          <div class="desk-search">
            <Search :size="17" />
            <input v-model="query" type="search" maxlength="100" aria-label="搜索工单" placeholder="搜索编号、标题或描述" @input="search(250)" @keydown.enter="search()" />
          </div>
          <select v-model="filter" aria-label="按工单状态筛选" @change="search()">
            <option value="">全部状态</option>
            <option v-for="(label,key) in states" :key="key" :value="key">{{ label }}</option>
          </select>
        </div>
        <div v-if="rows.length" class="desk-results">
          <button v-for="row in rows" :key="row.ticketId" class="desk-row" :disabled="locked" @click="show('detail', row)">
            <span class="desk-product"><component :is="icons[row.product]" :size="21" /></span>
            <span class="desk-summary">
              <strong>{{ row.title }}</strong>
              <span class="muted">{{ row.product === 'OCI' ? 'OCI' : products[row.product] }} · {{ categories[row.category] }}</span>
            </span>
            <span :class="['desk-badge', row.status]">{{ states[row.status] }}</span>
            <time class="muted" :datetime="row.updatedAt">{{ format(row.updatedAt) }}</time>
            <ChevronRight class="muted" :size="17" />
          </button>
          <button v-if="more" class="desk-more" :disabled="loading || locked" @click="list(true)">加载更多工单</button>
        </div>
        <div v-else-if="!loading && !error" class="desk-empty">
          <span class="desk-product"><TicketCheck :size="27" /></span>
          <h2>{{ query || filter ? '没有符合条件的工单' : '还没有工单' }}</h2>
          <p class="muted">{{ query || filter ? '试试其他关键词或清除筛选。' : '遇到产品问题时，可以在这里记录现象、补充说明并查看进度。' }}</p>
          <button v-if="query || filter" @click="query = filter = ''; search()">清除筛选</button>
          <button v-else :disabled="locked" @click="show('form')">{{ dirty ? '继续填写工单' : '创建第一张工单' }}</button>
        </div>
      </div>
    </template>
    <form v-else-if="mode === 'form'" class="card desk-form" @submit.prevent="save">
      <div v-if="queuedSeed" class="desk-seed">
        <span>保留了未保存的内容。是否替换为新问题？</span>
        <button type="button" :disabled="locked" @click="form = formDefaults(); prefill(queuedSeed)">替换内容</button>
        <button type="button" :disabled="locked" @click="queuedSeed = null">保留原文</button>
      </div>
      <fieldset :disabled="locked">
        <div class="desk-fields">
          <label>产品线<select v-model="form.product">
            <option v-for="(label, key) in products" :key="key" :value="key">{{ label }}</option>
          </select></label>
          <label>问题类别<select v-model="form.category">
            <option v-for="(label, key) in categories" :key="key" :value="key">{{ label }}</option>
          </select></label>
          <label>影响程度<select v-model="form.impact">
            <option v-for="(label, key) in impacts" :key="key" :value="key">{{ label }}</option>
          </select></label>
        </div>
        <p v-if="urgent" class="desk-error">
          <CircleAlert :size="16" />真实生产故障请立即联系贵司值班团队和官方支持。本地工单不触发告警。
        </p>
        <label>问题标题<input ref="titleField" v-model="form.title" maxlength="120" required placeholder="例如：测试环境无法访问控制台" /></label>
        <label>问题描述<textarea v-model="form.description" maxlength="1500" required rows="7" :placeholder="prompts[form.category]" /></label>
        <div class="desk-hint muted"><ShieldCheck :size="16" />请移除密码、密钥、连接串和客户信息。<span>{{ form.description.length }} / 1500</span></div>
      </fieldset>
      <div class="desk-actions">
        <span class="muted">保存草稿后需另行核对并提交。</span>
        <button type="submit" class="primary" :disabled="locked || loading"><FileText :size="16" />保存草稿</button>
      </div>
    </form>
    <template v-else-if="selected">
      <div class="desk-columns">
        <article class="card desk-details">
          <div class="desk-split">
            <span class="row muted"><component :is="icons[selected.product]" :size="18" />{{ products[selected.product] }}</span>
            <span :class="['desk-badge', selected.status]">{{ states[selected.status] }}</span>
          </div>
          <h2>{{ selected.title }}</h2>
          <div class="desk-id muted">
            <span>{{ selected.ticketId }}</span>
            <button class="icon" aria-label="复制工单编号" title="复制工单编号" @click="copyId"><Copy :size="14" /></button>
          </div>
          <div class="desk-tags">
            <span>{{ categories[selected.category] }}</span>
            <span>{{ impacts[selected.impact] }}</span>
          </div>
          <p class="desk-body">{{ selected.description }}</p>
          <template v-if="selected.status !== 'CLOSED' && !pending">
            <label v-if="selected.status === 'SUBMITTED'">补充问题信息
              <textarea v-model="note" rows="3" maxlength="1000" placeholder="追加脱敏后的错误信息或进展" :disabled="!!confirm || writing" />
            </label>
            <div v-if="confirm" class="desk-review" role="group" aria-label="核对操作">
              <strong>{{ { submit:'提交这份本地工单？', close:'关闭这份工单？', followups:'将以下内容追加到工单？' }[confirm] }}</strong>
              <p v-if="confirm === 'close'">关闭后保留记录，不能再次提交或追加说明。</p>
              <p v-else-if="confirm === 'followups'" class="desk-body">{{ note.trim() }}</p>
              <p v-else>请核对当前内容，确保已脱敏。不会创建 Oracle 官方 SR。</p>
              <div class="desk-actions">
                <button ref="cancelButton" @click="cancelReview"><X :size="16" />取消</button>
                <button class="primary" :disabled="stale || loading || locked" @click="submit"><Check :size="16" />{{ actions[confirm] }}</button>
              </div>
            </div>
            <div v-show="!confirm" class="desk-actions">
              <button :disabled="stale || loading || locked" @click="review('close', $event.currentTarget)"><Archive :size="16" />关闭工单</button>
              <button v-if="selected.status === 'DRAFT'" class="primary" :disabled="stale || loading || locked" @click="review('submit', $event.currentTarget)"><Send :size="16" />提交工单</button>
              <button v-else class="primary" :disabled="stale || loading || locked || !note.trim()" @click="review('followups', $event.currentTarget)"><MessageSquarePlus :size="16" />追加说明</button>
            </div>
          </template>
        </article>
        <aside class="card desk-history">
          <h2>工单动态</h2>
          <ol>
            <li v-for="(event, i) in selected.timeline" :key="i">
              <strong>{{ events[event.type] }}</strong>
              <time :datetime="event.at" class="muted">{{ format(event.at) }}</time>
              <p v-if="event.type === 'FOLLOWUP' && event.message" class="desk-body">{{ event.message }}</p>
            </li>
          </ol>
          <p v-if="!selected.timeline.length" class="muted">暂无动态</p>
        </aside>
      </div>
    </template>
  </section>
</template>

<style scoped>
.desk { display: grid; gap: 20px; min-width: 0; color: var(--ink); container-type: inline-size; }
.desk > *, .desk fieldset, .desk label, .desk-row > *, .desk-columns > * { min-width: 0; }
.desk p, .desk h1, .desk h2 { margin: 0; }
.desk h1:focus { outline: none; }
.desk p { line-height: 1.65; }
.desk h2 { font-size: 18px; line-height: 1.45; }
.desk .muted { color: var(--muted); font-size: 13px; font-weight: 400; }
.desk button:not(.desk-row) { display: inline-flex; align-items: center; justify-content: center; gap: 7px; white-space: nowrap; }
.desk svg { flex-shrink: 0; }
.desk-header, .desk-split, .desk-filter, .desk-actions, .desk-seed, .desk-hint { display: flex; align-items: center; justify-content: space-between; gap: 12px; flex-wrap: wrap; }
.desk-header p { margin-top: 5px; }
.desk-back { justify-self: start; color: var(--muted); padding: 0; background: transparent; border: 0; font-size: 13px; }
.desk-back:hover { color: var(--brand); }
.desk-status:empty { display: none; }
.desk-note, .desk-error { display: flex; align-items: center; gap: 8px; padding: 10px 14px; border-radius: 10px; background: var(--soft); color: var(--brand); font-size: 14px; }
.desk-error { background: color-mix(in srgb, #ef8141 10%, var(--paper)); color: color-mix(in srgb, #b54a15 70%, var(--ink)); }
.desk-pending { display: grid; gap: 8px; overflow-wrap: anywhere; }
.desk-table { padding: 0; overflow: hidden; }
.desk-filter { padding: 18px 20px; border-bottom: 1px solid var(--line); }
.desk-search { flex: 1 1 180px; position: relative; }
.desk-search svg { position: absolute; left: 13px; top: 50%; transform: translateY(-50%); color: var(--muted); }
.desk-search input { width: 100%; padding-left: 38px; }
.desk-filter select { width: auto; }
.desk-row { display: grid; align-items: center; white-space: nowrap; grid-template-columns: 42px minmax(0,1fr) auto 136px 18px; gap: 15px; width: 100%; padding: 19px 22px; border: none; border-radius: 0; background: var(--paper); color: var(--ink); text-align: left; }
.desk-row + .desk-row, .desk-more { border-top: 1px solid var(--line); }
.desk-row:hover { background: var(--bg); }
.desk-row:focus-visible { outline-offset: -3px; }
.desk-product { display: grid; place-items: center; border-radius: 12px; width: 42px; height: 42px; background: var(--soft); color: var(--brand); }
.desk-summary { display: grid; gap: 5px; }
.desk-summary strong { font-size: 15px; font-weight: 600; }
.desk-summary > * { overflow: hidden; text-overflow: ellipsis; }
.desk-badge { flex: none; display: inline-flex; align-items: center; gap: 6px; border-radius: 20px; background: var(--bg); padding: 4px 10px; font-size: 12px; font-weight: 600; color: var(--muted); }
.desk-badge::before { content: ''; width: 6px; height: 6px; border-radius: 50%; background: currentColor; }
.desk-badge.SUBMITTED { background: var(--soft); color: var(--brand); }
.desk-badge.DRAFT { background: color-mix(in srgb,#ecad45 13%,var(--paper)); color: color-mix(in srgb,#b97011 75%,var(--ink)); }
.desk-more { width: 100%; padding: 15px; color: var(--brand); border-radius: 0; }
.desk-empty { display: grid; gap: 12px; justify-items: center; padding: 62px 24px; text-align: center; }
.desk-empty .desk-product { width: 58px; height: 58px; border-radius: 18px; margin-bottom: 5px; }
.desk-empty button { margin-top: 8px; }
.desk-form fieldset { border: 0; margin: 0; padding: 0; display: grid; gap: 20px; }
.desk-fields { display: grid; gap: 14px; grid-template-columns: 1.3fr .9fr 1fr; }
.desk label { display: grid; gap: 8px; font-size: 14px; font-weight: 550; }
.desk label :is(input,select,textarea) { width: 100%; min-width: 0; font-weight: 400; }
.desk textarea { line-height: 1.7; resize: vertical; }
.desk-hint { justify-content: flex-start; gap: 6px; margin-top: -10px; }
.desk-hint span { margin-left: auto; }
.desk-seed { margin-bottom: 18px; }
.desk-seed, .desk-review { background: var(--soft); border-radius: 12px; padding: 16px; font-size: 14px; }
.desk-review { display: grid; gap: 6px; margin-top: 18px; }
.desk-actions { margin-top: 20px; justify-content: flex-end; }
.desk-actions .muted { margin-right: auto; }
.desk-columns { display: grid; grid-template-columns: minmax(0,1.7fr) minmax(260px,1fr); gap: 18px; align-items: start; }
.desk-details, .desk-history { overflow-wrap: anywhere; }
.desk-details h2 { margin-top: 22px; font-size: 21px; }
.desk-id { display: flex; align-items: center; gap: 6px; margin: 5px 0 13px; word-break: break-all; }
.desk-tags { display: flex; gap: 8px; flex-wrap: wrap; font-size: 12px; }
.desk-tags span { border: 1px solid var(--line); padding: 4px 8px; border-radius: 7px; color: var(--muted); }
.desk-details > .desk-body { border-top: 1px solid var(--line); padding-top: 18px; margin: 20px 0; }
.desk-body { white-space: pre-wrap; font-size: 14px; }
.desk-history ol { margin: 20px 0 0 5px; padding: 0; list-style: none; }
.desk-history li { position: relative; padding: 0 0 24px 21px; font-size: 14px; }
.desk-history li:last-child { padding-bottom: 0; }
.desk-history li::before { content: ''; position: absolute; left: -4px; top: 6px; width: 9px; height: 9px; border-radius: 50%; background: var(--brand); box-shadow: 0 0 0 4px var(--soft); }
.desk-history li:not(:last-child)::after { content: ''; position: absolute; left: 0; top: 19px; bottom: -2px; border-left: 1px solid var(--line); }
.desk-history time { display: block; margin: 5px 0; }
.desk-history p { background: var(--bg); padding: 10px 12px; border-radius: 8px; }
@container (max-width: 730px) {
  .desk-columns, .desk-fields { grid-template-columns: minmax(0,1fr); }
  .desk-row { grid-template-columns: 36px minmax(0,1fr) auto; padding: 16px; gap: 10px; }
  .desk-row .desk-product { width: 36px; height: 36px; }
  .desk-row time, .desk-row > svg { display: none; }
  .desk-filter { padding: 14px; gap: 8px; }
}
@container (max-width: 410px) {
  .desk-filter select { width: 100%; }
  .desk-row { grid-template-columns: minmax(0,1fr) auto; }
  .desk-row .desk-product { display: none; }
  .desk-empty { padding: 40px 16px; }
  .desk-details, .desk-history, .desk-form { padding: 16px; }
}
</style>
