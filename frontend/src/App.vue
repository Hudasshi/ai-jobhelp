<template>
  <!-- 根组件不承载导航或业务状态，只把当前路由页面渲染到出口。 -->
  <router-view />
</template>

<script setup>
/*
 * 认证守卫在 router/index.js 中完成，登录后的侧边栏和顶栏在 MainLayout.vue 中
 * 统一渲染；根组件保持极薄，避免页面切换时重复初始化全局状态。
 */
</script>
