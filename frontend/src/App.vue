<script setup lang="ts">
import { onMounted, ref } from 'vue'

const message = ref('正在检查服务连接…')

onMounted(async () => {
  try {
    const response = await fetch('/api/health')
    if (!response.ok) throw new Error()
    const health = await response.json()
    if (health.status !== 'UP' || !health.sqliteVersion) throw new Error()
    message.value = `后端已连接 · SQLite ${health.sqliteVersion}`
  } catch {
    message.value = '连接失败，请检查后端服务与数据库后刷新页面。'
  }
})
</script>

<template>
  <main>
    <h1>CSV 数据校验台</h1>
    <p role="status">{{ message }}</p>
  </main>
</template>

<style>
body {
  margin: 0;
  background: #f5f7fa;
  color: #182b42;
  font-family: system-ui, sans-serif;
}

main {
  max-width: 40rem;
  margin: 12vh auto;
  padding: 0 1.5rem;
}

h1 {
  font-size: 1.75rem;
}

p {
  color: #455c71;
}
</style>
