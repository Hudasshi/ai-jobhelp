/**
 * 投递六态的中文标签。
 *
 * <p>key 必须与后端状态机和数据库枚举保持一致；页面只做展示映射，
 * 不自行创造新的状态值。</p>
 */
export const statusLabels = {
  pending: '待投递',
  applied: '已投递',
  exam: '笔试',
  interview: '面试',
  offer: 'Offer',
  rejected: '已结束'
}

/**
 * 投递状态机的允许迁移边。
 *
 * <p>前端据此渲染可点击的下一步按钮，后端仍会再次校验。终态 offer/rejected
 * 没有出边，因此不会出现“结束后又恢复到面试”的非法流转。</p>
 */
export const nextStatuses = {
  pending: ['applied', 'rejected'],
  applied: ['exam', 'rejected'],
  exam: ['interview', 'rejected'],
  interview: ['exam', 'offer', 'rejected'],
  offer: [],
  rejected: []
}

/** 六类能力条目的展示标签，与后端 AbilityFieldContract 保持一致。 */
export const abilityTypeLabels = {
  education: '教育经历',
  internship: '实习经历',
  project: '项目经历',
  skill: '技能',
  certificate: '证书',
  other: '其他'
}

/**
 * 把 ISO 日期时间截断为日期部分。
 *
 * @param {string|null|undefined} value 原始日期
 * @returns {string} yyyy-MM-dd；空值返回占位符“—”
 */
export function shortDate(value) {
  return value ? String(value).slice(0, 10) : '—'
}

/**
 * 格式化百分比数值。
 *
 * @param {number|null|undefined} value 百分比数值
 * @returns {string} 带 % 的文本；空值返回“暂无”
 */
export function percent(value) {
  return value == null ? '暂无' : `${value}%`
}
