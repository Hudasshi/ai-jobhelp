import { guard, request, ok, expect, denied, createAccount, adminLogin, purgeAccount,
  expiredToken, waitTask, formFile, writeEvidence, sql } from './review-client.mjs'

const results = []
const accounts = []
let adminToken
let configBefore

async function check(name, run) {
  try {
    const evidence = await run()
    results.push({ name, status: 'PASS', evidence })
    console.log(`PASS ${name}`)
  } catch (error) {
    results.push({ name, status: 'FAIL', evidence: error.message })
    console.log(`FAIL ${name}: ${error.message}`)
  }
}

async function main() {
  await guard()
  adminToken = await adminLogin()
  const owner = await createAccount('rv_owner')
  accounts.push(owner)
  const other = await createAccount('rv_other')
  accounts.push(other)
  const token = owner.token
  configBefore = (await ok('GET', '/api/admin/configs', { token: adminToken })).items
    .map(({ configKey, configValue }) => ({ configKey, configValue }))

  for (const path of ['/api/user/profile', '/api/ability', '/api/resume/list', '/api/diagnose/page',
    '/api/delivery/list', '/api/interview/list', '/api/admin/stats']) {
    await check(`未登录 ${path}`, async () => {
      const result = await request('GET', path)
      expect(result.http === 401 && result.code === 401, `HTTP=${result.http}, code=${result.code}`)
      return { http: result.http, code: result.code }
    })
  }
  await check('签名有效但已过期的 JWT 被拒绝', async () => {
    const result = await request('GET', '/api/user/profile', { token: expiredToken(owner.id) })
    expect(result.http === 401 && result.code === 401, `HTTP=${result.http}, code=${result.code}`)
  })
  await check('非法 JWT 被拒绝', async () => {
    const result = await request('GET', '/api/user/profile', { token: 'review-invalid-token' })
    expect(result.http === 401, `HTTP=${result.http}`)
  })
  await check('普通用户不能访问管理端', async () => {
    const result = await request('GET', '/api/admin/configs', { token })
    expect(result.http === 403 && result.reason === 'FORBIDDEN', `HTTP=${result.http}, reason=${result.reason}`)
  })
  for (const [path, body] of [
    ['/api/auth/register', { username: 'a', password: '1' }],
    ['/api/ability', { entryType: 'skill', title: ' ', detail: {} }],
    ['/api/resume/generate', { entryIds: [] }],
    ['/api/delivery', {}],
    ['/api/interview/start', {}]
  ]) {
    await check(`参数边界 ${path}`, async () => {
      const result = await request('POST', path, { token, body })
      expect(result.code === 400, `HTTP=${result.http}, code=${result.code}, msg=${result.msg}`)
    })
  }
  for (const path of ['/api/ability?page=0', '/api/resume/list?size=101',
    '/api/diagnose/page?page=0', '/api/interview/list?size=101']) {
    await check(`分页边界 ${path}`, async () => {
      const result = await request('GET', path, { token })
      expect(result.code === 400, `HTTP=${result.http}, code=${result.code}`)
    })
  }
  await check('错误 JSON 请求为参数错误而非系统 500', async () => {
    const result = await request('POST', '/api/ability', { token, raw: '{broken' })
    expect(result.http === 200 && result.code === 400, `HTTP=${result.http}, code=${result.code}, msg=${result.msg}`)
  })
  const ability = await ok('POST', '/api/ability', { token, body: {
    entryType: 'skill', title: 'Review Java', detail: { level: '熟练', years: 2 }
  } })
  const resume = await ok('POST', '/api/resume', { token, body: {
    name: 'Review isolated version', sourceType: 'upload', entryIds: [ability.id]
  } })
  const draft = await ok('POST', '/api/resume/generate', { token, body: { entryIds: [ability.id] } })
  await waitTask(token, draft.taskId)
  const delivery = await ok('POST', '/api/delivery', { token, body: {
    company: 'Review only', position: 'Java Developer', deliveryDate: new Date().toISOString().slice(0, 10),
    jdRaw: '招聘 Java Spring Boot MySQL 后端工程师，负责 RESTful API 和事务并发设计。'.repeat(2)
  } })
  const diagnosis = await ok('POST', '/api/diagnose', { token, body: {
    resumeId: resume.id, jd: 'Java Spring Boot MySQL 工程师，负责 RESTful API 和事务并发设计。'.repeat(2), deliveryId: delivery.id
  } })
  const diagnosed = await waitTask(token, diagnosis.taskId)
  const interview = await ok('POST', '/api/interview/start', { token, body: { deliveryId: delivery.id, focus: 'comprehensive' } })
  const interviewed = await waitTask(token, interview.taskId)
  const resources = [
    ['ability', `/api/ability/${ability.id}`, null],
    ['resume', `/api/resume/${resume.id}`, null],
    ['task', `/api/task/${draft.taskId}`, null],
    ['delivery', `/api/delivery/${delivery.id}`, null],
    ['diagnose', `/api/diagnose/${diagnosed.resultId}`, null],
    ['interview', `/api/interview/${interviewed.resultId}`, null]
  ]
  for (const [type, path] of resources) {
    await check(`跨用户读取 ${type}`, async () => denied(await request('GET', path, { token: other.token })))
  }
  for (const [method, path, body] of [
    ['PUT', '/api/ability', { id: ability.id, entryType: 'skill', title: 'ATTACK', detail: { level: '熟练' } }],
    ['DELETE', `/api/ability/${ability.id}`],
    ['DELETE', `/api/resume/${resume.id}`],
    ['DELETE', `/api/delivery/${delivery.id}`],
    ['PUT', `/api/diagnose/${diagnosed.resultId}/items/${ability.id}/adopt`, { adopted: true }],
    ['PUT', `/api/interview/${interviewed.resultId}/archive`]
  ]) {
    await check(`跨用户写入 ${method} ${path}`, async () => denied(await request(method, path, { token: other.token, body })))
  }
  await check('跨用户修改被拒后原数据不变', async () => {
    expect((await ok('GET', `/api/ability/${ability.id}`, { token })).title === 'Review Java', '能力条目被改变')
    await ok('GET', `/api/resume/${resume.id}`, { token })
    await ok('GET', `/api/delivery/${delivery.id}`, { token })
  })
  for (const [name, form] of [
    ['不支持扩展名', formFile('review.exe', 'test')],
    ['零字节文件', formFile('review.txt', '')],
    ['缺失 file 部分', new FormData()],
    ['超过 10MB', formFile('review.txt', Buffer.alloc(10 * 1024 * 1024 + 1, 65))]
  ]) {
    await check(`上传拒绝 ${name}`, async () => {
      const before = await ok('GET', '/api/quota/remaining', { token })
      const result = await request('POST', '/api/resume/parse', { token, form })
      const after = await ok('GET', '/api/quota/remaining', { token })
      expect(after.quotaUsed === before.quotaUsed, '非法上传不应扣配额')
      expect(result.http === 200 && result.code === 400, `HTTP=${result.http}, code=${result.code}, msg=${result.msg}`)
    })
  }
  for (const [name, filename, content] of [
    ['空白内容', 'whitespace.txt', ' \n\t '.repeat(20)],
    ['损坏 PDF', 'broken.pdf', 'not a PDF document'],
    ['损坏 DOCX', 'broken.docx', 'not a ZIP document']
  ]) {
    await check(`解析失败 ${name} 收敛状态并退款`, async () => {
      const before = await ok('GET', '/api/quota/remaining', { token })
      const submitted = await ok('POST', '/api/resume/parse', { token, form: formFile(filename, content) })
      const task = await waitTask(token, submitted.taskId)
      const version = await ok('GET', `/api/resume/${task.bizId}`, { token })
      const after = await ok('GET', '/api/quota/remaining', { token })
      const evidence = { taskId: task.taskId, taskStatus: task.status, failReason: task.failReason,
        resumeId: version.id, resumeStatus: version.status, usedBefore: before.quotaUsed, usedAfter: after.quotaUsed }
      expect(task.status === 'FAIL' && after.quotaUsed === before.quotaUsed, JSON.stringify(evidence))
      expect(version.status === 'failed', JSON.stringify(evidence))
      return evidence
    })
  }
  await check('无能力条目不能合成空白简历', async () => {
    const result = await request('POST', '/api/resume', { token: other.token,
      body: { name: 'Review empty', sourceType: 'upload', entryIds: [] } })
    expect(result.code === 400, `HTTP=${result.http}, code=${result.code}, savedId=${result.data?.id}, items=${result.data?.contentJson}`)
  })
  await check('非法配置批量更新不部分提交', async () => {
    const result = await request('PUT', '/api/admin/configs', { token: adminToken, body: { items: [
      { configKey: 'ai.timeout-ms', configValue: '12345' },
      { configKey: 'ai.max-input-tokens', configValue: 'invalid' }
    ] } })
    expect(result.code === 400, `code=${result.code}`)
    const after = (await ok('GET', '/api/admin/configs', { token: adminToken })).items
    expect(after.find((row) => row.configKey === 'ai.timeout-ms').configValue
      === configBefore.find((row) => row.configKey === 'ai.timeout-ms').configValue, '前项配置被部分提交')
  })
  await check('禁用账号旧令牌立即失效，启用后恢复', async () => {
    await ok('PUT', `/api/admin/users/${owner.id}/status`, { token: adminToken, body: { status: 0 } })
    const result = await request('GET', '/api/user/profile', { token })
    expect(result.http === 403 && result.reason === 'ACCOUNT_INVALID', `HTTP=${result.http}, reason=${result.reason}`)
    await ok('PUT', `/api/admin/users/${owner.id}/status`, { token: adminToken, body: { status: 1 } })
    await ok('GET', '/api/user/profile', { token })
  })
  console.log(`fixture IDs: owner=${owner.id}, other=${other.id}`)
}

