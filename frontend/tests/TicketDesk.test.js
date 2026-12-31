import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import TicketDesk from '@/components/TicketDesk.vue'
import { apiFetch } from '@/api/auth.js'

vi.mock('@/api/auth.js', () => ({ apiFetch: vi.fn() }))

const base = '/api/support-tickets'
const seed = { title: '无法访问控制台', description: '测试租户报错', product: 'OCI' }
const at = '2026-01-02T03:04:05Z'
const draft = {
  ...seed, category: 'ACCESS', impact: 'MEDIUM', ticketId: 'DEMO-SR-first', requestId: 'request-one',
  scope: 'LOCAL_COURSE_DEMO', status: 'DRAFT', createdAt: at, updatedAt: at, timeline: [{ type: 'CREATED', at }]
}
const response = data => Response.json(data)
const lastBody = () => JSON.parse(apiFetch.mock.lastCall[1].body)
let page
function button(label) {
  const target = page.findAll('button').find(b => b.text() === label)
  if (!target) throw new Error('Missing button: ' + label)
  return target
}
async function start(props = {}) {
  page = mount(TicketDesk, { props: { active: true, userId: 'alice', ...props } })
  await flushPromises()
}
async function click(label) {
  await button(label).trigger('click')
  await flushPromises()
}
beforeEach(() => apiFetch.mockReset())
afterEach(() => page?.unmount())

it('loads only while visible and preserves unsaved input until the user accepts a replacement', async () => {
  await start({ active: false })
  expect(apiFetch).not.toHaveBeenCalled()
  apiFetch.mockResolvedValueOnce(response([]))
  await page.setProps({ active: true })
  await flushPromises()
  expect(page.text()).toContain('还没有工单')
  await click('新建工单')
  await page.get('form input').setValue('已编辑的标题')
  await page.setProps({ active: false, seed: { ...seed, product: 'MYSQL' } })
  await page.setProps({ active: true })
  expect(page.get('form input').element.value).toBe('已编辑的标题')
  await click('替换内容')
  expect(page.get('form input').element.value).toBe(seed.title)
  expect(page.get('form select').element.value).toBe('MYSQL')
  await page.setProps({ seed: { ...seed, title: '新内容' } })
  await click('保留原文')
  expect(page.get('form input').element.value).toBe(seed.title)
  expect(apiFetch).toHaveBeenCalledTimes(1)
})

it('requires explicit submit, follow-up and close confirmations and shows the resulting timeline', async () => {
  await start({ seed })
  apiFetch.mockImplementationOnce((_, options) => response({ ...draft, ...JSON.parse(options.body) }))
  await page.get('form').trigger('submit')
  await flushPromises()
  const submitted = { ...draft, ...lastBody(), status: 'SUBMITTED', timeline: [...draft.timeline, {type:'SUBMITTED', at}] }
  expect(apiFetch.mock.lastCall[0]).toBe(base)
  expect(submitted.requestId).toBeTruthy()
  await click('提交工单')
  await click('取消')
  await click('提交工单')
  expect(apiFetch).toHaveBeenCalledTimes(1)
  apiFetch.mockResolvedValueOnce(response(submitted))
  await click('确认提交')
  expect(apiFetch.mock.lastCall[0]).toBe(base + '/' + draft.ticketId + '/submit')
  expect(lastBody()).toEqual({confirmed:true})
  await page.get('textarea').setValue('补充错误码 403')
  await click('追加说明')
  expect(apiFetch).toHaveBeenCalledTimes(2)
  let updated
  apiFetch.mockImplementationOnce((_, options) => {
    const {requestId, message} = JSON.parse(options.body)
    updated = {...submitted, timeline:[...submitted.timeline, {type:'FOLLOWUP', at, requestId, message}]}
    return response(updated)
  })
  await click('确认追加')
  expect(lastBody()).toMatchObject({confirmed:true, requestId: expect.any(String), message:'补充错误码 403'})
  expect(page.get('aside').text()).toContain('补充错误码 403')
  expect(page.get('textarea').element.value).toBe('')
  await click('关闭工单')
  expect(apiFetch).toHaveBeenCalledTimes(3)
  apiFetch.mockResolvedValueOnce(response({...updated,status:'CLOSED',timeline:[...updated.timeline,{type:'CLOSED',at}]}))
  await click('确认关闭')
  expect(apiFetch.mock.lastCall[0]).toBe(base + '/' + draft.ticketId + '/close')
  expect(page.find('textarea').exists()).toBe(false)
  expect(page.findAll('aside li')).toHaveLength(4)
  expect(page.emitted('changed')).toHaveLength(4)
  expect(sessionStorage.length).toBe(0)
})

it('rejects credentials locally before sending or storing a draft and accepts redacted MySQL diagnostics', async () => {
  await start({ seed: { ...seed, description: 'password: test-value' } })
  await page.get('form').trigger('submit')
  expect(page.get('[role=alert]').text()).toContain('密码')
  expect(apiFetch).not.toHaveBeenCalled()
  expect(sessionStorage.length).toBe(0)
  await page.get('textarea').setValue('ERROR 1045 (28000): Access denied (using password: YES)')
  apiFetch.mockResolvedValueOnce(response({...draft, scope:'UNEXPECTED'}))
  await page.get('form').trigger('submit')
  await flushPromises()
  expect(apiFetch).toHaveBeenCalledTimes(1)
  expect(page.text()).toContain('待核实')
  expect(page.emitted('changed')).toBeUndefined()
})

