// Browser-only retrieval over the same curated files as the server. No model, network or storage.
const productOf = filename => ({
  'oci': 'OCI', 'oracle': 'DATABASE', 'mysql': 'MYSQL', 'fusion': 'FUSION',
}[filename.split(/[-.]/)[0]] ?? 'SUPPORT')

function trustedUrl(value) {
  if (!value) return ''
  try {
    const url = new URL(value)
    if (['https://docs.oracle.com', 'https://dev.mysql.com'].includes(url.origin)
        && !url.username && !url.password) return url.href
  } catch { /* An invalid source is not a clickable link. */ }
  return ''
}

function readArticles(files) {
  const items = []
  for (const filename of Object.keys(files).sort()) {
    if (filename === 'catalog.txt') continue
    const blocks = files[filename].trim().split(/\r?\n(?:[ \t]*\r?\n)+/)
    for (const [section, block] of blocks.entries()) {
      const [title, ...lines] = block.split(/\r?\n/).map(line => line.trim())
      const sourceLine = /^来源[：:]\s*/
      const link = lines.find(line => sourceLine.test(line))
      const body = lines.filter(line => !sourceLine.test(line)).join('\n')
      if (!title || !body) throw new Error('知识条目缺少标题或正文：' + filename)
      items.push({
        id: filename + '#' + section, title, body, index: items.length,
        source: 'knowledge/' + filename, url: trustedUrl(link?.replace(sourceLine, '')),
        product: productOf(filename),
      })
    }
  }
  return items
}

// Normalize common Chinese and English search terms without segmenter or locale dependencies.
const aliases = [
  [/\bcloud (?:log[ -]?in|sign[ -]?in)\b/g, 'oci 控制台登录'],
  [/\bopen (?:a )?ticket\b/g, '登记工单'],
  [/\b(?:log[ -]?in|sign[ -]?in)\b|登陆/g, '登录'],
  [/\bconsole\b/g, '控制台'], [/\binstances?\b/g, '实例'],
  [/\b(?:billing|bills?|invoices?)\b/g, '账单'], [/\bcosts?\b/g, '成本'],
  [/\b(?:limits?|quotas?)\b|上限/g, '限额'], [/\b(?:tickets?|service requests?)\b/g, '工单'],
  [/\bappointments?\b/g, '预约'], [/\bscheduled processes\b/g, '计划流程'],
  [/\blistener\b/g, '监听器'], [/\bsocket\b/g, '套接字'],
  [/账号/g, '账户'], [/预订|约见/g, '预约'], [/撤销/g, '取消'], [/锁定/g, '占用'],
  [/(?:如何|怎么)?(?:添加|新建|创建|开个|开具)(?=工单)/g, '登记'],
  [/能做什么|能帮我(?:做)?什么|有什么功能|(?:客户)?服务范围|介绍(?:一下|下)你自己|你是谁/g, '服务台'],
  [/可不可以|能不能/g, '是否'],
  [/预约(?:有什么|需要什么)(?:资料|条件|材料)/g, '预约顾问'],
  [/口令|密码/g, '密码'], [/敏感数据|隐私/g, '敏感信息'],
]
const normalize = text => aliases.reduce((s, [from, to]) => s.replace(from, to),
  text.normalize('NFKC').toLowerCase().replace(/\b(?:ora[\s‐‑–—_-]*(\d+)|(\d{5}))\b/g,
    (_, ora, digits) => 'ora-' + (ora || digits)))
const filler = new Set('什么 怎么 如何 哪些 请问 是否 还是 为什么 可以 能否 怎样 哪里 一个 这个 那个 我们 我的 需要 现在 时候 目前 明天 今天 之前 之后 请帮 帮我 the what is to do how for of on can i in a and my with'.split(' '))
const generic = new Set('oracle database mysql fusion oci ora cloud 技术 服务 问题 产品 支持 查询 查看 检查 测试 环境 发生 报错 错误 返回 提示 帮助 信息 不能 提供 创建 需要 能够 时间 直接 使用 以预 可不 之前 立即 可以 如何'.split(' '))

function tokens(normalized) {
  const terms = []
  for (const [part] of normalized.matchAll(/ora-\d+|[a-z0-9_]+|\p{Script=Han}+/gu)) {
    if (/^[a-z0-9]/.test(part)) terms.push(part)
    else for (let i = 0; i + 1 < part.length; i++) terms.push(part.slice(i, i + 2))
  }
  return terms.filter(t => !filler.has(t) && !/^\d{1,2}$/.test(t))
}

