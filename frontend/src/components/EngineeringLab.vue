<script setup>
import { computed, ref, watch, onMounted, onBeforeUnmount } from 'vue'
import { BookOpen, CalendarDays, Check, FileSearch, Info, ListChecks, Plus, RefreshCw, Search, Workflow } from '@lucide/vue'
import { hasSecret } from '@/guides.js'
import { apiFetch } from '@/api/auth.js'
const props = defineProps({ userId: { type: String, required: true } })
const query = ref('OCI 控制台找不到计算实例怎么办？'), mode = ref('hybrid'), result = ref(null), busy = ref(false), notice = ref('')
const checkpoint = ref(null), customerId = ref('DEMO001'), service = ref('OCI技术咨询'), appointmentDate = ref(''), sessionId = ref(''), schedules = ref(null)
let disposed = false
const controllers = new Set()
const phases = { CLARIFYING: '补充需求', APPOINTMENT_CANCELLED: '预约已取消', CONFIRMING: '确认处理中', DRAFT_CREATING: '草稿生成中', UNDERSTANDING: '了解需求', NEEDS_CLARIFICATION: '补充需求', READY_FOR_DRAFT: '可以生成草稿', PENDING_CONFIRMATION: '等待亲自确认', CONFIRMED: '已确认预约', CANCELLED: '已取消', RECOVERY_REQUIRED: '等待恢复' }
function selectSession(item) { appointmentDate.value = item.appointmentDate; sessionId.value = item.sessionId; schedules.value = null; notice.value = '已选择场次，请保存已核对需求。尚未生成草稿或预约。' }
const key = `enterprise.workflow.${props.userId}`
async function request(path, method = 'GET', body) {
 if (disposed) throw new Error('页面已关闭。')
 const controller = new AbortController(); controllers.add(controller); const timer = setTimeout(() => controller.abort(), 120000)
 try {
 const response = await apiFetch(path, { method, signal: controller.signal, cache: 'no-store', headers: { 'Content-Type': 'application/json' }, ...(body ? { body: JSON.stringify(body) } : {}) })
 if (!response.ok) throw new Error(`操作未完成（HTTP ${response.status}）。请刷新状态后核对，避免重复操作。`)
 return await response.json()
 } finally { clearTimeout(timer); controllers.delete(controller) }
}
async function run(action) { if(busy.value) return; busy.value = true; notice.value = ''; try { await action() } catch(e) { if (!disposed) notice.value = e.message } finally { busy.value = false } }
function accept(cp) { if (disposed) return; checkpoint.value = cp; const f = cp.requirements; customerId.value = f.customerId || 'DEMO001'; service.value = f.service || 'OCI技术咨询'; appointmentDate.value = f.appointmentDate || ''; sessionId.value = f.sessionId || ''; try { localStorage.setItem(key,cp.id) } catch { notice.value = '浏览器存储不可用，请记下工作流编号。' } }
const approaches = {
  hybrid: '混合检索与特征重排',
  vector: '向量检索',
  llm: '混合检索与模型重排',
  dedicated: '专用相关性模型重排',
}
const hints = {
  hybrid: '结合关键词与语义匹配，按特征重新排序。',
  vector: '仅根据问题与文档之间的语义相似度排序。',
  llm: '额外调用语言模型，对候选片段逐一评分。',
  dedicated: '额外调用专用排序服务，评估片段与问题的相关性。',
}
const steps = ['核对需求', '选择场次', '生成草稿', '本人确认']
const currentStep = computed(() => ({
  UNDERSTANDING: 0, CLARIFYING: 1, READY_FOR_DRAFT: 2, RECOVERY_REQUIRED: 2,
  DRAFT_CREATING: 2, PENDING_CONFIRMATION: 3, CONFIRMING: 3, CONFIRMED: 4,
})[checkpoint.value?.phase] ?? 0)
const customerSaved = computed(() => checkpoint.value?.requirements.customerId === customerId.value
  && checkpoint.value?.requirements.service === service.value)
const choiceSaved = computed(() => customerSaved.value
  && checkpoint.value.requirements.appointmentDate === appointmentDate.value
  && checkpoint.value.requirements.sessionId === sessionId.value)
