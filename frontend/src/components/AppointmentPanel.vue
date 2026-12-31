<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import {
  CalendarDays, CalendarCheck, CalendarPlus, Check, Clock3, Copy, Globe2, Info,
  ListChecks, RefreshCw, ShieldCheck, Sun, Sunset, UserRound,
} from '@lucide/vue'
import { bookingLabels, draftLabels, fetchSessions, fetchDraft, createSessionDraft, changeDraft } from '@/api/appointments.js'

const props = defineProps({
  conversationId: { type: String, required: true }, drafts: { type: Array, required: true },
  verified: Boolean, verifiedAt: String, notice: String, blocked: Boolean,
  synchronize: { type: Function, required: true },
})
const emit = defineEmits(['busy'])
const schedules = ref(null)
const loading = ref(false)
const acting = ref(false)
const review = ref(null)
const reviewElement = ref(null)
const draftSection = ref(null)
const formatWeekday = new Intl.DateTimeFormat('zh-CN', { weekday: 'short', timeZone: 'UTC' })
function dayLabel(value) {
  const offset = (Date.parse(value) - Date.parse(schedules.value.businessDate)) / 86400000
  return [null, '明天', '后天', '大后天'][offset] + ' · ' + formatWeekday.format(new Date(value))
}
function shortDate(value) {
  const [, month, day] = value.split('-')
  return Number(month) + '月' + Number(day) + '日'
}
function moveTo(element) {
  if (!element) return
  element.scrollIntoView?.({ block: 'nearest' })
  element.focus?.({ preventScroll: true })
}
function viewDrafts() {
  draftSection.value?.scrollIntoView?.({ block: 'start' })
  draftSection.value?.focus?.({ preventScroll: true })
}
function abandonReview() {
  if (acting.value) return
  review.value = null
  operationNotice.value = ''
  nextTick(viewDrafts)
}
const pending = ref(null)
const operationNotice = ref('')
const scheduleNotice = ref('')
const date = ref('')
const specialist = ref('')
const now = ref(performance.now())
const loadedAt = ref(-Infinity)
const fresh = computed(() => schedules.value && now.value - loadedAt.value < 90000)
const locked = computed(() => props.blocked || acting.value || !!review.value)
const dates = computed(() => [...new Set(schedules.value?.sessions.map(item => item.appointmentDate) || [])].sort())
const specialists = computed(() => [...new Map((schedules.value?.sessions || [])
  .filter(item => item.appointmentDate === date.value).map(item => [item.specialistId, item.specialistName]))])
const sessions = computed(() => (schedules.value?.sessions || []).filter(item =>
  item.appointmentDate === date.value && (!specialist.value || item.specialistId === specialist.value)))
const actionLabels = { confirm: '确认创建演示预约', cancelDraft: '取消当前草稿', cancelAppointment: '取消已确认的演示预约' }
let disposed = false
let refreshSequence = 0
let interval
let clock
const journalKey = () => 'enterprise.course-ui.appointment.pending.' + props.conversationId
watch([acting, review, pending], () => emit('busy', acting.value || !!review.value || !!pending.value), { flush: 'sync' })
watch(date, () => { if (!specialists.value.some(([id]) => id === specialist.value)) specialist.value = '' })

function readPending() {
  try {
    const raw = sessionStorage.getItem(journalKey())
    pending.value = raw ? JSON.parse(raw) : null
    if (pending.value) operationNotice.value = '上次操作结果需要核实。请同步草稿，核对状态后解除锁定；本页不会自动重发。'
  } catch {
    pending.value = { label: '无法读取的上次操作记录' }
    operationNotice.value = '操作记录无法读取，请先同步核对已有草稿。'
  }
}
watch(() => props.conversationId, () => {
  review.value = null
  operationNotice.value = ''
  readPending()
})