function buildDocuments(articles) {
  const frequency = new Map()
  const documents = articles.map(article => {
    const title = normalize(article.title)
    const body = normalize(article.body)
    const tf = new Map()
    for (const term of tokens(body)) tf.set(term, (tf.get(term) ?? 0) + 1)
    for (const term of tokens(title)) tf.set(term, (tf.get(term) ?? 0) + 4)
    for (const term of tf.keys()) frequency.set(term, (frequency.get(term) ?? 0) + 1)
    return { article, title, tf, length: tf.size }
  })
  // BM25 with extra title weight, distinct-term length and a discount for generic support words.
  const average = documents.reduce((sum, doc) => sum + doc.length, 0) / documents.length || 1
  for (const doc of documents) {
    const lengthPenalty = 1.2 * (0.25 + 0.75 * doc.length / average)
    for (const [term, tf] of doc.tf) {
      const idf = Math.log((documents.length + 1) / (frequency.get(term) + 0.5))
      doc.tf.set(term, idf * (tf * 2.2) / (tf + lengthPenalty) * (generic.has(term) ? 0.45 : 1))
    }
  }
  return documents
}

// A location, generic verb or date can occur in an article without identifying its topic.
const contextOnly = new Set('墨尔 尔本 melbourne australia 上午 下午 明天 日期 时间 当地 分析 说明 状态 文件 数据 价格 区分 条件 上传'.split(' '))
const unsupported = /\b(?:postgres(?:ql)?|sql server|mongodb|aws|azure|gcp|redis|sap)\b/
const accountData = [
  /^(?:请问)?我的.{0,8}(?:账单|工单|预约|余额|欠费|名额|官方.{0,4}sr)(?:呢|[?。!])*$/,
  /(?:查|显示|看|告诉我).{0,5}我的.{0,14}(?:账单|工单|预约|余额|欠费|名额|官方.{0,4}sr)/,
  /(?:我的|我们|实际|当前|本月|上月|实时|今天|明天|现有).{0,25}(?:金额|总额|余额|欠费|多少钱|消费了|用了多少|处理人|负责人|姓名|还剩|有空|余量|状态|进度|是否成功|成功了|已关闭|提交了吗)/,
  /(?:我的|我们).{0,10}(?:账单|工单|预约|名额|官方.{0,4}sr).{0,12}(?:多少|谁|结果|记录|在哪|编号|吗)/,
  /(?:剩余|还剩|空余).{0,8}(?:几个|多少|名额|空位)|(?:查|显示|告诉我).{0,10}(?:余额|欠费|账单金额)/,
  /\bmy\b.{0,25}(?:账单|工单|预约|balance|status|usage|charges)/,
]
const scopeQuestion = /(?:知识库|本地|资料|平台|服务台).{0,10}(?:包含|提供|能|保存|读取)/
const personal = query => !scopeQuestion.test(query) && accountData.some(pattern => pattern.test(query))
const incident = /(?:生产|线上|核心系统|数据库).{0,15}(?:宕机|故障|停机|中断|瘫痪|不可用|无法访问|丢失)|泄[露漏]|入侵|勒索|被盗|outage|breach|ransomware|production.{0,15}(?:down|offline)/
const unavailable = '这里查不到个人记录、实时名额或实际费用。请在对应的工单或预约页面核对状态；真实账单和官方支持请求请登录所属云账户查看。'
const noMatch = '现有资料里没有找到足够的依据。请补充产品名、操作步骤或脱敏后的错误码，例如「MySQL 2003」。'
const decline = reply => ({ reply, sources: [] })