try {
  await main()
} catch (error) {
  results.push({ name: '基础设施或前置数据', status: 'BLOCKED', evidence: error.message })
  console.error(error.message)
} finally {
  for (const account of accounts) {
    await check(`注销并 SQL 核验清理 ${account.username}`, async () => {
      const evidence = await purgeAccount(account, adminToken)
      const oldToken = await request('GET', '/api/user/profile', { token: account.token })
      expect(oldToken.http === 403 && oldToken.reason === 'ACCOUNT_INVALID', '注销令牌未失效')
      return { userId: account.id, associationCounts: evidence }
    })
  }
  if (configBefore) await check('全局配置保持原值', async () => {
    const after = (await ok('GET', '/api/admin/configs', { token: adminToken })).items
    const unchanged = configBefore.every((before) => after.find((row) => row.configKey === before.configKey)?.configValue === before.configValue)
    if (!unchanged) {
      await ok('PUT', '/api/admin/configs', { token: adminToken, body: { items: configBefore.map(({ configKey, configValue }) => ({ configKey, configValue })) } })
      const restored = (await ok('GET', '/api/admin/configs', { token: adminToken })).items
      expect(configBefore.every((before) => restored.find((row) => row.configKey === before.configKey)?.configValue === before.configValue),
        '配置恢复失败，需人工核验隔离测试库')
    }
    expect(unchanged, '配置发生变化；已恢复原值，原子性断言仍为失败')
  })
  await writeEvidence('http-review.json', results)
  const failures = results.filter((result) => result.status !== 'PASS')
  console.log(`HTTP review: ${results.length - failures.length} PASS, ${failures.length} FAIL/BLOCKED`)
  if (failures.length) process.exitCode = 1
}
