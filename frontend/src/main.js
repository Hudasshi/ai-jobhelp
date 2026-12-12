import { createApp } from 'vue'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'
import App from './App.vue'
import router from './router'
import './styles/main.css'

/**
 * 前端应用入口。
 *
 * <p>初始化顺序为：创建根应用 → 注册路由 → 安装 Element Plus（中文语言包）
 * → 挂载到 #app。全局样式在挂载前导入，保证首屏渲染时品牌变量和基础布局
 * 已经生效，避免页面出现未样式化的闪烁。</p>
 */
createApp(App)
  .use(router)
  .use(ElementPlus, { locale: zhCn })
  .mount('#app')
