<script setup lang="ts">
import { ref, shallowRef } from 'vue'
import Icon from './Icon.vue'
import ValidationResults from './ValidationResults.vue'
import { listValidations, getValidation, type ValidationSummary, type ValidationResult } from './validation'

const props = defineProps<{taskId?: string, fromHistory: boolean}>()
const history = shallowRef<ValidationSummary[]>([])
const result = shallowRef<ValidationResult>()
const loading = ref(false)
const error = ref('')
const formatTime = (time: string) => new Date(time).toLocaleString('zh-CN', { hour12: false })

async function load() {
  error.value = ''
  loading.value = true
  try {
    if (props.taskId) result.value = await getValidation(props.taskId)
    else history.value = await listValidations()
  } catch (reason) {
    error.value = reason instanceof Error ? reason.message : '加载失败，请稍后重试。'
  } finally {
    loading.value = false
  }
}

load()
</script>

<template>
  <a v-if="taskId" class="back" :href="fromHistory ? '#/history' : '#/'">
    <Icon name="back" />{{ fromHistory ? '返回历史记录' : '重新选择文件' }}
  </a>
  <h1>{{ taskId ? '校验结果' : '历史记录' }}</h1>
  <p v-if="loading" role="status" class="intro">正在加载…</p>
  <div v-else-if="error" class="error" role="alert">
    <Icon name="error" />{{ error }}
    <button type="button" @click="load">重试</button>
  </div>
  <template v-else-if="result">
    <div class="panel compact saved">
      <span class="tile"><Icon name="file" /></span>
      <span class="file-info">
        <strong>{{ result.fileName }}</strong>
        <time :datetime="result.uploadedAt">{{ formatTime(result.uploadedAt) }}</time>
      </span>
    </div>
    <ValidationResults :result="result" />
  </template>
  <section v-else class="panel log">
    <p v-if="!history.length" class="empty">暂无历史记录</p>
    <template v-else>
      <div class="log-line log-header">
        <span>文件名</span><span>上传时间</span><span>总记录数</span><span>合格</span><span>不合格</span><span>操作</span>
      </div>
      <div v-for="item in history" :key="item.id" class="log-line">
        <strong>{{ item.fileName }}</strong>
        <time :datetime="item.uploadedAt">{{ formatTime(item.uploadedAt) }}</time>
        <span><small>总数 </small>{{ item.totalCount }}</span>
        <span class="pass"><small>合格 </small>{{ item.validCount }}</span>
        <span class="fail"><small>不合格 </small>{{ item.invalidCount }}</span>
        <a :href="'#/history/' + item.id">查看详情 <Icon name="arrow" /></a>
      </div>
    </template>
  </section>
</template>
