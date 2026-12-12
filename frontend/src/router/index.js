import { createRouter, createWebHistory } from 'vue-router'
import { auth } from '../stores/auth'

/**
 * 路由表按“公开认证页 / 求职者工作台 / 管理端”三组组织。
 *
 * <p>meta.public 允许未登录访问；meta.user 只允许普通求职者；meta.admin
 * 只允许管理员。个人中心不标 user，因为管理员也需要修改自己的密码。</p>
 */
const routes = [
  { path: '/login', component: () => import('../views/LoginView.vue'), meta: { public: true } },
  { path: '/register', component: () => import('../views/RegisterView.vue'), meta: { public: true } },
  {
    path: '/',
    component: () => import('../layouts/MainLayout.vue'),
    children: [
      // 根路径按当前角色分流，避免管理员误入求职工作台。
      { path: '', redirect: () => auth.isAdmin ? '/admin' : '/dashboard' },
      { path: 'dashboard', component: () => import('../views/DashboardView.vue'), meta: { user: true } },
      { path: 'abilities', component: () => import('../views/AbilityView.vue'), meta: { user: true } },
      { path: 'resumes', component: () => import('../views/ResumeView.vue'), meta: { user: true } },
      { path: 'diagnosis', component: () => import('../views/DiagnosisView.vue'), meta: { user: true } },
      { path: 'deliveries', component: () => import('../views/DeliveryView.vue'), meta: { user: true } },
      { path: 'interviews', component: () => import('../views/InterviewListView.vue'), meta: { user: true } },
      { path: 'interviews/:id', component: () => import('../views/InterviewDetailView.vue'), meta: { user: true } },
      { path: 'profile', component: () => import('../views/ProfileView.vue') },
      { path: 'admin', component: () => import('../views/admin/AdminStatsView.vue'), meta: { admin: true } },
      { path: 'admin/users', component: () => import('../views/admin/AdminUsersView.vue'), meta: { admin: true } },
      { path: 'admin/diagnoses', component: () => import('../views/admin/AdminDiagnosesView.vue'), meta: { admin: true } },
      { path: 'admin/ai-logs', component: () => import('../views/admin/AdminAiLogsView.vue'), meta: { admin: true } },
      { path: 'admin/logs', component: () => import('../views/admin/AdminSystemLogsView.vue'), meta: { admin: true } },
      { path: 'admin/configs', component: () => import('../views/admin/AdminConfigsView.vue'), meta: { admin: true } }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: () => auth.isAdmin ? '/admin' : '/dashboard' }
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  // 切换页面时回到顶部，避免长报告滚动位置带到下一个页面。
  scrollBehavior: () => ({ top: 0 })
})

/**
 * 路由守卫同时处理“未登录”和“普通用户访问管理端”两类场景。
 * 后端仍有独立鉴权；这里只负责前端体验，不能替代服务端权限校验。
 *
 * <p>登录页增加已登录重定向：已持有效 token 的用户不需要再次看到登录表单。
 * 未登录访问受保护页面时，把原始 fullPath 放到 redirect，登录后可回到原位置。</p>
 */
router.beforeEach((to) => {
  if (to.meta.public) {
    if (auth.token && (to.path === '/login' || to.path === '/register')) {
      return auth.isAdmin ? '/admin' : '/dashboard'
    }
    return true
  }
  if (!auth.token) {
    return `/login?redirect=${encodeURIComponent(to.fullPath)}`
  }
  /*
   * 管理员账号只进入管理端。个人中心不加 user 标记，保留给管理员改密码。
   * 后端 AdminInterceptor 仍会独立校验真实角色，这里只是前端导航约束。
   */
  if (auth.isAdmin && to.meta.user) {
    return '/admin'
  }
  if (to.meta.admin && !auth.isAdmin) {
    return '/dashboard'
  }
  return true
})

export default router