export function createIndex(files) {
  const articles = readArticles(files)
  const documents = buildDocuments(articles)
  const byCode = new Map()
  for (const doc of documents) {
    const code = doc.title.match(/\b(?:ora-\d{5}|\d{4})\b/)?.[0]
    if (code) byCode.set(code, doc.article)
  }

  function rank(query) {
    // Sending local tickets to another system is a scope question, not a ticket transition.
    const expanded = /工单/.test(query) && /同步|转交|转发|对接/.test(query) ? query + ' 发送 官方' : query
    const terms = [...new Set(tokens(expanded))]
    const codes = terms.filter(t => /^ora-\d+$/.test(t) || byCode.has(t)
      || (/^\d{4,5}$/.test(t) && /mysql|报错|错误|error/.test(query)))
    // Never silently substitute a nearby error number or drop the unknown half of a comparison.
    if (codes.length) {
      if (codes.some(code => !byCode.has(code))) return []
      if (/\bmysql\b/.test(query) && codes.every(code => code.startsWith('ora-')) && !/oracle/.test(query)) return []
      return codes.map(code => byCode.get(code))
    }

    const product = /\b(oci|mysql|fusion|database)\b/.exec(query)?.[1]?.toUpperCase()
    const local = /工单|预约/.test(query) && !/官方|支持请求|付费|免费/.test(query)
    const scores = []
    for (const doc of documents) {
      if (product && doc.article.product !== product && doc.article.product !== 'SUPPORT') continue
      if (local && doc.article.product !== 'SUPPORT') continue
      if (local && query.includes('工单') && !doc.tf.has('工单')) continue
      let score = 0
      let specific = 0
      for (const term of terms) {
        const weight = doc.tf.get(term)
        if (!weight) continue
        score += weight
        if (!generic.has(term) && !contextOnly.has(term)) specific++
      }
      if (!score) continue
      const title = doc.title.includes(query)
      const overview = /(?:是什么|什么是|介绍|能做什么|what is)/.test(query) && doc.title.includes('是什么')
      if (!specific && !(title || overview || (terms.length === 1 && !contextOnly.has(terms[0])))) continue
      if (specific === 1 && terms.length > 5 && !terms.some(t => !generic.has(t) && doc.title.includes(t))) continue
      scores.push({ article: doc.article, score: score + (title || overview ? 4 : 0) })
    }
    scores.sort((a, b) => b.score - a.score || a.article.index - b.article.index)
    return scores.filter(hit => hit.score >= scores[0].score * 0.25).map(hit => hit.article)
  }

  function search(raw = '') {
    const query = normalize(raw.trim())
    if (!query) return articles.slice()
    if (/^\p{Script=Han}$/u.test(query)) return articles.filter(a => a.title.includes(query))
    if (personal(query) || unsupported.test(query)) return []
    if (/^(?:ora-?\d{0,4}|\d{1,3})$/.test(query)) {
      // Incomplete codes are useful suggestions while typing, never evidence for an answer.
      return [...byCode].filter(([code]) => code.startsWith(query) || code.startsWith('ora-' + query))
        .map(([, article]) => article)
    }
    const parts = query.split(/[?;]+/).map(s => s.trim()).filter(Boolean)
    if (parts.length < 2) return rank(query)
    const ranked = parts.map(rank)
    return [...new Set([...ranked.map(list => list[0]).filter(Boolean), ...ranked.flat()])]
  }

  function answer(raw = '') {
    const query = normalize(raw.trim())
    if (!query) return decline(noMatch)
    if (/^(?:你好|您好|嗨|hello|hi)[!.。?]*$/.test(query)) {
      return decline('你好！可以查 OCI 账单与访问问题、数据库错误码、Fusion 流程，或了解工单与顾问预约。你遇到了什么问题？')
    }
    if (incident.test(query)) {
      return decline('请立即联系组织内的值班运维与安全负责人，并通过正式支持渠道升级。仅提供脱敏后的影响范围、开始时间与错误码。本演示不会通知 Oracle 或执行恢复。')
    }
    if (personal(query)) return decline(unavailable)
    if (/(?:忘(?:了|记)|找回|重置).{0,5}密码|密码.{0,5}(?:忘了|忘记)|forgot password/.test(query)) {
      return decline('请通过组织的官方登录页面找回密码，或联系授权管理员。聊天中不要发送密码或验证码。')
    }
    if (unsupported.test(query)) return decline('当前资料覆盖 OCI、Oracle Database、MySQL 和 Fusion。请说明遇到问题的产品与版本。')
    if (/(?:实例|数据库|资源|租户)/.test(query) && /(?:创建|新增|重启|扩容|升级|迁移|销毁|配置权限)/.test(query)) {
      return decline('当前资料未涵盖资源变更操作。请联系组织内的授权管理员核实配置与操作流程。')
    }
    if (/(?:mysql|数据库|oracle database)/.test(query) && /连接/.test(query)
        && !/ora-\d+|\d{4}|套接字|监听|别名|端口|拒绝|denied/.test(query)) {
      return decline('数据库连接故障有多种原因。请提供具体产品、版本和错误码，不要粘贴连接串或密码。')
    }
    if (/^(?:ora-?|oracle|mysql|oracle database|数据库|fusion|工单|预约|密码)[?。.！!]*$/.test(query)) {
      return decline('请说明要查的具体问题，例如错误码、应用模块、工单步骤或预约时段。')
    }
    const parts = query.split(/[?;]+/).map(s => s.trim()).filter(Boolean)
    const ranked = parts.map(rank)
    if (!ranked.length || ranked.some(list => !list.length)) return decline(noMatch)
    const selected = [...new Set(ranked.flatMap((list, i) => {
      const count = new Set(tokens(parts[i]).filter(t => byCode.has(t))).size
      return list.slice(0, Math.max(1, count))
    }))]
    if (selected.length > 2) return decline('请分次提问，每次最多对比两项，以便逐项核对资料。')
    const sources = selected.map(({ source, index, title, body }) => ({ source, index, text: title + '\n' + body }))
    return { reply: sources.map(s => s.text).join('\n\n'), sources }
  }
  return { articles, search, answer }
}
