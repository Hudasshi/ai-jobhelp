<template>
  <!-- 管理端用户管理：筛选、分页表格、配额调整、账号启停和用户详情。 -->
  <div class="page">
    <div class="page-head">
      <div><h1>用户管理</h1><p>查看用户、调整每日配额与启停账号。管理员不能禁用自己。</p></div>
    </div>

    <!-- 筛选条件提交时从第一页重新查询，避免停留在越界页。 -->
    <div class="panel filter-bar">
      <el-input v-model="filters.keyword" clearable placeholder="用户名 / 昵称" @keyup.enter="search" />
      <el-select v-model="filters.status" clearable placeholder="全部状态">
        <el-option label="正常" value="normal" /><el-option label="已禁用" value="disabled" /><el-option label="已注销" value="deleted" />
      </el-select>
      <el-date-picker v-model="filters.dateRange" type="daterange" value-format="YYYY-MM-DD" start-placeholder="注册开始" end-placeholder="注册结束" />
      <el-button type="primary" @click="search">查询</el-button>
      <el-button @click="reset">重置</el-button>
    </div>

    <!-- 表格只展示概览；诊断正文等敏感内容不在管理端展示。 -->
    <div class="panel table-panel">
      <el-table :data="records" v-loading="loading">
        <el-table-column label="用户" min-width="180">
          <template #default="{ row }">
            <div class="user-cell"><span class="avatar">{{ row.username.slice(0, 1).toUpperCase() }}</span><div><strong>{{ row.nickname || row.username }}</strong><small>@{{ row.username }}</small></div></div>
          </template>
        </el-table-column>
        <el-table-column prop="email" label="邮箱" min-width="180"><template #default="{ row }">{{ row.email || '—' }}</template></el-table-column>
        <el-table-column label="角色" width="90"><template #default="{ row }"><span class="role-tag" :class="row.role">{{ row.role === 'admin' ? '管理员' : '用户' }}</span></template></el-table-column>
        <el-table-column label="状态" width="100"><template #default="{ row }"><span class="status-tag" :class="row.displayStatus">{{ statusLabel(row.displayStatus) }}</span></template></el-table-column>
        <el-table-column label="今日配额" width="160">
          <template #default="{ row }"><span>{{ row.quotaUsed }} / {{ row.quotaLimit }}</span><el-progress :percentage="row.quotaLimit ? Math.min(100, Math.round(row.quotaUsed / row.quotaLimit * 100)) : 0" :show-text="false" :stroke-width="4" /></template>
        </el-table-column>
        <el-table-column prop="registeredAt" label="注册时间" width="165" />
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDetail(row.id)">详情</el-button>
            <el-button v-if="row.displayStatus !== 'deleted'" link type="primary" @click="openQuota(row)">配额</el-button>
            <el-button v-if="row.displayStatus !== 'deleted'" link :type="row.displayStatus === 'normal' ? 'danger' : 'success'" @click="toggleStatus(row)">
              {{ row.displayStatus === 'normal' ? '禁用' : '启用' }}
            </el-button>
            <el-button
  v-if="row.role !== 'admin' && row.displayStatus !== 'deleted'"
  link
  type="danger"
  :loading="deletingUserId === row.id"
  @click="removeUser(row)"
