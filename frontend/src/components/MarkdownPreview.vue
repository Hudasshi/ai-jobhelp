<template>
  <!-- 仅渲染受控的 Markdown 子集，所有正文通过文本插值输出。 -->
  <div class="markdown-view">
    <template v-for="(block, index) in blocks" :key="index">
      <h1 v-if="block.type === 'h1'">{{ block.text }}</h1>
      <h2 v-else-if="block.type === 'h2'">{{ block.text }}</h2>
      <h3 v-else-if="block.type === 'h3'">{{ block.text }}</h3>
      <blockquote v-else-if="block.type === 'quote'">{{ block.text }}</blockquote>
      <ul v-else-if="block.type === 'ul'">
        <li v-for="(item, itemIndex) in block.items" :key="itemIndex">{{ item }}</li>
      </ul>
      <hr v-else-if="block.type === 'hr'" />
      <p v-else-if="block.type === 'p'">{{ block.text }}</p>
    </template>
  </div>
</template>

<script setup>
import { computed } from 'vue'

const props = defineProps({
  // 后端返回的简历正文；空字符串时组件不渲染任何内容。
  content: { type: String, default: '' }
})

/*
 * 只实现简历预览真正用到的 Markdown 子集：一/二/三级标题、无序列表、
 * 引用、分隔线和段落。这里不使用 v-html，用户简历正文始终以文本节点渲染，
 * 避免把上传文件里的内容当成 HTML 执行。
 *
 * 解析器按“空行切块 + 列表连续行聚合”的方式工作，不引入完整 Markdown
 * 依赖；遇到不认识的语法会作为普通段落保留，避免吞掉用户正文。
 *
 * @param {string} raw 原始 Markdown 文本
 * @returns {Array<object>} 渲染块数组
 */
function parseMarkdown(raw) {
  const lines = String(raw || '').replace(/\r\n/g, '\n').split('\n')
  const blocks = []
  let paragraph = []
  let listItems = null

  /** 把当前累积的段落行合并成一个 p 块。 */
  function flushParagraph() {
    if (paragraph.length) {
      blocks.push({ type: 'p', text: paragraph.join('\n') })
      paragraph = []
    }
  }

  /** 把当前连续列表项合并成一个 ul 块。 */
  function flushList() {
    if (listItems) {
      blocks.push({ type: 'ul', items: listItems })
      listItems = null
    }
  }

  for (const line of lines) {
    const trimmed = line.trim()
    // 空行结束当前段落和列表，保证块边界稳定。
    if (!trimmed) {
      flushParagraph()
      flushList()
      continue
    }

    // 标题、列表、引用和分隔线优先匹配，避免被当作普通段落。
    const heading = trimmed.match(/^(#{1,3})\s+(.*)$/)
    if (heading) {
      flushParagraph()
      flushList()
      blocks.push({ type: `h${heading[1].length}`, text: heading[2] })
      continue
    }

    if (/^[-*]\s+/.test(trimmed)) {
      flushParagraph()
      if (!listItems) listItems = []
      listItems.push(trimmed.replace(/^[-*]\s+/, ''))
      continue
    }

    if (trimmed.startsWith('> ')) {
      flushParagraph()
      flushList()
      blocks.push({ type: 'quote', text: trimmed.slice(2) })
      continue
    }

    if (/^-{3,}$/.test(trimmed)) {
      flushParagraph()
      flushList()
      blocks.push({ type: 'hr' })
      continue
    }

    flushList()
    paragraph.push(line.trimEnd())
  }

  flushParagraph()
  flushList()
  return blocks
}

const blocks = computed(() => parseMarkdown(props.content))
</script>

<style scoped>
/* 简历预览排版：保持文档可读性，不覆盖 Element Plus 的表单样式。 */
.markdown-view { color: #26314d; font-size: 13px; line-height: 1.8; word-break: break-word; }
.markdown-view h1 { margin: 0 0 12px; padding-bottom: 12px; border-bottom: 1px solid #e8ebf3; font-size: 24px; line-height: 1.4; }
.markdown-view h2 { margin: 26px 0 12px; padding-left: 10px; border-left: 3px solid var(--brand); font-size: 17px; line-height: 1.5; }
.markdown-view h3 { margin: 18px 0 8px; font-size: 14px; line-height: 1.6; }
.markdown-view p { margin: 8px 0; white-space: pre-wrap; }
.markdown-view ul { margin: 6px 0 12px; padding-left: 20px; }
.markdown-view li { margin: 4px 0; }
.markdown-view blockquote { margin: 12px 0; padding: 10px 13px; border-left: 3px solid #d9e2ff; background: #f5f8ff; color: #5b6780; }
.markdown-view hr { margin: 24px 0; border: 0; border-top: 1px solid #e8ebf3; }
</style>
