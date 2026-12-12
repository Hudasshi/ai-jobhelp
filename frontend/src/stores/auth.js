import { reactive } from 'vue'

/**
 * 轻量认证状态。
 *
 * 项目只有 token、昵称和角色三个全局会话字段，不需要引入 Pinia；
 * localStorage 用于刷新页面后恢复登录，退出时同步清理。
 *
 * <p>token 是服务端会话的唯一凭据，nickname/role 只是渲染提示。角色权限
 * 永远以服务端实时查询结果为准，不能因为修改 localStorage.role 获得管理权限。</p>
 */
export const auth = reactive({
  // 初始化时从 localStorage 恢复会话，支持浏览器刷新和关机重启后继续登录。
  token: localStorage.getItem('jobhelper_token') || '',
  nickname: localStorage.getItem('jobhelper_nickname') || '',
  role: localStorage.getItem('jobhelper_role') || '',

  /**
   * 保存登录/注册成功后的会话，并同步写入 localStorage。
   *
   * @param {{ token: string, nickname?: string, role?: string }} data 认证接口响应
   */
  setSession(data) {
    this.token = data.token
    this.nickname = data.nickname || ''
    this.role = data.role || 'user'
    localStorage.setItem('jobhelper_token', this.token)
    localStorage.setItem('jobhelper_nickname', this.nickname)
    localStorage.setItem('jobhelper_role', this.role)
  },

  /**
   * 清理内存与 localStorage 中的会话字段。
   *
   * <p>401、主动退出和注销账号都必须走这里，避免残留旧 token 导致页面
   * 看起来已登录、但每个请求都被后端拒绝。</p>
   */
  logout() {
    this.token = ''
    this.nickname = ''
    this.role = ''
    localStorage.removeItem('jobhelper_token')
    localStorage.removeItem('jobhelper_nickname')
    localStorage.removeItem('jobhelper_role')
  },

  /** 当前前端会话是否标记为管理员，仅用于导航显示。 */
  get isAdmin() {
    return this.role === 'admin'
  }
})
