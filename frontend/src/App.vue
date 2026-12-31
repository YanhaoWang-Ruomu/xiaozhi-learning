<script setup>
import { onMounted, onBeforeUnmount, ref } from 'vue'
import './style.css'
import CloudArt from './components/CloudArt.vue'
import WordMark from './components/WordMark.vue'
import {isDemo} from './guides.js'
import ChatWindow from '@/components/ChatWindow.vue'
import { currentUser, login, register, logout, importBrowserHistory, resetCsrf, announceAuthChange } from '@/api/auth.js'
import { readLegacyBrowserKey } from '@/api/browserIdentity.js'
const user = ref(null)

const checking = ref(true)
const busy = ref(false)
const registering = ref(false)
const username = ref('')
const password = ref('')
const confirmation = ref('')
const notice = ref('')
const revision = ref(0)
const legacyAvailable = ref(!isDemo && Boolean(readLegacyBrowserKey()))
let generation = 0
function expired() { generation++; user.value = null; password.value = ''; confirmation.value = ''; resetCsrf() }
async function restore() {
  const ticket = ++generation
  checking.value = true
  try { const value = await currentUser(); if (ticket === generation) user.value = value }
  catch (error) { notice.value = error.message }
  finally { checking.value = false }
}
async function submit() {
  if (busy.value) return
  const name = username.value.trim().toLowerCase()
  if (!/^[a-z0-9_]{3,32}$/.test(name)) { notice.value = '用户名使用3到32位英文字母、数字或下划线。'; return }
  if (password.value.length < 12 || new TextEncoder().encode(password.value).length > 72) { notice.value = '密码至少12个字符，UTF-8长度不超过72字节。'; return }
  if (registering.value && password.value !== confirmation.value) { notice.value = '两次密码不一致。'; return }
  busy.value = true
  notice.value = ''
  try {
    const credentials = { username: name, password: password.value }
    if (registering.value) { await register(credentials); registering.value = false; notice.value = '注册成功，请输入密码登录。' }
    else { user.value = await login(credentials); revision.value++; announceAuthChange() }
  } catch (error) { notice.value = error.message }
  finally { password.value = ''; confirmation.value = ''; busy.value = false }
}
async function signOut() {
  if (busy.value || !window.confirm('退出登录？已经提交的请求可能仍在后台处理，重新登录后可查询结果。')) return
  busy.value = true
  try { await logout(); expired(); notice.value = '已退出登录。'; announceAuthChange() }
  catch (error) { notice.value = error.message }
  finally { busy.value = false }
}
async function importOld() {
  if (busy.value || !window.confirm('将本浏览器密钥对应的旧会话及关联草稿归入当前账号？导入后其他账号不能再次领取。请确认这些记录属于你。')) return
  busy.value = true
  try {
    const key = readLegacyBrowserKey()
    if (!key) throw new Error('此浏览器没有可用的旧会话凭据。')
    const result = await importBrowserHistory(key)
    notice.value = `已导入 ${result.importedCount} 个旧会话。没有归属凭据的旧记录不会自动分配。`
    revision.value++
  } catch (error) { notice.value = error.message }
  finally { busy.value = false }
}
function changed(event) {
  if (!isDemo && event.key === 'enterprise.auth.changed') { expired(); restore() }
}
onMounted(() => { window.addEventListener('enterprise-auth-expired', expired); window.addEventListener('storage', changed); restore() })
onBeforeUnmount(() => { window.removeEventListener('enterprise-auth-expired', expired); window.removeEventListener('storage', changed) })
function demo() { location.hash = 'demo'; location.reload() }
</script>
<template>
  <main v-if="checking" class="checking" role="status">正在载入工作台…</main>
  <template v-else-if="user">
    <p v-if="notice" class="global-notice" role="status">{{ notice }} <button @click="notice = ''">关闭</button></p>
    <ChatWindow :key="user.userId + ':' + revision" :user-id="user.userId" :username="user.username" :legacy="legacyAvailable" @logout="signOut" @import="importOld" />
  </template>
  <main v-else class="login-layout">
    <section class="login-intro">
      <WordMark />
      <div><h1>让技术问题，<br>有据可查。</h1><p>查询产品文档，跟进支持工单，预约技术顾问。</p></div>
      <CloudArt />
      <small>Oracle Ecosystem Support AI · 独立课程项目</small>
    </section>
    <section class="auth-card" aria-label="账号登录">
      <h2>{{ registering ? '创建账号' : '欢迎回来' }}</h2><p class="muted">登录后继续你的技术支持会话。</p>
      <form @submit.prevent="submit">
        <h3 class="sr-only">{{ registering ? '注册账号' : '登录账号' }}</h3>
        <label>用户名<input v-model="username" autocomplete="username" maxlength="32" placeholder="输入用户名" required :disabled="busy" /></label>
        <small>3–32位英文字母、数字或下划线，不区分大小写。</small>
        <label>密码<input v-model="password" type="password" :autocomplete="registering ? 'new-password' : 'current-password'" minlength="12" maxlength="72" placeholder="输入密码" required :disabled="busy" /></label>
        <small>至少12个字符，UTF-8长度不超过72字节。</small>
        <label v-if="registering">确认密码<input v-model="confirmation" type="password" autocomplete="new-password" required :disabled="busy" /></label>
        <p v-if="notice" class="form-notice" role="status">{{ notice }}</p>
        <button class="login-submit" type="submit" :disabled="busy">{{ busy ? '处理中……' : registering ? '注册' : '登录' }}</button>
        <div class="login-secondary"><button type="button" :disabled="busy" @click="registering = !registering; password = ''; confirmation = ''; notice = ''">{{ registering ? '返回登录' : '创建账号' }}</button><button type="button" :disabled="busy" @click="restore">重新检查连接</button></div>
      </form>
      <div class="auth-footer"><button type="button" class="demo-link" @click="demo">免登录，体验本地演示 →</button></div>
    </section>
  </main>
</template>
