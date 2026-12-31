import { createIndex } from './search.js'
export const { articles, search, answer } = createIndex(__GUIDES__)
export const products = {OCI:'OCI 云基础设施',DATABASE:'Oracle Database',MYSQL:'MySQL',FUSION:'Fusion Cloud',SUPPORT:'服务指南'}
export const standalone = import.meta.env.MODE === 'demo'
export const isDemo = standalone || location.hash === '#demo'
export const demoKey = 'cloudstack.demo.v1'
export const hasSecret = value => /(?:access[_ -]?token|private[_ -]?key|验证码|令牌|私钥|password|passwd|pwd|token|secret|api[_ -]?key|secret[_ -]?key|密码|口令|密钥)["']?\s*(?:[：:=]|为|是|\bis\b)\s*\S+|bearer\s+\S+|\bsk-[a-z0-9_-]{20,}|-----BEGIN .*PRIVATE KEY|jdbc:|(?:mysql|oracle|postgres(?:ql)?|mongodb(?:\+srv)?):\/\//i.test(value.replace(/\busing password: (?:YES|NO)(?=$|[\s),。，])/gi,''))
export function detectProduct(value) {
  if (/mysql|\b(2002|2003|1045)\b/i.test(value)) return 'MYSQL'
  if (/fusion/i.test(value)) return 'FUSION'
  if (/ora[- ]?\d|database|数据库/i.test(value)) return 'DATABASE'
  return 'OCI'
}
