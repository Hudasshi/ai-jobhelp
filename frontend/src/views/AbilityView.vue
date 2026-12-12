<template>
  <!-- 个人能力库：筛选、卡片浏览、AI 待确认条目处理和新增/编辑弹窗。 -->
  <div class="page">
    <div class="page-head">
      <div><h1>个人能力库</h1><p>只把真实、可追问的经历放进来，它们会成为简历和面试的唯一事实源。</p></div>
      <el-button type="primary" size="large" @click="openCreate">＋ 新增经历</el-button>
    </div>

    <!-- 筛选条件变化后重新请求后端分页，不在前端做全量过滤。 -->
    <div class="panel toolbar-card">
      <el-input v-model="filters.keyword" clearable placeholder="搜索标题或明细" class="search" @keyup.enter="load" />
      <el-select v-model="filters.entryType" clearable placeholder="全部类型" @change="load">
        <el-option v-for="spec in specs" :key="spec.entryType" :label="spec.label" :value="spec.entryType" />
      </el-select>
      <el-select v-model="filters.status" clearable placeholder="全部状态" @change="load">
        <el-option label="已确认" value="confirmed" /><el-option label="待确认" value="pending" />
      </el-select>
      <el-select v-model="filters.enabled" clearable placeholder="启停状态" @change="load">
        <el-option label="启用" :value="1" /><el-option label="停用" :value="0" />
      </el-select>
      <el-button @click="load">筛选</el-button>
      <div class="toolbar-spacer"></div>
      <span class="muted small">共 {{ total }} 条</span>
    </div>

    <!-- 能力条目卡片；pending 且 source=ai 的条目需要人工确认后才进入简历生成。 -->
    <div v-if="records.length" class="ability-grid">
      <article v-for="entry in records" :key="entry.id" class="ability-card panel" :class="{ pending: entry.status === 'pending', disabled: !entry.enabled }">
        <div class="card-top">
          <span class="type-chip">{{ typeLabel(entry.entryType) }}</span>
          <div class="card-tools">
            <button @click="openEdit(entry)">编辑</button>
            <button class="danger" @click="remove(entry)">删除</button>
            
          </div>
          
        </div>
        <h3>{{ entry.title }}</h3>
        <div class="detail-list">
          <div v-for="field in fieldsOf(entry.entryType)" :key="field.key" v-show="entry.detail?.[field.key] !== null && entry.detail?.[field.key] !== ''">
            <span>{{ field.label }}</span>
            <p>{{ entry.detail?.[field.key] }}</p>
          </div>
        </div>
        <div class="card-foot">
          <div class="badges">
            <span v-if="entry.status === 'pending'" class="status-badge pending">待确认 · AI 解析</span>
            <span v-else class="status-badge">已确认</span>
            <span v-if="entry.source === 'ai'" class="source-badge">AI 来源</span>
          </div>
          <div v-if="entry.status === 'pending'" class="pending-actions">
            <el-button size="small" @click="reject(entry)">忽略</el-button>
            <el-button size="small" type="primary" @click="confirm(entry)">确认入库</el-button>
          </div>
          <el-switch v-else v-model="entry.enabled" :active-value="1" :inactive-value="0" inline-prompt active-text="启用" inactive-text="停用" @change="toggle(entry)" />
        </div>
      </article>
    </div>
    <div v-else class="panel empty">暂无匹配的能力条目，点击右上角新增第一条经历。</div>

    <div class="pager" v-if="total > filters.size">
      <el-pagination v-model:current-page="filters.page" :page-size="filters.size" :total="total" layout="prev, pager, next" @current-change="load" />
    </div>

    <!-- 动态表单字段由后端 field-spec 提供，避免前后端字段名漂移。 -->
    <el-dialog v-model="dialogVisible" :title="editingId ? '编辑能力条目' : '新增能力条目'" width="min(680px, 94vw)" destroy-on-close>
      <el-form ref="formRef" :model="form" label-position="top">
        <div class="grid grid-2">
          <el-form-item label="条目类型" required>
            <el-select v-model="form.entryType" @change="changeType">
              <el-option v-for="spec in specs" :key="spec.entryType" :label="spec.label" :value="spec.entryType" />
            </el-select>
          </el-form-item>
          <el-form-item label="条目标题" required>
            <el-input v-model="form.title" placeholder="例如：字节跳动 · 后端开发实习生" maxlength="500" />
          </el-form-item>
        </div>
        <div class="grid grid-2">
          <el-form-item v-for="field in currentFields" :key="field.key" :label="field.label" :required="field.required">
            <el-input
              v-model="form.detail[field.key]"
              :type="field.type === 'textarea' ? 'textarea' : field.type === 'number' ? 'number' : 'text'"
              :rows="field.type === 'textarea' ? 3 : undefined"
              :placeholder="`请输入${field.label}`"
            />
          </el-form-item>
        </div>
        <el-form-item label="排序号">
          <el-input-number v-model="form.sortOrder" :min="0" :max="9999" />
          <span class="muted small form-tip">数字越小越靠前，默认自动追加</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { abilityApi } from '../api'
