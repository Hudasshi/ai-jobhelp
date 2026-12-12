import { spawn } from 'node:child_process'
import { mkdtemp, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join, resolve } from 'node:path'
import { randomUUID } from 'node:crypto'
import { CdpClient, evaluate, navigate, findChrome, waitForDebugPort, sleep } from './ui-smoke.mjs'
import { guard, ok, expect, password, adminLogin, purgeAccount, writeEvidence }
  from '../../backend/scripts/review-client.mjs'

const results = []
const runtime = { exceptions: [], consoleErrors: [], failedRequests: [], httpErrors: [] }
let client
let account
let adminToken
let chrome
let profile
let phase = 'setup'

async function check(name, action) {
  phase = name
  try {
    const evidence = await action()
    results.push({ name, status: 'PASS', evidence })
    console.log(`PASS ${name}`)
  } catch (error) {
    results.push({ name, status: 'FAIL', evidence: error.message })
    console.log(`FAIL ${name}: ${error.message}`)
  }
}

async function input(selector, value) {
  return evaluate(client, `(() => {
    const field = document.querySelector(${JSON.stringify(selector)})
    if (!field) throw new Error('Missing input: ' + ${JSON.stringify(selector)})
    const prototype = field instanceof HTMLTextAreaElement ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype
    Object.getOwnPropertyDescriptor(prototype, 'value').set.call(field, ${JSON.stringify(value)})
    field.dispatchEvent(new Event('input', { bubbles: true }))
  })()`)
}

async function clickText(text, scope = 'document') {
  const clicked = await evaluate(client, `(() => {
    const button = [...${scope}.querySelectorAll('button')].find(item => item.innerText.trim() === ${JSON.stringify(text)})
    if (!button) return false
    button.click()
    return true
  })()`)
  expect(clicked, `未找到按钮 ${text}`)
}

async function pageState() {
  return evaluate(client, `({ path: location.pathname, hasToken: !!localStorage.getItem('jobhelper_token'),
    errors: [...document.querySelectorAll('.el-form-item__error,.el-message')].map(item => item.innerText),
    cards: [...document.querySelectorAll('.ability-card h3')].map(item => item.innerText),
    empty: !!document.querySelector('.empty') })`)
}

async function fillProject(title) {
  await input('.el-dialog input[placeholder="例如：字节跳动 · 后端开发实习生"]', title)
  const placeholders = await evaluate(client, `[...document.querySelectorAll('.el-dialog input[placeholder^="请输入"], .el-dialog textarea')]
    .map(item => item.placeholder)`)
  for (const placeholder of placeholders) {
    await input(`.el-dialog [placeholder=${JSON.stringify(placeholder)}]`, `Review ${placeholder} Java Spring Boot 2026`)
  }
}

async function capture(name) {
  const screenshot = await client.send('Page.captureScreenshot', { format: 'png' })
  const output = resolve(process.env.JOBHELPER_REVIEW_RUN, name)
  await writeFile(output, Buffer.from(screenshot.data, 'base64'))
  return name
}