watch([query, mode], () => { result.value = null })
watch([customerId, service], () => { schedules.value = null })
const compare = () => run(async () => {
  result.value = null
  if (!query.value.trim() || hasSecret(query.value)) {
    notice.value = '请填写问题并移除密码、令牌或连接信息。'
    return
  }
  result.value = await request('/api/knowledge/compare?' + new URLSearchParams({ query: query.value.trim(), mode: mode.value }))
})
const create = () => run(async () => { const c = await request('/api/conversations','POST',{conversationId:crypto.randomUUID()}); accept(await request('/api/workflows','POST',{conversationId:c.conversationId})); schedules.value=null })
const save = () => run(async () => accept(await request(`/api/workflows/${checkpoint.value.id}/requirements`,'PUT',{version:checkpoint.value.version,customerId:customerId.value,service:service.value,appointmentDate:appointmentDate.value || null,sessionId:sessionId.value || null})))
const searchSessions = () => run(async () => { schedules.value = await request(`/api/workflows/${checkpoint.value.id}/sessions`) })
const refresh = () => run(async () => accept(await request(`/api/workflows/${checkpoint.value.id}`)))
const action = name => { if (!window.confirm(({draft:'核对需求后生成待确认演示草稿？这不会占用名额。',confirm:'确认提交这份演示预约并占用演示名额？',cancel:'确认取消？已确认的预约将释放演示名额。'})[name])) return; return run(async () => accept(await request(`/api/workflows/${checkpoint.value.id}/${name}`,'POST',{version:checkpoint.value.version,confirmed:true}))) }
onMounted(() => { let id; try { id=localStorage.getItem(key) } catch { return } if(id && /^[0-9a-f-]{36}$/.test(id)) run(async () => accept(await request(`/api/workflows/${id}`))) })
onBeforeUnmount(() => { disposed = true; for (const controller of controllers) controller.abort() })
</script>
<template>
  <section class="lab">
    <header class="lab-header">
      <h1>AI 工程实验室</h1>
      <p class="muted">对照检索方案，验证演示预约在各步骤的保存与恢复。</p>
    </header>
    <p v-if="notice || busy" class="lab-notice" role="status">
      <Info />{{ busy ? '正在处理，请稍候…' : notice }}
    </p>

    <div class="lab-grid">
      <section class="lab-card card" aria-label="检索对照">
        <div class="panel-title">
          <span class="lab-icon"><FileSearch /></span>
          <div><h2>检索对照</h2><p class="muted">用同一问题比较不同排序策略。</p></div>
        </div>
        <form @submit.prevent="compare">
          <label>问题<input v-model="query" maxlength="500" :disabled="busy" placeholder="输入产品问题或错误码" /></label>
          <label>方案<select v-model="mode" :disabled="busy">
            <option v-for="(title, code) in approaches" :key="code" :value="code">{{ title }}</option>
          </select></label>
          <p class="muted">{{ hints[mode] }}</p>
          <button type="submit" class="primary" :disabled="busy || !query.trim()" @click.prevent="compare"><Search />运行检索</button>
        </form>
        <div v-if="result" class="retrieval-result" aria-live="polite">
          <div class="result-heading row spread wrap">
            <strong>采用 {{ result.accepted.length }} 个片段</strong>
            <span class="tag">{{ result.scoreType }}</span>
          </div>
          <p v-if="result.fallback" class="warning">本次采用回退方案：{{ result.fallback }} {{ result.failureReason }}</p>
          <article v-for="item in result.accepted" :key="item.index">
            <strong><BookOpen />{{ item.source }}</strong>
            <p>{{ item.text }}</p>
            <small v-if="Number.isFinite(item.score)">片段 {{ item.index }} · 得分 {{ item.score.toFixed(3) }}</small>
          </article>
          <p v-if="!result.accepted.length" class="muted">没有达到阈值的资料。请补充产品名、错误码或操作场景。</p>
          <details v-if="result.ranked?.length">
            <summary>查看 {{ result.ranked.length }} 个候选片段的排序</summary>
            <ol class="ranking">
              <li v-for="item in result.ranked" :key="item.index">
                <span>{{ item.source }} · {{ item.index }}</span>
                <strong>{{ Number.isFinite(item.relevance) ? item.relevance.toFixed(3) : '—' }}</strong>
              </li>
            </ol>
          </details>
          <small>评分用于同一方案内排序，不代表回答准确率。</small>
        </div>
        <div v-else class="lab-empty">
          <BookOpen /><strong>等待检索</strong>
          <p>运行后查看入选片段和来源。</p>
        </div>
      </section>

      <section class="lab-card card" aria-label="可恢复预约工作流">
        <div class="panel-title">
          <span class="lab-icon"><Workflow /></span>
          <div><h2>可恢复预约工作流</h2><p class="muted">每次保存都会更新当前账号的进度。</p></div>
        </div>
        <ol v-if="!['CANCELLED','APPOINTMENT_CANCELLED'].includes(checkpoint?.phase)" class="steps">
          <li v-for="(step, i) in steps" :key="step" :class="{ done: i < currentStep, current: i === currentStep && checkpoint }"
            :aria-current="i === currentStep && checkpoint ? 'step' : undefined">
            <span><Check v-if="i < currentStep" /><template v-else>{{ i + 1 }}</template></span>
            {{ step }}
          </li>
        </ol>
        <template v-if="checkpoint">
          <div class="workflow-state row spread wrap">
            <strong>{{ phases[checkpoint.phase] || checkpoint.phase }}</strong>
            <button :disabled="busy" @click="refresh"><RefreshCw />刷新状态</button>
          </div>
          <details class="workflow-details">
            <summary>流程编号与状态</summary>
            <p>{{ checkpoint.id }}</p><p>{{ checkpoint.phase }} · 版本 {{ checkpoint.version }}</p>
          </details>
          <fieldset :disabled="busy || Boolean(checkpoint.draftId)">
            <legend>核对预约需求</legend>
            <div class="field-grid">
              <label>演示客户<input v-model="customerId" maxlength="80" /></label>
              <label>服务<input v-model="service" maxlength="80" /></label>
              <label>预约日期（墨尔本）<input v-model="appointmentDate" type="date" /></label>
              <label>场次编号<input v-model="sessionId" maxlength="80" placeholder="可从下方排班选择" /></label>
            </div>
            <button v-if="!checkpoint.draftId" :class="{primary:!choiceSaved}" @click="save"><ListChecks />保存已核对需求</button>
          </fieldset>
          <template v-if="!checkpoint.draftId">
            <p class="muted">{{ customerSaved ? '选择日期和场次后，请再次保存需求。' : '先保存客户和服务，即可查询排班。' }}</p>
            <button class="wide" :disabled="busy || !customerSaved" @click="searchSessions"><CalendarDays />查询已保存需求的排班</button>
          </template>
          <div v-if="schedules && !checkpoint.draftId" class="workflow-sessions">
            <p class="muted">墨尔本时间 · 选择场次不预留名额。</p>
            <div class="session-list">
              <button v-for="item in schedules.sessions || []" :key="item.sessionId"
                :disabled="busy || !['AVAILABLE','NOT_RELEASED'].includes(item.bookingStatus) || item.referenceRemaining <= 0"
                :aria-pressed="sessionId === item.sessionId" @click="selectSession(item)">
                <strong>{{ item.specialistName }} · {{ item.slotName }}</strong>
                <span>{{ item.appointmentDate }} · {{ item.startTime.slice(0,5) }}–{{ item.endTime.slice(0,5) }}</span>
                <span>参考可用 {{ item.referenceRemaining }} · 选择此场次</span>
              </button>
            </div>
            <p v-if="!schedules.sessions?.length" class="muted">没有可展示的场次。</p>
            <details><summary>查看完整排班数据</summary><pre>{{ JSON.stringify(schedules, null, 2) }}</pre></details>
          </div>
          <p v-if="checkpoint.draft" class="lab-notice">{{ checkpoint.draft.message }}</p>
          <div class="workflow-actions">
            <button v-if="['READY_FOR_DRAFT','RECOVERY_REQUIRED'].includes(checkpoint.phase)" class="primary"
              :disabled="busy || (!choiceSaved && checkpoint.phase !== 'RECOVERY_REQUIRED')" @click="action('draft')">生成或恢复草稿</button>
            <button v-if="checkpoint.phase === 'PENDING_CONFIRMATION'" class="primary" :disabled="busy" @click="action('confirm')">确认演示预约</button>
            <button v-if="['PENDING_CONFIRMATION','CONFIRMED'].includes(checkpoint.phase)" class="danger" :disabled="busy" @click="action('cancel')">取消演示预约或草稿</button>
          </div>
        </template>
        <div v-else class="starter">
          <h3>从一次 OCI 技术咨询开始</h3>
          <p>先保存客户与服务，再选择顾问和时段。只有亲自确认后，预约才会占用名额。</p>
          <p>离开后再回来，可继续当前账号的上次进度。</p>
        </div>
        <button class="new-flow" :class="{ primary: !checkpoint }" :disabled="busy" @click="create"><Plus />新建演示工作流</button>
      </section>
    </div>
  </section>
