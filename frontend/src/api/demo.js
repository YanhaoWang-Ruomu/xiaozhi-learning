import { v4 as id } from 'uuid'
import { answer, demoKey, hasSecret } from '../guides.js'

const ok = (value, status = 200) => Response.json(value, {status})
const error = (message, status = 409) => ok({message}, status)
const time = () => new Date().toISOString()
const profile = { customerId:'DEMO001', service:'OCI技术咨询', timeZone:'Australia/Melbourne' }
function conversation(conversationId, title = '新会话') {
  return {conversationId, title, createdAt:time(), updatedAt:time(), messages:[]}
}
function turn(chat, content) {
  const result = answer(content)
  if (!chat.messages.length) chat.title = content.slice(0, 48)
  chat.updatedAt = time()
  chat.messages.push({id:id(),role:'user',content,sources:[],state:'complete'},
    {id:id(),role:'assistant',content:result.reply,sources:result.sources,state:'complete'})
  return result
}
function seed() {
  const chats = [conversation(id())]
  for (const text of ['OCI 账单费用突然增加', 'ORA-12514 连接报错', 'MySQL 1045 登录失败']) {
    const chat = conversation(id())
    turn(chat,text)
    chats.push(chat)
  }
  const tickets = [
    {title:'切换区域后看不到计算实例',description:'切换区域后实例列表为空，请协助核对区间和访问权限。',product:'OCI',category:'ACCESS',impact:'MEDIUM',status:'SUBMITTED'},
    {title:'数据库别名解析失败',description:'测试环境收到 ORA-12154，待核对本地配置。',product:'DATABASE',category:'CONFIGURATION',impact:'LOW',status:'DRAFT'},
  ].map((t,i) => {
    const at = new Date(Date.now()-(i+1)*3600000).toISOString()
    const timeline = [{type:'CREATED',at,message:'已保存草稿'}]
    if (!i) timeline.push({type:'SUBMITTED',at,message:'已提交本地工单'})
    return {...t,ticketId:'DEMO-SR-'+id(),requestId:id(),scope:'LOCAL_COURSE_DEMO',createdAt:at,updatedAt:at,timeline}
  })
  return {chats,tickets,drafts:[]}
}
function handleTickets(tickets, path, params, body) {
  const [,key,action] = path.split('/')
  if (body && hasSecret([body.title,body.description,body.message].join(' '))) return error('请删除凭据或连接串后再试。',400)
  if (!key && !body) {
    const before = params.get('before')
    const query = (params.get('q') || '').toLowerCase()
    const status = params.get('status')
    return ok(tickets.slice(before ? tickets.findIndex(t=>t.ticketId===before)+1 : 0)
      .filter(t=>(!status || status===t.status) && [t.ticketId,t.title,t.description,...t.timeline.map(e=>e.message)].join(' ').toLowerCase().includes(query))
      .slice(0,Number(params.get('limit')||30)))
  }
  const at = time()
  if (!key) {
    const existing = tickets.find(t=>t.requestId===body.requestId)
    if (existing) return Object.keys(body).every(k=>existing[k]===body[k]) ? ok(existing) : error('请求编号已占用。')
    const ticket = {...body,ticketId:'DEMO-SR-'+id(),scope:'LOCAL_COURSE_DEMO',status:'DRAFT',createdAt:at,updatedAt:at,
      timeline:[{type:'CREATED',at,message:'已保存草稿',requestId:body.requestId}]}
    tickets.unshift(ticket)
    return ok(ticket)
  }
  const t = tickets.find(t=>t.ticketId===key)
  if (!t) return error('未找到工单。',404)
  if (!body) return ok(t)
  if (body.confirmed!==true) return error('请先确认操作。',400)
  const existing = body.requestId && t.timeline.find(e=>e.requestId===body.requestId)
  if (existing) return existing.message===body.message ? ok(t) : error('请求编号已占用。')
  let type, message
  if (action==='submit' && t.status==='DRAFT') { type=t.status='SUBMITTED'; message='已提交本地工单' }
  else if (action==='close' && t.status!=='CLOSED') { type=t.status='CLOSED'; message='工单已关闭' }
  else if (action==='followups' && t.status==='SUBMITTED') { type='FOLLOWUP'; message=body.message }
  else return error('工单状态已变化，请刷新后再试。')
  t.updatedAt=at
  t.timeline.push({type,at,message,requestId:body.requestId})
  return ok(t)
}
function localDate(instant) {
  return new Intl.DateTimeFormat('sv-SE',{timeZone:profile.timeZone}).format(instant)
}
function sessions(drafts) {
  const businessDate = localDate(new Date())
  const day = n=>new Date(Date.parse(businessDate)+n*86400000).toISOString().slice(0,10)
  const booked = drafts.filter(d=>d.status==='CONFIRMED')
  const sessions = [1,2,3].flatMap(n=>{
    const appointmentDate = day(n)
    const noon = new Date(day(n-3)+'T12:00:00Z')
    const hour = Number(new Intl.DateTimeFormat('en-GB',{timeZone:profile.timeZone,hour:'numeric',hourCycle:'h23'}).format(noon))
    const releaseAt = new Date(noon.getTime()-(hour-9.5)*3600000).toISOString()
    const released = Date.parse(releaseAt)<=Date.now()
    const dailyRemaining = Math.max(0,6-booked.filter(d=>d.appointmentDate===appointmentDate).length)
    return [0,1,2,3].map(i=>{
      const pm = i%2, second = i>1, sessionId = appointmentDate+'-'+i
      const activeAppointmentCount = booked.filter(d=>d.session.sessionId===sessionId).length
      const sessionRemaining = 2-activeAppointmentCount
      const referenceRemaining = Math.min(dailyRemaining,sessionRemaining)
      return {sessionId,appointmentDate,specialistId:second?'EXP002':'EXP001',specialistName:'演示技术顾问'+(second?'乙':'甲'),
        slotId:pm?'PM':'AM',slotName:pm?'下午':'上午',startTime:pm?'14:00:00':'10:00:00',endTime:pm?'15:00:00':'11:00:00',
        totalCapacity:2,activeAppointmentCount,sessionRemaining,dailyRemaining,referenceRemaining,releaseAt,
        releaseStatus:released?'RELEASED':'NOT_RELEASED',bookable:released && referenceRemaining>0,
        bookingStatus:!released?'NOT_RELEASED':referenceRemaining?'AVAILABLE':'FULL'}
    })
  })
  return {...profile,businessDate,sessions,status:'DEMO_DATA',bookingEnabled:true}
}
function appointments(drafts,path,params,body) {
  const conversationId = params.get('conversationId')
  if (path==='appointment/sessions') return ok(sessions(drafts))
  if (path==='appointments/drafts') {
    if (!body) return ok(drafts.filter(d=>d.conversationId===conversationId))
    const session = sessions(drafts).sessions.find(s=>s.sessionId===body.sessionId && s.appointmentDate===body.appointmentDate)
    if (!session || !session.referenceRemaining) return error('场次不可用。')
    const draft = {...profile,draftId:'DRAFT-'+id(),conversationId,session,appointmentDate:session.appointmentDate,status:'PENDING_CONFIRMATION'}
    drafts.unshift(draft)
    return ok(draft)
  }
  const [,kind,key,action] = path.split('/')
  if (kind!=='drafts') {
    const draft=drafts.find(d=>d.appointmentId===kind)
    if (key!=='cancel'|| !body?.confirmed || draft?.status!=='CONFIRMED') return error('无法取消。')
    draft.status='APPOINTMENT_CANCELLED'
    return ok({...draft,status:'DEMO_CANCELLED'})
  }
  const draft=drafts.find(d=>d.draftId===key)
  if (!draft) return error('未找到草稿。',404)
  if (!body) return ok(draft)
  if (draft.status!=='PENDING_CONFIRMATION') return error('状态已更新。')
  if (action==='cancel') { draft.status='CANCELLED'; return ok(draft) }
  if (action!=='confirm' || !sessions(drafts).sessions.find(s=>s.sessionId===draft.session.sessionId)?.bookable) return error('请重新选择场次。')
  draft.status='CONFIRMED'
  draft.appointmentId='DEMO-'+id()
  return ok({...draft,status:'DEMO_CREATED'})
}
function stream(result,signal) {
  const encoder = new TextEncoder()
  const parts = result.reply.match(/[\s\S]{1,10}/gu) ?? []
  return new Response(new ReadableStream({
    async pull(controller) {
      await new Promise(resolve=>setTimeout(resolve,24))
      if (signal?.aborted) { controller.error(signal.reason); return }
      const done = !parts.length
      const payload = done ? {...result,drafts:[]} : {text:parts.shift()}
      controller.enqueue(encoder.encode('event: '+(done?'done':'token')+'\ndata: '+JSON.stringify(payload)+'\n\n'))
      if (done) controller.close()
    },
  }), {headers:{'Content-Type':'text/event-stream'}})
}
function dispatch({chats,tickets,drafts}, path,params,body,signal) {
  if (path==='auth/me') return ok({userId:'demo-local',username:'演示访客'})
  if (path.startsWith('support-tickets')) return handleTickets(tickets,path,params,body)
  if (path.startsWith('appointment')) return appointments(drafts,path,params,body)
  if (path==='conversations') {
    if (!body) return ok({items:chats.map(({messages,...header})=>header),nextCursor:null})
    const chat=conversation(body.conversationId)
    chats.unshift(chat)
    return ok(chat)
  }
  const chat=chats.find(c=>c.conversationId===(body?.conversationId||path.split('/')[1]))
  if (chat && path.endsWith('/messages')) return ok({conversation:chat,messages:chat.messages,nextCursor:null,processing:false})
  if (chat && path==='chat/stream') {
    if (hasSecret(body.message)) return error('请删除敏感内容。',400)
    return stream(turn(chat,body.message),signal)
  }
  return error('此功能需连接服务器。',404)
}
export async function localRequest(url,options) {
  const {pathname,searchParams} = new URL(url,'https://demo.invalid')
  const execute = () => {
    const raw = localStorage.getItem(demoKey)
    const db = raw ? JSON.parse(raw) : seed()
    const body = options.body ? JSON.parse(options.body) : null
    const response = dispatch(db,pathname.slice(5),searchParams,body,options.signal)
    if (!raw || (response.ok && body)) localStorage.setItem(demoKey,JSON.stringify(db))
    return response
  }
  try { return navigator.locks ? await navigator.locks.request(demoKey, execute) : execute() }
  catch { throw new Error('无法读写演示数据，请检查浏览器存储权限或重置演示。') }
}