import { abilityTypeLabels } from '../utils/format'

const specs = ref([])
const records = ref([])
const total = ref(0)
// 弹窗与保存状态；editingId=null 表示新增，否则表示编辑。
const dialogVisible = ref(false)
const editingId = ref(null)
const saving = ref(false)
// filters 是服务端分页查询参数，enabled 使用 null 表示“全部”。
const filters = reactive({ keyword: '', entryType: '', status: '', enabled: null, page: 1, size: 12 })
const form = reactive({ entryType: 'project', title: '', detail: {}, sortOrder: null })

/** 当前表单类型对应的字段契约，决定动态输入框显示哪些字段。 */
const currentSpec = computed(() => specs.value.find((item) => item.entryType === form.entryType))
const currentFields = computed(() => currentSpec.value?.fields || [])

/** 把后端类型标识转换为中文展示名。 */
function typeLabel(type) { return abilityTypeLabels[type] || type }
/** 返回某类型条目在 field-spec 中定义的字段。 */
function fieldsOf(type) { return specs.value.find((item) => item.entryType === type)?.fields || [] }

/**
 * 按当前筛选条件加载能力库分页。
 *
 * <p>空字符串/null 作为 undefined 发送，让后端使用“未筛选”语义，
 * 避免把 enabled=null 误序列化成一个有效筛选值。</p>
 */
async function load() {
  const data = await abilityApi.list({
    keyword: filters.keyword || undefined,
    entryType: filters.entryType || undefined,
    status: filters.status || undefined,
    enabled: filters.enabled,
    page: filters.page,
    size: filters.size
  })
  records.value = data.records
  total.value = data.total
}
/** 切换条目类型时重建 detail，防止旧类型字段混入新类型表单。 */
function resetDetail(type) {
  form.detail = {}
  ;(specs.value.find((item) => item.entryType === type)?.fields || []).forEach((field) => {
    form.detail[field.key] = ''
  })
}
/** 条目类型变化后的表单重置入口。 */
function changeType(type) { resetDetail(type) }
/** 打开新增弹窗并恢复默认类型/空字段。 */
function openCreate() {
  editingId.value = null
  form.entryType = 'project'
  form.title = ''
  form.sortOrder = null
  resetDetail(form.entryType)
  dialogVisible.value = true
}
/**
 * 打开编辑弹窗并回填数据。
 *
 * <p>只保留当前 field-spec 允许的 detail 键，兼容旧版本解析可能留下的
 * 历史字段；非契约字段不进入编辑表单，避免保存时被严格校验拒绝。</p>
 */
function openEdit(entry) {
  editingId.value = entry.id
  form.entryType = entry.entryType
  form.title = entry.title
  /*
   * 旧版本解析可能把 sourceText/description 等非契约字段写进 detail。
   * 编辑时只回填当前类型 field-spec 允许的键，避免严格校验把旧数据判成
   * “未知字段”而无法保存。
   */
  const allowed = new Set(fieldsOf(entry.entryType).map((field) => field.key))
  form.detail = Object.fromEntries(
    Object.entries(entry.detail || {}).filter(([key]) => allowed.has(key))
  )
  fieldsOf(entry.entryType).forEach((field) => {
    if (form.detail[field.key] == null) form.detail[field.key] = ''
  })
  form.sortOrder = entry.sortOrder
  dialogVisible.value = true
}
/**
 * 校验并保存能力条目。
 * <p>前端先检查标题和必填字段，数字字段会被转换为 Number；最终字段
 * 长度、未知键和归属校验仍由后端完成。</p>
 */