>删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="table-footer">
        <span>共 {{ total }} 位用户</span>
        <el-pagination v-model:current-page="page" :page-size="size" :total="total" layout="prev, pager, next" @current-change="load" />
      </div>
    </div>

    <!-- 配额覆盖是“改上限”而不是“加次数”，保存后保留已用次数。 -->
    <el-dialog v-model="quotaVisible" title="调整每日 AI 配额" width="min(420px, 92vw)">
      <div class="dialog-user">{{ currentUser?.nickname }} <span>@{{ currentUser?.username }}</span></div>
      <el-form label-position="top">
        <el-form-item label="每日配额覆盖值（0~999）">
          <el-input-number v-model="quotaValue" :min="0" :max="999" size="large" />
        </el-form-item>
      </el-form>
      <div class="dialog-tip">
        当前今日已用 {{ currentUser?.quotaUsed ?? 0 }} 次。保存只调整每日上限，不清空已用次数；
        若上限低于已用次数，今日剩余为 0。
      </div>
      <template #footer>
        <el-button @click="quotaVisible = false">取消</el-button>
        <el-button type="primary" :loading="savingQuota" @click="saveQuota">保存</el-button>
      </template>
    </el-dialog>

    <!-- 详情抽屉只读展示账号元数据和最近诊断摘要。 -->
    <el-drawer v-model="detailVisible" size="min(620px, 96vw)" title="用户详情">
      <div v-if="detail" class="detail-body">
        <div class="detail-head">
          <span class="avatar big">{{ detail.username.slice(0, 1).toUpperCase() }}</span>
          <div><h2>{{ detail.nickname }}</h2><p>@{{ detail.username }} · {{ detail.role === 'admin' ? '管理员' : '普通用户' }}</p></div>
          <span class="status-tag" :class="detail.displayStatus">{{ statusLabel(detail.displayStatus) }}</span>
        </div>
        <div class="detail-grid">
          <div><span>邮箱</span><strong>{{ detail.email || '—' }}</strong></div>
          <div><span>注册时间</span><strong>{{ detail.registeredAt }}</strong></div>
          <div><span>最近登录</span><strong>{{ detail.lastLoginAt || '—' }}</strong></div>
          <div><span>今日配额</span><strong>{{ detail.quotaUsed }} / {{ detail.quotaLimit }}</strong></div>
        </div>
        <h3 class="recent-title">最近诊断</h3>
        <div v-if="detail.recentDiagnoses?.length" class="recent-list">
          <div v-for="item in detail.recentDiagnoses" :key="item.id">
            <span class="recent-score">{{ item.score ?? '—' }}</span>
            <div><strong>{{ item.position || '未关联岗位' }}</strong><small>{{ item.createdAt }} · {{ item.degraded ? '降级' : item.status }}</small></div>
          </div>
        </div>
        <div v-else class="empty">暂无诊断记录</div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminApi } from '../../api'

const records = ref([])
const total = ref(0)
// 当前页和固定每页条数。
const page = ref(1)
const size = 10
const loading = ref(false)
// 筛选参数与表格 loading 分离，便于查询按钮反馈。
const filters = reactive({ keyword: '', status: '', dateRange: [] })
// 配额弹窗与当前操作的用户。
const quotaVisible = ref(false)
const currentUser = ref(null)
const quotaValue = ref(20)
const savingQuota = ref(false)
// 用户详情抽屉。
const detailVisible = ref(false)
const detail = ref(null)
//删除用户
const deletingUserId = ref(null)
/** 账号状态中文展示。 */
const statusLabel = (status) => ({ normal: '正常', disabled: '已禁用', deleted: '已注销' }[status] || status)

/**
 * 加载用户分页。
 *
 * <p>日期范围拆成 startDate/endDate；空值不发送，让后端按未筛选处理。</p>
 */
async function load() {
  loading.value = true
  try {
    const data = await adminApi.users({
      keyword: filters.keyword || undefined,
      status: filters.status || undefined,
      startDate: filters.dateRange?.[0] || undefined,
      endDate: filters.dateRange?.[1] || undefined,
      page: page.value,
      size
    })
    records.value = data.records
    total.value = data.total
  } finally { loading.value = false }
}
/** 查询时回到第一页。 */
function search() { page.value = 1; load() }
/** 清空所有筛选并重新查询。 */
function reset() { Object.assign(filters, { keyword: '', status: '', dateRange: [] }); search() }
/** 打开配额弹窗，以用户当前上限作为输入初值。 */
function openQuota(row) {
  currentUser.value = row
  quotaValue.value = row.quotaLimit
  quotaVisible.value = true
}
/**
 * 保存每日配额上限。
 *
 * <p>后端只更新 quota_override，不调用 resetToday、不递增代次；因此
 * 今日已用次数不会被管理员改配额清零。</p>
 */
async function saveQuota() {
  savingQuota.value = true
  try {
    await adminApi.quota(currentUser.value.id, quotaValue.value)
    ElMessage.success('配额已更新')
    quotaVisible.value = false
    await load()
  } finally { savingQuota.value = false }
}
/**
 * 启用或禁用账号。
 *
 * <p>禁用后后端在下一次请求即拒绝已签发 token；这里的确认文案用于让
 * 管理员明确知道影响范围。</p>
 */
