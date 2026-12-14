<script setup lang="ts">
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import ThemeToggle from '@/components/ThemeToggle.vue'
</script>

<template>
  <el-config-provider :locale="zhCn">
    <router-view />
    <ThemeToggle />
  </el-config-provider>
</template>