async function save() {
  if (!form.title.trim()) return ElMessage.warning('请填写条目标题')
  const missing = currentFields.value.find((field) => field.required && !String(form.detail[field.key] ?? '').trim())
  if (missing) return ElMessage.warning(`请填写${missing.label}`)
  const detail = { ...form.detail }
  currentFields.value.filter((field) => field.type === 'number').forEach((field) => {
    if (detail[field.key] !== '' && detail[field.key] != null) detail[field.key] = Number(detail[field.key])
  })
  saving.value = true
  try {
    const payload = { id: editingId.value, entryType: form.entryType, title: form.title.trim(), detail, sortOrder: form.sortOrder }
    if (editingId.value) await abilityApi.update(payload)
    else await abilityApi.create(payload)
    ElMessage.success(editingId.value ? '条目已更新' : '条目已新增')
    dialogVisible.value = false
    await load()
  } catch {
    // 失败提示由统一 Axios 拦截器展示；这里吞掉 Promise 拒绝，
    // 让 finally 正常解除 loading，并保持弹窗和用户输入不变。
  } finally { saving.value = false }
}
/** 确认 AI 解析出的待确认条目，使其可用于后续简历生成。 */
async function confirm(entry) {
  await abilityApi.confirm(entry.id)
  ElMessage.success('已确认入库')
  await load()
}
/** 忽略并删除 AI 解析出的待确认条目，需要用户二次确认。 */
async function reject(entry) {
  await ElMessageBox.confirm('忽略后该 AI 条目会被删除，确定继续吗？', '忽略条目', { type: 'warning' })
  await abilityApi.reject(entry.id)
  ElMessage.success('已忽略')
  await load()
}
/**
 * 切换条目启停状态。
 *
 * <p>先让 switch 乐观更新，请求失败时在 catch 中反转，避免用户操作
 * 后界面长时间没有反馈；真实状态仍以服务端返回为准。</p>
 */
async function toggle(entry) {
  try {
    await abilityApi.enabled(entry.id, entry.enabled)
    ElMessage.success(entry.enabled ? '已启用' : '已停用')
  } catch {
    entry.enabled = entry.enabled ? 0 : 1
  }
}
/** 删除能力条目；已有简历快照不会被回溯修改。 */
async function remove(entry) {
  await ElMessageBox.confirm(`删除“${entry.title}”？历史简历版本不会被回溯修改。`, '删除条目', { type: 'warning' })
  await abilityApi.remove(entry.id)
  ElMessage.success('已删除')
  await load()
}

onMounted(async () => {
  // 先获取字段契约，再加载列表，保证首屏卡片能正确显示明细标签。
  const specData = await abilityApi.fieldSpec()
  specs.value = specData.entryTypes
  await load()
})
</script>

<style scoped>
/* 能力卡片网格：桌面三列、平板两列、手机单列。 */
.toolbar-card { padding: 15px 17px; display: flex; gap: 10px; align-items: center; flex-wrap: wrap; margin-bottom: 20px; }
.search { width: 250px; }
.ability-grid { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 17px; }
.ability-card { padding: 20px; display: flex; flex-direction: column; min-height: 250px; transition: .2s; border-top: 3px solid #dce3ff; }
.ability-card:hover { transform: translateY(-2px); }
.ability-card.pending { border-top-color: var(--warning); background: linear-gradient(180deg, #fffaf3, #fff 40%); }
.ability-card.disabled { opacity: .62; }
.card-top { display: flex; align-items: center; justify-content: space-between; }
.type-chip { padding: 5px 9px; border-radius: 7px; background: var(--brand-soft); color: var(--brand); font-size: 10px; font-weight: 700; }
.card-tools { display: flex; gap: 8px; }
.card-tools button { border: 0; background: transparent; color: var(--muted); font-size: 11px; cursor: pointer; }
.card-tools button:hover { color: var(--brand); }
.card-tools .danger:hover { color: var(--danger); }
.ability-card h3 { font-size: 16px; line-height: 1.5; margin: 15px 0; }
.detail-list { flex: 1; display: flex; flex-direction: column; gap: 9px; }
.detail-list div { display: grid; grid-template-columns: 68px 1fr; gap: 8px; }
.detail-list span { color: var(--muted); font-size: 11px; padding-top: 2px; }
.detail-list p { margin: 0; color: #39435c; font-size: 12px; line-height: 1.6; word-break: break-word; }
.card-foot { display: flex; align-items: center; justify-content: space-between; gap: 10px; border-top: 1px solid #f0f2f8; padding-top: 14px; margin-top: 16px; }
.badges { display: flex; gap: 6px; flex-wrap: wrap; }
.status-badge, .source-badge { padding: 3px 7px; border-radius: 6px; font-size: 10px; background: #edf8f4; color: var(--success); }
.status-badge.pending { background: #fff3e4; color: #bf7617; }
.source-badge { background: #f0f2f8; color: var(--muted); }
.pending-actions { display: flex; gap: 5px; }
.pager { display: flex; justify-content: center; margin-top: 24px; }
.form-tip { margin-left: 10px; }
@media (max-width: 1200px) { .ability-grid { grid-template-columns: repeat(2, minmax(0,1fr)); } }
@media (max-width: 720px) { .ability-grid { grid-template-columns: 1fr; } .search { width: 100%; } }
</style>