function markPending(label, draftId = '') {
  const item = { label, draftId, at: new Date().toISOString() }
  // 先记录再发 POST：刷新页面也能提醒用户核实结果。
  sessionStorage.setItem(journalKey(), JSON.stringify(item))
  pending.value = item
}
function clearPending() {
  sessionStorage.removeItem(journalKey())
  pending.value = null
}
function acknowledge() {
  if (locked.value || !props.verified) return
  if (!window.confirm('请确认已核对最新草稿和预约状态。解除锁定不会撤销后台请求；若结果仍不明确，请继续等待后再同步。')) return
  try { clearPending(); operationNotice.value = '已解除操作锁定；未重发任何请求。' }
  catch { operationNotice.value = '浏览器存储不可用，暂时无法解除锁定。' }
}
async function refreshSchedules() {
  if (loading.value || disposed) return
  const sequence = ++refreshSequence
  loading.value = true
  scheduleNotice.value = '正在查询排班……'
  try {
    const data = await fetchSessions()
    if (disposed || sequence !== refreshSequence) return
    schedules.value = data
    loadedAt.value = performance.now()
    now.value = loadedAt.value
    if (!dates.value.includes(date.value)) date.value = dates.value[0] || ''
    if (!specialists.value.some(([id]) => id === specialist.value)) specialist.value = ''
    scheduleNotice.value = data.sessions.length ? '余量仅供参考，确认预约时会再次核对。' : '当前没有已配置的场次。'
  } catch (error) {
    if (!disposed) { schedules.value = null; scheduleNotice.value = '排班查询失败：' + error.message }
  } finally { if (!disposed) loading.value = false }
}
function draftAllowed(item) {
  return ['AVAILABLE', 'NOT_RELEASED'].includes(item.bookingStatus) && item.referenceRemaining > 0
}
async function synchronizeAll() {
  if (locked.value) return
  acting.value = true
  try { await props.synchronize(); await refreshSchedules() }
  finally { acting.value = false }
}
async function createDraft(item) {
  if (locked.value || loading.value || pending.value || !draftAllowed(item)) return
  now.value = performance.now()
  if (!fresh.value) {
    await refreshSchedules()
    operationNotice.value = '排班已尝试刷新，请核对后重新选择。'
    return
  }
  acting.value = true
  try {
    markPending('草稿创建请求')
    await createSessionDraft(props.conversationId, item)
    clearPending()
    operationNotice.value = `草稿已生成。尚未创建预约，也未占用名额。`
  } catch (error) {
    operationNotice.value = '草稿创建未能完整核实：' + error.message + ' 请同步核对，勿直接重复创建。'
  } finally {
    if (!disposed) {
      try { await props.synchronize(); await refreshSchedules() }
      finally {
        acting.value = false
        if (!disposed) await nextTick(viewDrafts)
      }
    }
  }
}
async function prepare(action, draft) {
  if (locked.value || pending.value || !props.verified) return
  acting.value = true
  operationNotice.value = '正在重新核对草稿……'
  try {
    const latest = await fetchDraft(draft.draftId)
    if (disposed) return
    const expected = action === 'cancelAppointment' ? 'CONFIRMED' : 'PENDING_CONFIRMATION'
    if (latest.status !== expected) {
      operationNotice.value = '状态已变化，请查看同步后的结果。'
      await props.synchronize()
      return
    }
    review.value = { action, draft: latest }
    await nextTick()
    moveTo(reviewElement.value)
    operationNotice.value = ''
  } catch (error) { operationNotice.value = '无法核实草稿：' + error.message }
  finally { acting.value = false }
}
async function execute() {
  if (acting.value || props.blocked || !review.value || pending.value) return
  const { action, draft } = review.value
  acting.value = true
  try {
    markPending(actionLabels[action], draft.draftId)
    const result = await changeDraft(action, draft)
    clearPending()
    operationNotice.value = action === 'confirm' ? `演示预约已创建：${result.appointmentId}`
      : action === 'cancelDraft' ? '草稿已取消。' : `演示预约已取消，原记录保留：${result.appointmentId}`
  } catch (error) {
    operationNotice.value = '本次操作未能完整核实：' + error.message + ' 请同步核对；不会自动重发。'
  } finally {
    review.value = null
    if (!disposed) {
      try { await props.synchronize(); await refreshSchedules() }
      finally {
        acting.value = false
        if (!disposed) await nextTick(viewDrafts)
      }
    }
  }
}
function releaseTime(value) {
  return new Intl.DateTimeFormat('zh-CN', { timeZone: 'Australia/Melbourne', month: '2-digit', day: '2-digit',
    hour: '2-digit', minute: '2-digit', hourCycle: 'h23' }).format(new Date(value))
}
async function copyId(id) {
  try { await navigator.clipboard.writeText(id); operationNotice.value = '草稿编号已复制。' }
  catch { operationNotice.value = '请选中完整草稿编号，按 Ctrl+C 复制。' }
}
function refreshWhenVisible() {
  if (!document.hidden && !locked.value && !pending.value) void refreshSchedules()
}
onMounted(() => {
  readPending()
  void refreshSchedules()
  clock = setInterval(() => { now.value = performance.now() }, 1000)
  interval = setInterval(refreshWhenVisible, 60000)
  document.addEventListener('visibilitychange', refreshWhenVisible)
})
onBeforeUnmount(() => {
  disposed = true
  refreshSequence++
  clearInterval(clock)
  clearInterval(interval)
  document.removeEventListener('visibilitychange', refreshWhenVisible)
})
</script>