</template>

<style scoped>
.lab { container:lab / inline-size; color:var(--ink); min-width:0; overflow-wrap:anywhere }
.lab-header { margin-bottom:22px }
.lab-header p { margin-top:5px; font-size:13px }
.lab-grid { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:20px; align-items:start }
.lab-card { min-width:0 }
.panel-title { display:flex; align-items:center; gap:13px; margin-bottom:20px }
.panel-title h2 { margin-bottom:2px; font-size:17px }
.lab-icon { display:grid; place-items:center; height:44px; width:44px; border-radius:13px; background:var(--soft); color:var(--brand); flex:none }
.lab-icon svg { width:22px; height:22px }
.lab-card .muted,.lab-empty p,.starter p { font-size:13px; line-height:1.7; color:var(--muted); margin:0 }
.lab form,.workflow-actions,.retrieval-result,.session-list { display:grid; grid-template-columns:minmax(0,1fr); gap:12px }
.lab label { display:grid; gap:6px; font-size:13px; font-weight:550; min-width:0 }
.lab :is(select,input) { width:100%; font-size:14px; font-weight:400; padding-inline:12px; text-overflow:ellipsis }
.lab button { min-height:40px; white-space:normal; font-size:13px }
.lab form .muted { font-size:12px; margin-top:-5px }
.lab-empty,.starter,.lab-notice,.lab article,.lab pre { background:var(--bg); padding:17px; border-radius:12px }
.lab-empty { display:grid; justify-items:center; text-align:center; gap:4px; padding:24px 8px; margin-top:21px; border:1px dashed var(--line) }
.lab-empty svg { color:var(--muted); margin-bottom:6px; width:24px; height:24px }
.lab-notice { display:flex; align-items:center; gap:9px; font-size:13px; color:var(--ink); background:var(--soft); padding:12px; margin-bottom:14px }
.lab-notice svg { color:var(--brand) }
.retrieval-result { border-top:1px solid var(--line); padding-top:16px; margin-top:20px }
.lab article { font-size:13px }
.lab article strong { display:flex; align-items:center; gap:7px; color:var(--brand) }
.lab article p { max-height:240px; overflow:auto; margin:8px 0; line-height:1.75; white-space:pre-line }
.lab details { font-size:12px; color:var(--muted) }
.lab summary { color:var(--brand); padding-block:6px }
.lab .ranking { list-style:none; padding:0; margin:0 }
.ranking li { display:flex; gap:8px; justify-content:space-between; padding:7px 0; border-top:1px solid var(--line) }
.ranking strong { color:var(--ink); font-variant-numeric:tabular-nums }
.steps { display:grid; grid-template-columns:repeat(4,minmax(0,1fr)); list-style:none; margin:25px 0; padding:0 }
.steps li { position:relative; display:grid; justify-items:center; gap:7px; color:var(--muted); font-size:12px; text-align:center }
.steps li:not(:last-child)::after { content:''; position:absolute; top:15px; width:calc(100% - 42px); left:calc(50% + 21px); background:var(--line); height:2px }
.steps li span { background:var(--bg); width:31px; height:31px; border-radius:50%; display:grid; place-items:center; font-weight:650; border:1px solid var(--line) }
.steps .current,.steps .done { color:var(--brand) }
.steps .current span,.steps .done span { background:var(--soft); border-color:var(--brand) }
.steps .done:not(:last-child)::after { background:var(--brand) }
.starter h3 { margin:0 0 7px; font-size:15px }
.starter p+p { margin-top:9px }
.new-flow,.wide,.lab fieldset button { width:100%; margin-top:12px }
.new-flow { margin-top:19px }
.workflow-state { border-top:1px solid var(--line); padding-top:16px }
.workflow-state strong { color:var(--brand) }
.workflow-state button { font-size:12px; padding:6px 9px; min-height:32px }
.lab fieldset { min-width:0; border:0; padding:0; margin:17px 0 12px }
.lab legend { font-weight:600; font-size:14px; margin-bottom:12px; padding:0 }
.field-grid { display:grid; grid-template-columns:repeat(auto-fit,minmax(min(100%,160px),1fr)); gap:12px }
.lab fieldset:disabled { color:var(--muted) }
.workflow-sessions,.workflow-actions:not(:empty) { margin-top:16px }
.session-list { margin-top:10px; max-height:300px; overflow:auto; gap:8px }
.session-list button { padding:12px; text-align:left; display:grid; justify-content:stretch; gap:3px }
.session-list span { font-size:12px; color:var(--muted) }
.session-list button[aria-pressed=true] { background:var(--soft); border-color:var(--brand) }
.lab pre { font-size:11px; white-space:pre-wrap; word-break:break-all; max-height:260px; overflow:auto }
.danger { color:color-mix(in srgb,#f05458 73%,var(--ink)) }
@container lab (max-width:760px) {
  .lab-grid { grid-template-columns:minmax(0,1fr) }
}
@container lab (max-width:450px) {
  .lab-card { padding:16px }
  .lab-icon { width:36px; height:36px; border-radius:10px }
  .panel-title { gap:9px }
  .panel-title h2 { font-size:16px }
  .panel-title .muted { font-size:12px }
  .steps li { font-size:11px }
  .lab :is(input,select) { font-size:16px }
}
</style>