async function toggleStatus(row) {
  const next = row.displayStatus === 'normal' ? 0 : 1
  await ElMessageBox.confirm(
    next === 0 ? `禁用“${row.nickname || row.username}”？其已签发 Token 将在下一次请求立即失效。` : `启用账号“${row.nickname || row.username}”？`,
    next === 0 ? '禁用账号' : '启用账号',
    { type: next === 0 ? 'warning' : 'info' }
  )
  await adminApi.status(row.id, next)
  ElMessage.success(next === 0 ? '账号已禁用' : '账号已启用')
  await load()
}
//删除用户
async function removeUser(row) {
  let confirmedUsername
  try {
    const result = await ElMessageBox.prompt(
      `此操作不可撤销。将清理“${row.nickname || row.username}”的能力、简历、投递、面试等个人数据，账号标记为已注销且不能再次登录；诊断和 AI 调用仅保留脱敏统计元数据。请输入用户名“${row.username}”确认。`,
      '删除用户',
      {
        type: 'warning',
        confirmButtonText: '确认删除',
        cancelButtonText: '取消',
        confirmButtonClass: 'el-button--danger',
        inputPlaceholder: row.username,
        inputValidator: (value) =>
          value?.trim() === row.username || '请输入正确的用户名'
      }
    )
    confirmedUsername = result.value.trim()
  } catch (action) {
    if (action === 'cancel' || action === 'close') return
    throw action
  }

  deletingUserId.value = row.id
  try {
    await adminApi.removeUser(row.id, confirmedUsername)
    ElMessage.success('用户已删除')
    await load()
  } finally {
    deletingUserId.value = null
  }
}
/** 打开用户详情并加载该用户的只读摘要。 */
async function openDetail(id) {
  detailVisible.value = true
  detail.value = await adminApi.user(id)
}
onMounted(load)
</script>

<style scoped>
/* 用户列表筛选栏、表格单元格和详情抽屉样式。 */
.filter-bar { display: flex; flex-wrap: wrap; gap: 10px; padding: 15px 17px; margin-bottom: 16px; }
.filter-bar .el-input { width: 210px; }
.filter-bar .el-select { width: 145px; }
.table-panel { padding: 5px 17px 13px; }
.user-cell { display: flex; align-items: center; gap: 9px; }
.avatar { width: 32px; height: 32px; border-radius: 9px; display: grid; place-items: center; background: var(--brand-soft); color: var(--brand); font-size: 12px; font-weight: 800; }
.avatar.big { width: 55px; height: 55px; border-radius: 15px; font-size: 20px; }
.user-cell > div { display: flex; flex-direction: column; gap: 2px; }
.user-cell strong { font-size: 12px; }
.user-cell small { color: var(--muted); font-size: 9px; }
.role-tag, .status-tag { padding: 4px 8px; border-radius: 6px; background: #f1f3f9; color: var(--muted); font-size: 9px; }
.role-tag.admin { background: #f3edff; color: #8059c7; }
.status-tag.normal { background: #e9f8f3; color: var(--success); }
.status-tag.disabled { background: #fff2e7; color: #bf7417; }
.status-tag.deleted { background: #f0f1f5; color: #969daf; }
.table-footer { display: flex; justify-content: space-between; align-items: center; padding: 13px 3px 3px; color: var(--muted); font-size: 10px; }
.dialog-user { font-size: 14px; font-weight: 700; margin-bottom: 17px; }
.dialog-user span { color: var(--muted); font-size: 10px; font-weight: 400; }
.dialog-tip { color: var(--muted); font-size: 10px; background: #f6f8fd; padding: 10px; border-radius: 8px; }
.detail-body { padding: 0 8px; }
.detail-head { display: flex; align-items: center; gap: 13px; padding-bottom: 20px; border-bottom: 1px solid var(--line); }
.detail-head > div { flex: 1; }
.detail-head h2 { margin: 0 0 4px; font-size: 20px; }
.detail-head p { margin: 0; color: var(--muted); font-size: 10px; }
.detail-grid { display: grid; grid-template-columns: 1fr 1fr; gap: 11px; margin: 18px 0; }
.detail-grid div { background: #f8faff; border-radius: 10px; padding: 12px; display: flex; flex-direction: column; gap: 4px; }
.detail-grid span { color: var(--muted); font-size: 9px; }
.detail-grid strong { font-size: 11px; }
.recent-title { font-size: 14px; margin: 25px 0 11px; }
.recent-list { display: flex; flex-direction: column; gap: 8px; }
.recent-list > div { display: flex; align-items: center; gap: 10px; border: 1px solid var(--line); border-radius: 10px; padding: 10px; }
.recent-score { width: 37px; height: 37px; border-radius: 9px; display: grid; place-items: center; background: var(--brand-soft); color: var(--brand); font-size: 12px; font-weight: 800; }
.recent-list div div { display: flex; flex-direction: column; gap: 3px; }
.recent-list strong { font-size: 11px; }
.recent-list small { color: var(--muted); font-size: 9px; }
@media (max-width: 760px) { .filter-bar .el-input, .filter-bar .el-select, .filter-bar .el-date-editor { width: 100%; } .detail-grid { grid-template-columns: 1fr; } }
</style>