<template>
  <section class="appointment-panel" aria-label="演示预约管理">
    <header class="page-head">
      <div>
        <h1>技术咨询预约</h1>
        <p class="muted">OCI 技术咨询 <span>·</span> 演示客户 DEMO001</p>
      </div>
      <div class="head-tools">
        <span class="local-time"><Globe2 />墨尔本时间 <time v-if="schedules">{{ schedules.businessDate }}</time></span>
        <button class="jump" @click="viewDrafts"><ListChecks />查看草稿（{{ drafts.length }}）</button>
      </div>
    </header>

    <div class="booking-layout">
      <section class="card planner" aria-labelledby="schedule-title">
        <div class="panel-head">
          <h2 id="schedule-title"><CalendarDays />顾问与时段</h2>
          <button class="quiet" :disabled="locked || loading" @click="refreshSchedules">
            <RefreshCw :class="{ spinning: loading }" />刷新排班
          </button>
        </div>
        <div v-if="dates.length" role="group" class="date-grid" aria-label="预约日期（墨尔本）">
          <button v-for="value in dates" :key="value" :aria-pressed="date === value"
            :disabled="locked || loading || !fresh" @click="date = value">
            <small>{{ dayLabel(value) }}</small><strong>{{ shortDate(value) }}</strong>
            <Check v-if="date === value" />
          </button>
        </div>
        <div v-if="specialists.length" class="filter-row">
          <span>共 {{ sessions.length }} 个场次</span>
          <label><UserRound /><select v-model="specialist" aria-label="演示顾问" :disabled="locked || loading || !fresh">
            <option value="">全部顾问</option>
            <option v-for="[id, name] in specialists" :key="id" :value="id">{{ name }}</option>
          </select></label>
        </div>
        <p v-if="schedules && !fresh" class="warning" role="alert">排班已过期，请刷新后再选择。</p>
        <div class="slot-grid" :aria-busy="loading">
          <article v-for="item in sessions" :key="item.sessionId" class="session-card">
            <div class="slot-title">
              <span class="slot-name"><component :is="item.slotName === '上午' ? Sun : Sunset" />{{ item.slotName }}</span>
              <span class="badge" :class="item.bookingStatus.toLowerCase()">{{ bookingLabels[item.bookingStatus] }}</span>
            </div>
            <time class="slot-time" :datetime="item.appointmentDate">{{ item.startTime.slice(0, 5) }} – {{ item.endTime.slice(0, 5) }}</time>
            <p class="person">{{ item.specialistName }}</p>
            <details class="capacity-detail">
              <summary>参考余量 <strong>{{ item.referenceRemaining }}</strong> 个名额</summary>
              <p>本场剩余 {{ item.sessionRemaining }} / {{ item.totalCapacity }}，当天共享剩余 {{ item.dailyRemaining }}。</p>
              <p>墨尔本时间 {{ releaseTime(item.releaseAt) }} 开放确认。</p>
            </details>
            <button class="slot-action" :disabled="locked || loading || !fresh || !!pending || !draftAllowed(item)" @click="createDraft(item)">
              <CalendarPlus />{{ item.bookingStatus === 'NOT_RELEASED' ? '先准备待确认草稿' : '选择此场次，生成草稿' }}
            </button>
          </article>
        </div>
        <p role="status" class="hint" :class="{ warning: !schedules && !loading }"><Info />{{ scheduleNotice }}</p>
      </section>

      <section ref="draftSection" tabindex="-1" class="card draft-section" aria-labelledby="draft-title" @keydown.esc="abandonReview">
        <div class="panel-head">
          <h2 id="draft-title"><ListChecks />当前会话草稿</h2>
          <button class="quiet" :disabled="locked" @click="synchronizeAll"><RefreshCw />同步当前会话草稿</button>
        </div>
        <p v-if="!verified && notice" role="status" class="warning">{{ notice }}</p>
        <p role="status" class="operation-notice" :class="{ warning: pending }">{{ operationNotice }}</p>
        <div v-if="pending && !acting" class="warning pending-notice">
          <p>待核实操作：{{ pending.label }}。{{ pending.draftId }}</p>
          <p>先同步核对，结果不明时请勿重复提交。</p>
          <button :disabled="locked || !verified" @click="acknowledge">已核对结果，解除操作锁定</button>
        </div>
        <section v-if="review" ref="reviewElement" tabindex="-1" class="review" aria-label="操作确认区">
          <h3><ShieldCheck />{{ actionLabels[review.action] }}</h3>
          <strong>{{ review.draft.appointmentDate }} · 墨尔本时间</strong>
          <p>{{ review.draft.customerId }} · {{ review.draft.service }}</p>
          <p v-if="review.draft.session">{{ review.draft.session.specialistName }} · {{ review.draft.session.slotName }}
            {{ review.draft.session.startTime.slice(0, 5) }}–{{ review.draft.session.endTime.slice(0, 5) }}</p>
          <p v-else>按日期预约，未指定顾问和时段。</p>
          <p class="identifier">草稿：{{ review.draft.draftId }}</p>
          <p v-if="review.draft.appointmentId" class="identifier">预约：{{ review.draft.appointmentId }}</p>
          <p>{{ review.action === 'confirm' ? '确认成功后将占用一个演示名额。' : '取消后保留记录，无法恢复原预约。' }}</p>
          <button class="primary" :disabled="acting || blocked" @click="execute">{{ acting ? '正在提交，请勿重复操作…' : '核对无误，' + actionLabels[review.action] }}</button>
          <button :disabled="acting" @click="abandonReview">返回，不操作</button>
        </section>
        <article v-for="draft in drafts" :key="draft.draftId" class="draft-card">
          <div class="draft-top">
            <strong>{{ draft.service }}</strong>
            <span class="draft-state badge" :class="draft.status.toLowerCase()">{{ verified ? '查询时状态：' : '状态未重新核实：' }}{{ draftLabels[draft.status] }}</span>
          </div>
          <p class="detail"><CalendarDays />{{ draft.appointmentDate }} · 墨尔本时间</p>
          <p v-if="draft.session" class="detail"><Clock3 />{{ draft.session.specialistName }} · {{ draft.session.slotName }}
            {{ draft.session.startTime.slice(0, 5) }}–{{ draft.session.endTime.slice(0, 5) }}</p>
          <p v-else class="detail">按日期预约，未指定顾问和时段</p>
          <div class="id-tools">
            <details>
              <summary>查看编号</summary>
              <p class="identifier">客户：{{ draft.customerId }}</p>
              <p class="identifier">草稿：{{ draft.draftId }}</p>
              <p v-if="draft.appointmentId" class="identifier">关联预约：{{ draft.appointmentId }}</p>
            </details>
            <button class="quiet" @click="copyId(draft.draftId)"><Copy />复制草稿编号</button>
          </div>
          <div v-if="draft.status === 'PENDING_CONFIRMATION'" class="draft-actions">
            <button class="primary" :disabled="locked || !verified || !!pending" @click="prepare('confirm', draft)">确认创建演示预约</button>
            <button :disabled="locked || !verified || !!pending" @click="prepare('cancelDraft', draft)">取消当前草稿</button>
          </div>
          <button v-if="draft.status === 'CONFIRMED'" class="danger" :disabled="locked || !verified || !!pending" @click="prepare('cancelAppointment', draft)">取消已确认的演示预约</button>
          <p v-if="draft.status === 'CONFIRMING'" class="warning">确认处理中，请稍后同步，不要重复操作。</p>
        </article>
        <div v-if="!drafts.length && verified" class="draft-empty">
          <div class="empty-art" aria-hidden="true"><CalendarCheck /></div>
          <strong>尚无预约草稿</strong>
          <p>选择顾问和时段后，草稿会出现在这里。<br>你也可以在对话中说明预约需求。</p>
        </div>
        <p v-if="verified && verifiedAt" class="last-checked">最近同步 {{ verifiedAt }} · 本机时间</p>
        <div class="policy">
          <h3><Clock3 />开放时间</h3>
          <p>墨尔本时间每天 09:30 开放第三天的预约。草稿不占名额，需单独确认。</p>
        </div>
      </section>
    </div>
  </section>
