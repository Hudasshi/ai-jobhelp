import { createHmac, randomUUID } from 'node:crypto'
import { spawnSync } from 'node:child_process'
import { mkdir, writeFile } from 'node:fs/promises'
import { resolve, relative, isAbsolute } from 'node:path'
import { setTimeout as delay } from 'node:timers/promises'

export const base = process.env.API_BASE || 'http://127.0.0.1:8080'
export const password = 'Review123456'

export async function guard() {
  const schema = process.env.JOBHELPER_REVIEW_SCHEMA
  const jdbc = process.env.DB_URL || ''
  if (!['127.0.0.1', 'localhost'].includes(new URL(base).hostname)
      || !/^ai_jobs_review_[A-Za-z0-9_]+$/.test(schema || '')
      || !jdbc.startsWith(`jdbc:mysql://127.0.0.1:3306/${schema}?`)
      || process.env.AI_MOCK_MODE !== 'always'
      || process.env.REDIS_PORT !== '6389') {
    throw new Error('拒绝运行：必须加载 review-env.ps1，使用独立本机数据库/Redis及演示 AI。')
  }
  const health = await request('GET', '/ping')
  expect(health.data?.mode === 'demo', '后端必须报告本地演示模式')
}

export function expect(condition, message) {
  if (!condition) throw new Error(message)
}

export async function request(method, path, { token, body, form, raw } = {}) {
  const headers = {}
  if (token) headers.Authorization = `Bearer ${token}`
  if (body !== undefined || raw !== undefined) headers['Content-Type'] = 'application/json'
  const response = await fetch(base + path, {
    method, headers, body: form || raw || (body === undefined ? undefined : JSON.stringify(body)),
    signal: AbortSignal.timeout(20000)
  })
  const json = await response.json()
  return { http: response.status, ...json }
}

export async function ok(method, path, options = {}) {
  const result = await request(method, path, options)
  expect(result.http === 200 && result.code === 0,
    `${method} ${path}: HTTP=${result.http}, code=${result.code}, msg=${result.msg}`)
  return result.data
}

export function denied(result) {
  expect([403, 404].includes(result.code), `必须拒绝他人资源，实际 HTTP=${result.http}, code=${result.code}`)
}

export async function createAccount(prefix = 'rv') {
  const username = `${prefix}_${randomUUID().replaceAll('-', '').slice(0, 10)}`
  const login = await ok('POST', '/api/auth/register', { body: { username, password } })
  const profile = await ok('GET', '/api/user/profile', { token: login.token })
  return { username, token: login.token, id: profile.id }
}

export async function adminLogin() {
  return (await ok('POST', '/api/auth/login', { body: { username: 'admin', password: 'admin123' } })).token
}

export async function purgeAccount(account, adminToken) {
  await ok('PUT', `/api/admin/users/${account.id}/status`, { token: adminToken, body: { status: 1 } })
  await ok('DELETE', '/api/user/data', { token: account.token, body: { username: account.username } })
  const counts = sql(`SELECT 'active_user',COUNT(*) FROM \`user\` WHERE id=${Number(account.id)} AND deleted=0
    UNION ALL SELECT 'ability_entry',COUNT(*) FROM ability_entry WHERE user_id=${Number(account.id)}
    UNION ALL SELECT 'user_resume',COUNT(*) FROM user_resume WHERE user_id=${Number(account.id)}
    UNION ALL SELECT 'job_target',COUNT(*) FROM job_target WHERE user_id=${Number(account.id)}
    UNION ALL SELECT 'delivery_record',COUNT(*) FROM delivery_record WHERE user_id=${Number(account.id)}
    UNION ALL SELECT 'mock_interview_record',COUNT(*) FROM mock_interview_record WHERE user_id=${Number(account.id)}
    UNION ALL SELECT 'ai_task',COUNT(*) FROM ai_task WHERE user_id=${Number(account.id)}
    UNION ALL SELECT 'resume_diagnose_record',COUNT(*) FROM resume_diagnose_record WHERE user_id=${Number(account.id)}
    UNION ALL SELECT 'ai_call_log',COUNT(*) FROM ai_call_log WHERE user_id=${Number(account.id)}`)
  expect(counts.split('\n').filter(Boolean).every((row) => row.endsWith('\t0')), `注销关联数据未清理：${counts}`)
  expect(sql(`SELECT deleted FROM \`user\` WHERE id=${Number(account.id)}`) === '1', '需求规定 user 逻辑注销标记必须保留')
  return counts
}

// 只允许审查 SELECT；密码通过子进程环境传递，绝不进入命令行或报告。
export function sql(query) {
  expect(/^\s*SELECT\b/i.test(query) && !/;\s*\S/.test(query), '此辅助函数仅允许单条 SELECT')
  const executable = process.env.REVIEW_MYSQL || 'D:\\mysql\\mysql5.7\\bin\\mysql.exe'
  const result = spawnSync(executable, ['--host=127.0.0.1', '--port=3306',
    `--user=${process.env.DB_USERNAME}`, `--database=${process.env.JOBHELPER_REVIEW_SCHEMA}`,
    '--default-character-set=utf8mb4', '--batch', '--skip-column-names'], {
    input: query, encoding: 'utf8', env: { ...process.env, MYSQL_PWD: process.env.DB_PASSWORD }
  })
  expect(result.status === 0, `隔离库 SQL 核验失败（exit=${result.status}）`)
  return result.stdout.replaceAll('\r\n', '\n').trim()
}

export function expiredToken(userId, role = 'user') {
  const header = Buffer.from(JSON.stringify({ alg: 'HS256', typ: 'JWT' })).toString('base64url')
  const payload = Buffer.from(JSON.stringify({ sub: String(userId), role,
    iat: Math.floor(Date.now() / 1000) - 7200, exp: Math.floor(Date.now() / 1000) - 3600 })).toString('base64url')
  return `${header}.${payload}.${createHmac('sha256', process.env.JWT_SECRET).update(`${header}.${payload}`).digest('base64url')}`
}

export async function waitTask(token, taskId) {
  for (let attempt = 0; attempt < 80; attempt++) {
    const task = await ok('GET', `/api/task/${taskId}`, { token })
    if (['FAIL', 'SUCCESS'].includes(task.status)) return task
    await delay(150)
  }
  throw new Error(`隔离任务 ${taskId} 未进入终态`)
}

export function formFile(name, content) {
  const form = new FormData()
  form.append('file', new Blob([content]), name)
  return form
}

export async function writeEvidence(name, data) {
  const directory = resolve(process.env.JOBHELPER_REVIEW_RUN || '')
  const project = resolve(import.meta.dirname, '../..')
  const fromProject = relative(project, directory)
  expect(fromProject && !fromProject.startsWith('..') && !isAbsolute(fromProject), '报告必须保存在项目目录内')
  await mkdir(directory, { recursive: true })
  await writeFile(resolve(directory, name), JSON.stringify(data, null, 2), 'utf8')
}