async function main() {
  await guard()
  adminToken = await adminLogin()
  profile = await mkdtemp(join(tmpdir(), 'jobhelper-review-ui-'))
  chrome = spawn(findChrome(), ['--headless=new', '--remote-debugging-port=9333',
    `--user-data-dir=${profile}`, '--disable-gpu', '--no-first-run', '--no-default-browser-check',
    '--disable-extensions', '--disable-background-networking', '--window-size=1440,1000', '--remote-allow-origins=*'],
  { stdio: 'ignore' })
  await waitForDebugPort()
  const target = await fetch('http://127.0.0.1:9333/json/new?http://127.0.0.1:5173/register', { method: 'PUT' }).then(result => result.json())
  client = new CdpClient(target.webSocketDebuggerUrl)
  await client.connect()
  await Promise.all(['Page.enable', 'Runtime.enable', 'Network.enable', 'Log.enable'].map(command => client.send(command)))
  client.on('Runtime.exceptionThrown', ({ exceptionDetails }) => runtime.exceptions.push({ phase,
    message: exceptionDetails.exception?.description || exceptionDetails.text }))
  client.on('Log.entryAdded', ({ entry }) => {
    if (entry.level === 'error') runtime.consoleErrors.push({ phase, message: entry.text })
  })
  client.on('Network.loadingFailed', ({ errorText, canceled, type }) => {
    if (!canceled) runtime.failedRequests.push({ phase, errorText, type })
  })
  client.on('Network.responseReceived', ({ response }) => {
    if (response.url.includes('/api/') && response.status >= 400) {
      runtime.httpErrors.push({ phase, url: response.url, status: response.status })
    }
  })
  await navigate(client, '/register')
  await check('注册空表单显示字段提示', async () => {
    await clickText('创建账号并进入')
    await sleep(450)
    const state = await pageState()
    expect(state.path === '/register' && state.errors.some(text => text.includes('请输入用户名')), JSON.stringify(state))
    return state
  })
  await check('注册表单真实提交并建立会话', async () => {
    const username = `rvui_${randomUUID().replaceAll('-', '').slice(0, 10)}`
    const values = [username, 'Review UI', '', password, password]
    await evaluate(client, `(() => {
      const fields = [...document.querySelectorAll('.el-form input')]
      const values = ${JSON.stringify(values)}
      const setter = Object.getOwnPropertyDescriptor(HTMLInputElement.prototype, 'value').set
      fields.forEach((field,index) => { setter.call(field,values[index]); field.dispatchEvent(new Event('input',{bubbles:true})) })
    })()`)
    await clickText('创建账号并进入')
    await sleep(1200)
    const state = await pageState()
    expect(state.hasToken && state.path === '/dashboard', JSON.stringify(state))
    const token = await evaluate(client, `localStorage.getItem('jobhelper_token')`)
    const user = await ok('GET', '/api/user/profile', { token })
    account = { username, token, id: user.id }
    return { path: state.path, userId: user.id, hasToken: state.hasToken }
  })
  expect(account, '注册前置失败，无法继续有登录态的表单验证')
  await navigate(client, '/abilities')
  await check('新用户能力库显示空状态', async () => {
    const state = await pageState()
    expect(state.empty && state.cards.length === 0, JSON.stringify(state))
  })
  await clickText('＋ 新增经历')
  await sleep(350)
  await check('能力表单必填校验及失败后可继续编辑', async () => {
    await clickText('保存', 'document.querySelector(".el-dialog")')
    await sleep(300)
    const state = await pageState()
    expect(state.errors.some(text => text.includes('条目标题')), JSON.stringify(state))
  })
  await fillProject('Review UI project')
  let submittedCreates = 0
  const pendingCreates = []
  let mode = 'delay'
  client.on('Fetch.requestPaused', async event => {
    if (event.request.method === 'POST' && new URL(event.request.url).pathname === '/api/ability') {
      submittedCreates++
      if (mode === 'delay') {
        const action = (async () => { await sleep(600); await client.send('Fetch.continueRequest', { requestId: event.requestId }) })()
        pendingCreates.push(action)
        await action
      } else {
        await client.send('Fetch.fulfillRequest', { requestId: event.requestId, responseCode: 500,
          responseHeaders: [{ name: 'Content-Type', value: 'application/json' }],
          body: Buffer.from(JSON.stringify({ code: 500, msg: 'review simulated failure', data: null })).toString('base64') })
      }
    } else await client.send('Fetch.continueRequest', { requestId: event.requestId })
  })
  await client.send('Fetch.enable', { patterns: [{ urlPattern: '*://127.0.0.1:5173/api/ability', requestStage: 'Request' }] })
  await check('保存加载状态防止重复点击并仅创建一条', async () => {
    await clickText('保存', 'document.querySelector(".el-dialog")')
    await sleep(150)
    const state = await evaluate(client, `(() => {
      const button = [...document.querySelectorAll('.el-dialog button')].find(item => item.innerText.trim() === '保存')
      const result = { disabled: button.disabled, loading: button.classList.contains('is-loading') }
      button.click()
      return result
    })()`)
    await Promise.all(pendingCreates)
    await sleep(1200)
    const saved = await ok('GET', '/api/ability?size=100', { token: account.token })
    expect(state.disabled && state.loading && submittedCreates === 1 && saved.total === 1,
      JSON.stringify({ ...state, submittedCreates, total: saved.total }))
    return { ...state, submittedCreates, savedCount: saved.total }
  })
  await client.send('Fetch.disable')
  await check('刷新后会话与已保存条目恢复', async () => {
    await client.send('Page.reload')
    await sleep(1100)
    const state = await pageState()
    expect(state.hasToken && state.cards.includes('Review UI project'), JSON.stringify(state))
  })
  await check('编辑表单提交后数据确实更新', async () => {
    await clickText('编辑')
    await sleep(250)
    await input('.el-dialog input[placeholder="例如：字节跳动 · 后端开发实习生"]', 'Review UI edited')
    await clickText('保存', 'document.querySelector(".el-dialog")')
    await sleep(850)
    const records = await ok('GET', '/api/ability?size=100', { token: account.token })
    expect(records.total === 1 && records.records[0].title === 'Review UI edited', '编辑未持久化')
  })
  await clickText('＋ 新增经历')
  await sleep(250)
  await fillProject('Review UI should fail')
  mode = 'fail'
  await client.send('Fetch.enable', { patterns: [{ urlPattern: '*://127.0.0.1:5173/api/ability', requestStage: 'Request' }] })
  await check('接口 500 显示错误并解除加载，保留输入', async () => {
    await clickText('保存', 'document.querySelector(".el-dialog")')
    await sleep(550)
    const state = await evaluate(client, `(() => {
      const button = [...document.querySelectorAll('.el-dialog button')].find(item => item.innerText.trim() === '保存')
      return { loading: button.classList.contains('is-loading'), disabled: button.disabled,
        title: document.querySelector('.el-dialog input[placeholder="例如：字节跳动 · 后端开发实习生"]').value,
        message: [...document.querySelectorAll('.el-message')].map(item => item.innerText) }
    })()`)
    expect(!state.loading && !state.disabled && state.title === 'Review UI should fail'
      && state.message.some(text => text.includes('review simulated failure')), JSON.stringify(state))
    return state
  })
  await client.send('Fetch.disable')
  await clickText('取消', 'document.querySelector(".el-dialog")')
  const delivery = await ok('POST', '/api/delivery', { token: account.token, body: {
    company: 'Review UI company', position: 'Java Developer', deliveryDate: new Date().toISOString().slice(0, 10),
    jdRaw: 'Java Spring Boot MySQL 工程师，负责后端 RESTful API 和数据库事务。'.repeat(2)
  } })
  const submitted = await ok('POST', '/api/interview/start', { token: account.token,
    body: { deliveryId: delivery.id } })
  let task
  for (let attempt = 0; attempt < 60; attempt++) {
    task = await ok('GET', `/api/task/${submitted.taskId}`, { token: account.token })
    if (task.status === 'SUCCESS') break
    await sleep(150)
  }
  expect(task?.status === 'SUCCESS', '面试前置任务失败')
  await navigate(client, `/interviews/${task.resultId}`)
  await check('真实面试作答表单持久化并在刷新后恢复', async () => {
    await input('textarea', '我负责 Java 后端设计，使用 Spring Boot 与 MySQL，优化事务并发，接口耗时下降百分之三十。')
    await clickText('提交并获取 AI 点评')
    await sleep(850)
    const saved = await ok('GET', `/api/interview/${task.resultId}`, { token: account.token })
    expect(saved.progressIndex === 1 && saved.answers.length === 1, '答案未持久化或进度未推进')
    await client.send('Page.reload')
    await sleep(850)
    expect(await evaluate(client, `document.body.innerText.includes('做得好的地方')`), '刷新后点评未恢复')
    return { progressIndex: saved.progressIndex, answers: saved.answers.length }
  })
  await check('归档前提示剩余题数，完成后跳回投递', async () => {
    await clickText('归档面试')
    await sleep(250)
    const confirmation = await evaluate(client, `document.querySelector('.el-message-box')?.innerText || ''`)
    await clickText('确定', 'document.querySelector(".el-message-box")')
    await sleep(2200)
    const state = await pageState()
    const saved = await ok('GET', `/api/interview/${task.resultId}`, { token: account.token })
    expect(saved.archived, '归档状态未保存')
    expect(/剩余|未答|未完成/.test(confirmation) && state.path === '/deliveries', JSON.stringify({ confirmation, path: state.path, archived: saved.archived }))
  })
  await check('普通用户前端管理路由被拦截', async () => {
    await navigate(client, '/admin/users')
    expect((await pageState()).path === '/dashboard', '普通用户进入了管理路由')
  })
  await ok('PUT', `/api/admin/users/${account.id}/status`, { token: adminToken, body: { status: 0 } })
  await check('ACCOUNT_INVALID 清会话并返回登录，刷新仍停登录页', async () => {
    await navigate(client, '/profile')
    await sleep(450)
    let state = await pageState()
    if (state.hasToken || state.path !== '/login') {
      const screenshot = await capture('ui-account-invalid.png')
      throw new Error(JSON.stringify({ ...state, screenshot }))
    }
    await client.send('Page.reload')
    await sleep(700)
    state = await pageState()
    expect(!state.hasToken && state.path === '/login', JSON.stringify(state))
  })
  const unexpected = runtime.httpErrors.filter(item => ![
    '接口 500 显示错误并解除加载，保留输入', 'ACCOUNT_INVALID 清会话并返回登录，刷新仍停登录页'
  ].includes(item.phase))
  await check('正常流程无失败网络请求', async () => {
    expect(unexpected.length === 0 && runtime.failedRequests.length === 0, JSON.stringify({ unexpected, network: runtime.failedRequests }))
  })
}

try {
  await main()
} catch (error) {
  results.push({ name: '浏览器或前置数据', status: 'BLOCKED', evidence: error.message })
  console.error(error.message)
} finally {
  if (account) await check('清理 UI 临时数据并核验关联表', () => purgeAccount(account, adminToken))
  client?.close()
  if (chrome) chrome.kill()
  await sleep(450)
  if (profile) await rm(profile, { recursive: true, force: true }).catch(() => {})
  await writeEvidence('ui-review.json', { results, runtime })
  const failures = results.filter(result => result.status !== 'PASS')
  console.log(`UI review: ${results.length - failures.length} PASS, ${failures.length} FAIL/BLOCKED; runtime exceptions=${runtime.exceptions.length}`)
  if (failures.length) process.exitCode = 1
}