</template>

<style scoped>
.appointment-panel { container: bookings / inline-size; color:var(--ink); min-width:0 }
.appointment-panel :is(p,h1,h2,h3) { margin:0 }
.page-head,.head-tools,.panel-head,.filter-row,.slot-title,.draft-top,.id-tools { display:flex; align-items:center; justify-content:space-between; flex-wrap:wrap; gap:10px }
.page-head { margin-bottom:22px }
.page-head p { margin-top:5px; font-size:13px }
.page-head p span { margin-inline:5px }
.jump { display:none }
.local-time,.hint,.detail,.slot-name,h2,h3 { display:flex; align-items:center; gap:8px }
.local-time,.hint,.detail,.last-checked,.filter-row,.policy p,.draft-empty p,.identifier,.capacity-detail,summary { color:var(--muted); font-size:13px }
.local-time,.hint,.last-checked,.identifier { font-size:12px }
h2 { font-size:17px; letter-spacing:-.3px }
h2 svg,h3 svg { color:var(--brand) }
h3 { font-size:14px }
.booking-layout { display:grid; grid-template-columns:minmax(0,1.56fr) minmax(320px,1fr); gap:20px; align-items:start }
.booking-layout > * { min-width:0; overflow-wrap:anywhere }
.panel-head { gap:5px; margin-bottom:19px }
button.quiet { min-height:32px; font-size:12px; padding:4px; gap:5px; background:transparent; color:var(--muted); border:none }
button.quiet:hover:not(:disabled), summary:hover { color:var(--brand) }
.quiet svg,.slot-name svg,.detail svg,.local-time svg,.hint svg { width:15px; height:15px; flex:none }
.date-grid { display:grid; grid-template-columns:repeat(3,minmax(0,1fr)); gap:8px }
.date-grid button { display:grid; gap:3px; padding:13px 4px; min-width:0; border-radius:12px; position:relative; background:var(--bg); border:1px solid transparent; text-align:center; color:var(--ink) }
.date-grid button[aria-pressed=true] { border-color:var(--brand); background:var(--soft); color:var(--brand) }
.date-grid small { font-size:12px; color:var(--muted); font-weight:400 }
.date-grid [aria-pressed=true] small { color:inherit }
.date-grid strong { font-size:18px; letter-spacing:-.3px }
.date-grid svg { width:14px; height:14px; position:absolute; bottom:8px; right:8px }
.filter-row { margin:19px 0 12px }
.filter-row label { display:flex; position:relative; align-items:center; max-width:100% }
.filter-row label svg { width:15px; position:absolute; left:9px; pointer-events:none }
.filter-row select { font-size:13px; width:auto; max-width:100%; padding:7px 7px 7px 29px; min-height:35px }
.slot-grid { display:grid; grid-template-columns:repeat(auto-fit,minmax(min(206px,100%),1fr)); gap:12px; align-items:start }
.session-card,.draft-card { padding:16px; border:1px solid var(--line); border-radius:12px; min-width:0 }
.session-card:hover { border-color:color-mix(in srgb,var(--brand) 38%,var(--line)) }
.slot-name { color:var(--muted); font-size:13px; gap:5px }
.slot-name svg { color:#dc9131 }
.badge { display:inline-flex; gap:5px; align-items:center; padding:4px 8px; border-radius:7px; background:var(--bg); font-size:11px; color:var(--muted); line-height:1.35; font-weight:550 }
.available,.confirmed { color:color-mix(in srgb,#10ac7a 65%,var(--ink)); background:color-mix(in srgb,#10ac7a 11%,var(--paper)) }
.not_released,.pending_confirmation { color:var(--brand); background:var(--soft) }
.available::before,.not_released::before,.full::before { content:''; width:5px; height:5px; border-radius:50%; background:currentColor }
.slot-time { display:block; font-weight:650; font-size:21px; letter-spacing:-.4px; margin:9px 0 4px; font-variant-numeric:tabular-nums }
.person { font-size:13px; font-weight:550 }
.capacity-detail { margin:9px 0 14px }
summary { cursor:pointer; font-size:12px; padding-block:4px }
.capacity-detail strong { color:var(--ink); font-size:13px }
.capacity-detail p { margin-top:4px; font-size:12px }
.slot-action { width:100%; justify-content:center; padding-inline:5px; font-size:13px; color:var(--brand); border:1px solid transparent; background:var(--soft); min-height:39px }
.slot-action:hover:not(:disabled) { background:var(--brand); color:white }
.slot-action svg { width:16px }
.hint { margin-top:17px !important }
.draft-section,.review { outline:none; scroll-margin-block:16px }
.draft-empty { padding:28px 0 22px; text-align:center }
.empty-art { position:relative; margin:0 auto 20px; width:62px; height:62px; border-radius:18px; color:var(--brand); background:var(--soft); display:grid; place-items:center; transform:rotate(-6deg) }
.empty-art svg { width:32px; height:32px; stroke-width:1.65 }
.draft-empty strong { font-size:15px }
.draft-empty p,.policy p { margin-top:7px; line-height:1.8 }
.last-checked { text-align:center; margin:12px 0 !important }
.policy { padding:15px; border-radius:12px; background:var(--bg); margin-top:20px }
.policy svg { width:16px }
.policy p { font-size:12px }
.operation-notice:not(:empty),.review,.pending-notice { padding:14px; font-size:13px; border-radius:10px; margin:12px 0; line-height:1.7 }
.operation-notice:not(:empty):not(.warning),.review { background:var(--soft); color:var(--ink) }
.draft-section .warning { margin:10px 0; font-size:13px }
.pending-notice button { margin-top:8px }
.draft-card { padding:15px; margin-top:12px }
.draft-top { margin-bottom:12px; font-size:14px }
.draft-card .detail { margin-top:6px; font-size:12px }
.id-tools { border-top:1px solid var(--line); margin-top:12px; padding-top:7px; align-items:flex-start }
.id-tools details[open] { width:100% }
.identifier { line-height:1.55; margin-top:5px !important; font-variant-numeric:tabular-nums; user-select:all }
.draft-actions,.review { display:grid; grid-template-columns:minmax(0,1fr); gap:8px }
.review { border:1px solid var(--brand) }
.review h3 { font-size:16px }
.draft-actions,.danger { margin-top:12px }
.draft-actions button,.danger,.review button { width:100%; font-size:13px; white-space:normal; min-height:40px }
.danger { color:color-mix(in srgb,#f05458 73%,var(--ink)) }
@media (prefers-reduced-motion:no-preference) {
  .spinning { animation:spin 1s linear infinite }
  @keyframes spin { to { transform:rotate(360deg) } }
}
@container bookings (max-width:830px) {
  .booking-layout { grid-template-columns:minmax(0,1fr) }
  .jump { display:inline-flex; font-size:12px }
  .draft-actions { grid-template-columns:1.4fr 1fr }
  .head-tools { flex-wrap:wrap }
}
@container bookings (max-width:510px) {
  .card { padding:16px }
  .page-head { margin-bottom:16px }
  .head-tools { width:100% }
  .panel-head { margin-bottom:12px }
  .date-grid { gap:6px }
  .date-grid svg { display:none }
  .date-grid button { padding:11px 1px; border-radius:9px }
  .date-grid strong { font-size:15px }
  .date-grid small { font-size:11px }
  .slot-grid { gap:9px }
  .session-card { display:grid; grid-template-columns:minmax(0,1fr) auto; align-items:center; gap:8px; padding:13px }
  .slot-title,.slot-action { grid-column:1 / -1 }
  .slot-time { font-size:18px; margin:0 }
  .person { font-size:12px }
  .capacity-detail { grid-column:1 / -1; margin:0 }
  .capacity-detail summary { padding:2px 0 }
  .draft-actions { grid-template-columns:minmax(0,1fr) }
  .quiet { text-align:left }
}
@container bookings (max-width:330px) {
  .card { padding:12px }
  .date-grid small { font-size:10px }
  .date-grid strong { font-size:14px }
  .slot-time { font-size:16px }
  .head-tools time { display:none }
}
</style>
