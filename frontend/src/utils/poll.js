/**
 * 轮询异步任务直到 QUEUED/RUNNING 之外的终态。
 * 超时后返回最后一次结果，由页面展示失败或继续手动刷新。
 *
 * <p>任务由后端异步执行，HTTP 创建接口只返回 taskId；页面必须轮询到
 * SUCCESS/FAIL 才能读取结果。达到 maxCount 仍无终态时抛错，避免无限请求。</p>
 *
 * @param {{ get: (id: string|number) => Promise<object> }} taskApi 任务接口
 * @param {string|number} taskId 任务主键
 * @param {{ interval?: number, maxCount?: number }} options 轮询间隔与最大次数
 * @returns {Promise<object>} 终态任务
 */
export async function pollTask(taskApi, taskId, options = {}) {
  const interval = options.interval || 1200
  const maxCount = options.maxCount || 100
  for (let count = 0; count < maxCount; count++) {
    const task = await taskApi.get(taskId)
    if (task.status !== 'QUEUED' && task.status !== 'RUNNING') {
      return task
    }
    await new Promise((resolve) => setTimeout(resolve, interval))
  }
  throw new Error('任务处理超时，请稍后刷新')
}