it('guards against double clicks and explicitly retries the same draft after a lost response', async () => {
  await start({ seed })
  let fail
  apiFetch.mockImplementationOnce(() => new Promise((_, reject) => { fail = reject }))
  await page.get('form').trigger('submit')
  await page.get('form').trigger('submit')
  expect(apiFetch).toHaveBeenCalledTimes(1)
  const body = lastBody()
  fail(new Error('offline'))
  await flushPromises()
  expect(page.text()).toContain('待核实')
  apiFetch.mockResolvedValueOnce(response([]))
  await click('核实结果')
  expect(apiFetch.mock.lastCall[1].method).toBe('GET')
  apiFetch.mockResolvedValueOnce(response({ ...draft, ...body }))
  await click('重试原请求')
  expect(lastBody()).toEqual(body)
  expect(page.emitted('changed')).toHaveLength(1)
  expect(sessionStorage.length).toBe(0)
})

it('reconciles an unresolved draft for the original account only, without automatically replaying writes', async () => {
  await start({ seed })
  apiFetch.mockRejectedValueOnce(new Error('offline'))
  await page.get('form').trigger('submit')
  await flushPromises()
  const created = { ...draft, ...lastBody() }
  page.unmount()
  apiFetch.mockResolvedValueOnce(response([]))
  await start({userId: 'bob'})
  expect(page.text()).not.toContain(seed.title)
  expect(page.text()).not.toContain('待核实')
  page.unmount()
  apiFetch.mockResolvedValueOnce(response([created]))
  await start()
  expect(page.get('article').text()).toContain(seed.title)
  expect(apiFetch.mock.calls.map(([,options]) => options.method)).toEqual(['POST','GET','GET'])
  expect(sessionStorage.length).toBe(0)
})

it('keeps search and status when paging and ignores late responses from an older search', async () => {
  let resolveOld
  apiFetch.mockImplementationOnce(() => new Promise(resolve => { resolveOld = resolve }))
  await start()
  await page.get('input[type=search]').setValue('OCI & test')
  apiFetch.mockResolvedValueOnce(response([]))
  await page.get('input[type=search]').trigger('keydown.enter')
  await flushPromises()
  expect(apiFetch.mock.lastCall[0]).toContain('q=OCI+%26+test')
  const rows = Array.from({length:12}, (_,i) => ({...draft, ticketId:'DEMO-SR-' + i}))
  apiFetch.mockResolvedValueOnce(response(rows))
  await page.get('select').setValue('DRAFT')
  await flushPromises()
  resolveOld(response([]))
  await flushPromises()
  expect(page.findAll('.desk-row')).toHaveLength(12)
  apiFetch.mockResolvedValueOnce(response([draft]))
  await click('加载更多工单')
  const params = new URL(apiFetch.mock.lastCall[0],'http://localhost').searchParams
  expect(Object.fromEntries(params)).toEqual({ limit:'12', q:'OCI & test', status:'DRAFT', before:'DEMO-SR-11' })
  expect(page.findAll('.desk-row')).toHaveLength(13)
})

it('requires current detail before writing, and preserves the note when a refresh fails', async () => {
  const submitted = { ...draft, status:'SUBMITTED' }
  apiFetch.mockResolvedValueOnce(response([draft])).mockResolvedValueOnce(response(submitted))
  await start()
  await page.get('.desk-row').trigger('click')
  await flushPromises()
  expect(apiFetch.mock.lastCall[0]).toBe(base + '/' + draft.ticketId)
  await page.get('textarea').setValue('仅测试环境出现')
  apiFetch.mockRejectedValueOnce(new Error('offline'))
  await page.get('[aria-label="刷新工单"]').trigger('click')
  await flushPromises()
  expect(button('追加说明').element.disabled).toBe(true)
  apiFetch.mockResolvedValueOnce(response(submitted))
  await page.get('[aria-label="刷新工单"]').trigger('click')
  await flushPromises()
  expect(button('追加说明').element.disabled).toBe(false)
  expect(page.get('textarea').element.value).toBe('仅测试环境出现')
})

it('prefills a likely category while keeping the fields editable and warning about live incidents', async () => {
  await start({ seed: { ...seed, title: 'OCI 账单费用突然增加' } })
  const category = page.findAll('form select')[1]
  expect(category.element.value).toBe('BILLING')
  expect(page.get('textarea').attributes('placeholder')).toContain('账单周期')
  await category.setValue('CONFIGURATION')
  expect(page.get('textarea').attributes('placeholder')).toContain('复现步骤')
  await page.get('textarea').setValue('生产数据库不可用')
  expect(page.text()).toContain('请立即联系')
  expect(apiFetch).not.toHaveBeenCalled()
})

it('does not put credentials pasted into search in the request URL', async () => {
  apiFetch.mockResolvedValueOnce(response([]))
  await start()
  const search = page.get('input[type=search]')
  await search.setValue('API Key = demo-example')
  await search.trigger('keydown.enter')
  expect(page.get('[role=alert]').text()).toContain('凭据')
  expect(apiFetch).toHaveBeenCalledTimes(1)
})

it('defaults keyboard focus to cancel and restores it on Escape without a mutation', async () => {
  apiFetch.mockResolvedValueOnce(response([draft])).mockResolvedValueOnce(response(draft))
  page = mount(TicketDesk, { attachTo: document.body, props: { active: true } })
  await flushPromises()
  await page.get('.desk-row').trigger('click')
  await flushPromises()
  await click('关闭工单')
  expect(document.activeElement).toBe(button('取消').element)
  await button('取消').trigger('keydown.esc')
  await flushPromises()
  expect(document.activeElement).toBe(button('关闭工单').element)
  expect(apiFetch).toHaveBeenCalledTimes(2)
})
