import http from './http'

/**
 * 公共运行态接口。
 *
 * <p>ping 只返回“真实模型 / 本地演示”与模型名，不包含 API Key、Base URL
 * 或其他基础设施信息，可安全用于登录后顶栏提示。</p>
 */
export const systemApi = {
  // 公开运行态标识：真实模型 / 本地演示，不包含任何密钥信息。
  ping: () => http.get('/ping')
}

/**
 * 按业务模块封装接口，页面只关心方法名和业务参数。
 * 路径去掉 /api 前缀，因为 Axios baseURL 已配置为 /api。
 */
export const authApi = {
  /** 用户名密码登录，成功返回 token、昵称和角色。 */
  login: (data) => http.post('/auth/login', data),
  /** 注册并直接建立会话，注册成功后可立即进入工作台。 */
  register: (data) => http.post('/auth/register', data),
  /** 读取当前登录用户的个人资料。 */
  profile: () => http.get('/user/profile'),
  /** 修改当前账号密码，旧密码由后端再次校验。 */
  changePassword: (data) => http.put('/user/password', data),
  /** 注销账号并清理个人数据，用户名作为二次确认。 */
  deleteData: (data) => http.delete('/user/data', { data })
}

/**
 * 求职工作台聚合接口。
 *
 * <p>summary/notices/todo 分开请求，页面可以并行加载；任一辅助接口失败
 * 不阻塞主看板渲染。</p>
 */
export const dashboardApi = {
  summary: () => http.get('/dashboard/summary'),
  notices: (limit = 5) => http.get('/dashboard/notices', { params: { limit } }),
  quota: () => http.get('/quota/remaining')
}

/**
 * 个人能力库接口。
 *
 * <p>fieldSpec 是动态表单的唯一字段来源；list 支持关键词、类型、确认状态
 * 和启停状态筛选。confirm/reject 只用于 AI 解析产生的待确认条目。</p>
 */
export const abilityApi = {
  fieldSpec: () => http.get('/ability/field-spec'),
  list: (params) => http.get('/ability', { params }),
  get: (id) => http.get(`/ability/${id}`),
  create: (data) => http.post('/ability', data),
  update: (data) => http.put('/ability', data),
  remove: (id) => http.delete(`/ability/${id}`),
  enabled: (id, enabled) => http.put(`/ability/${id}/enabled`, { enabled }),
  confirm: (id) => http.put(`/ability/${id}/confirm`),
  reject: (id) => http.put(`/ability/${id}/reject`)
}

/**
 * 简历版本接口。
 *
 * <p>上传解析和 AI 生成都是异步任务，接口只返回 taskId，最终正文由任务
 * 轮询结果提供；save 负责把用户确认后的草稿固化成不可变版本。</p>
 */
export const resumeApi = {
  list: (params) => http.get('/resume/list', { params }),
  get: (id) => http.get(`/resume/${id}`),
  upload: (formData) => http.post('/resume/parse', formData),
  generate: (data) => http.post('/resume/generate', data),
  save: (data) => http.post('/resume', data),
  remove: (id) => http.delete(`/resume/${id}`)
}

/**
 * 异步任务通用接口。
 *
 * <p>任务状态为 QUEUED/RUNNING/SUCCESS/FAIL；页面通过 pollTask 轮询，
 * markRead 只改变工作台通知的已读标记，不影响任务结果。</p>
 */
export const taskApi = {
  get: (id) => http.get(`/task/${id}`),
  markRead: (id) => http.put(`/task/${id}/read`)
}

/**
 * AI 简历诊断接口。
 *
 * <p>create 返回异步 taskId，page/get 读取历史报告与正文，adopt 记录
 * 用户对某条改写建议的采纳选择。</p>
 */
export const diagnosisApi = {
  create: (data) => http.post('/diagnose', data),
  page: (params) => http.get('/diagnose/page', { params }),
  get: (id) => http.get(`/diagnose/${id}`),
  adopt: (id, entryId, adopted) =>
    http.put(`/diagnose/${id}/items/${entryId}/adopt`, { adopted })
}

/**
 * 投递看板接口。
 *
 * <p>list 同时返回记录和六态统计，todo 返回未来 24 小时/3 天的派生待办；
 * status 必须遵守后端状态机，不能任意跳转。</p>
 */
export const deliveryApi = {
  list: () => http.get('/delivery/list'),
  todo: () => http.get('/delivery/todo'),
  get: (id) => http.get(`/delivery/${id}`),
  create: (data) => http.post('/delivery', data),
  update: (data) => http.put('/delivery', data),
  remove: (id) => http.delete(`/delivery/${id}`),
  parseJd: (jdRaw) => http.post('/delivery/parse-jd', { jdRaw }),
  status: (id, status) => http.put(`/delivery/${id}/status`, { status })
}

/**
 * 模拟面试接口。
 *
 * <p>start 是异步出题任务，answer 的请求体必须携带本次提交的 requestId，
 * 用于网络重试时的幂等保护。</p>
 */
export const interviewApi = {
  start: (data) => http.post('/interview/start', data),
  list: (params) => http.get('/interview/list', { params }),
  get: (id) => http.get(`/interview/${id}`),
  answer: (id, data) => http.post(`/interview/${id}/answer`, data),
  review: (id) => http.post(`/interview/${id}/review`),
  archive: (id) => http.put(`/interview/${id}/archive`)
}

/**
 * 管理端接口。
 *
 * <p>所有路径都受后端 AdminInterceptor 保护；前端隐藏入口只是体验优化，
 * 不能替代服务端权限校验。配置更新始终保持整批提交。</p>
 */
export const adminApi = {
  stats: (days = 7) => http.get('/admin/stats', { params: { days } }),
  users: (params) => http.get('/admin/users', { params }),
  user: (id) => http.get(`/admin/users/${id}`),
  quota: (id, override) => http.put(`/admin/users/${id}/quota`, { override }),
  status: (id, status) => http.put(`/admin/users/${id}/status`, { status }),
  removeUser: (id, username) =>http.delete(`/admin/users/${id}`, { data: { username } }),
  diagnoses: (params) => http.get('/admin/diagnoses', { params }),
  aiLogs: (params) => http.get('/admin/ai-logs', { params }),
  logs: (params) => http.get('/admin/logs', { params }),
  configs: () => http.get('/admin/configs'),
  updateConfigs: (items) => http.put('/admin/configs', { items })
}
