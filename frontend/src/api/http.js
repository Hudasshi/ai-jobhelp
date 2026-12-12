import axios from 'axios'
import { ElMessage } from 'element-plus'
import { auth } from '../stores/auth'

/**
 * 统一 Axios 实例。
 *
 * 后端业务失败使用 HTTP 200 + code!=0，因此响应拦截器必须检查 code，
 * 不能只依赖 HTTP 状态码。401/403/500 仍由 HTTP 状态表达。
 *
 * <p>超时设置为 90 秒，是为了覆盖同步 JD 解析等可能等待模型的接口；
 * 真正的长任务仍走异步任务轮询，不依赖单次 HTTP 长连接。</p>
 */
const http = axios.create({
  baseURL: '/api',
  timeout: 90000
})

/**
 * 请求拦截器：每次请求从内存会话中读取最新 token。
 *
 * <p>这里不直接读 localStorage，避免用户在另一个标签页退出后旧 token
 * 仍被继续使用；登录态的唯一运行时来源是 auth reactive 对象。</p>
 */
http.interceptors.request.use((config) => {
  if (auth.token) {
    config.headers.Authorization = `Bearer ${auth.token}`
  }
  return config
})

http.interceptors.response.use(
  (response) => {
    const payload = response.data
    // 只把 code=0 的 data 交给页面，页面无需重复判断业务成功标志。
    if (payload && payload.code === 0) {
      return payload.data
    }
    // 业务错误仍构造成 Error，保留 code/reason/data 供调用方做局部处理。
    const error = new Error(payload?.msg || '请求失败')
    error.code = payload?.code
    error.reason = payload?.reason
    error.data = payload?.data
    // 业务错误统一提示，但调用方仍可 catch 后做局部交互。
    ElMessage.error(error.message)
    return Promise.reject(error)
  },
  (error) => {
    if (error.response?.status === 401) {
      // 401 表示 token 缺失、过期或账号已被禁用，必须立即清理本地会话。
      auth.logout()
      ElMessage.warning('登录已失效，请重新登录')
      if (!location.pathname.startsWith('/login')) {
        location.href = '/login'
      }
    } else if (error.response?.status === 403) {
      if (error.response.data?.reason === 'ACCOUNT_INVALID') {
        // 禁用/注销账号的旧 token 仍是合法 JWT，但后端会返回稳定 reason。
        // 前端必须清会话并跳登录，不能只弹提示后继续停留在业务页面。
        auth.logout()
        ElMessage.warning(error.response.data?.msg || '账号已失效，请重新登录')
        if (!location.pathname.startsWith('/login')) {
          location.href = '/login'
        }
      } else {
        ElMessage.error(error.response.data?.msg || '无权执行该操作')
      }
    } else {
      ElMessage.error(error.response?.data?.msg || '网络异常，请稍后重试')
    }
    return Promise.reject(error)
  }
)

export default http
