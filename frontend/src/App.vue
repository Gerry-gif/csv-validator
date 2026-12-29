<script setup lang="ts">
import { computed, ref, shallowRef, onUnmounted } from 'vue'
import Icon from './Icon.vue'
import ValidationResults from './ValidationResults.vue'
import HistoryView from './HistoryView.vue'
import { validateFile, type ValidationResult } from './validation'
import './style.css'

const route = ref(location.hash)
const historyOpen = computed(() => route.value.startsWith('#/history'))
const taskId = computed(() => route.value.match(/^#\/(?:history|result)\/(\d+)$/)?.[1])
const file = shallowRef<File>()
const result = shallowRef<ValidationResult>()
const error = ref('')
const processing = ref(false)
const dragging = ref(false)

function navigate() {
  route.value = location.hash
  error.value = ''
  result.value = undefined
  file.value = undefined
}
window.addEventListener('hashchange', navigate)
onUnmounted(() => window.removeEventListener('hashchange', navigate))

function select(files: FileList | null) {
  dragging.value = false
  if (processing.value || !files?.length) return
  if (files.length !== 1 || !files[0].name.toLowerCase().endsWith('.csv')) {
    error.value = '请一次选择一个 .csv 文件。'
    return
  }
  if (result.value) history.replaceState(null, '', '#/')
  result.value = undefined
  error.value = ''
  file.value = files[0]
}

function onChange(event: Event) {
  const input = event.target as HTMLInputElement
  select(input.files)
  input.value = '' // 可再次选择原文件，包括修改后保留原名的文件。
}

async function submit() {
  if (!file.value || processing.value || result.value) return
  processing.value = true
  error.value = ''
  const selected = file.value
  try {
    const saved = await validateFile(selected)
    if (file.value !== selected) return
    result.value = saved
    history.replaceState(null, '', '#/result/' + saved.id)
  } catch (reason) {
    if (file.value !== selected) return
    error.value = reason instanceof Error ? reason.message : '上传失败，请检查文件后重试。'
  } finally {
    processing.value = false
  }
}
</script>

<template>
  <header>
    <div class="container bar">
      <span class="brand"><span class="logo"><Icon name="brand" /></span>CSV 数据校验台</span>
      <nav aria-label="主导航">
        <a href="#/" :aria-current="!historyOpen ? 'page' : undefined">校验工作台</a>
        <a href="#/history" :aria-current="historyOpen ? 'page' : undefined">历史记录</a>
      </nav>
      <span class="local"><Icon name="shield" />本地处理</span>
    </div>
  </header>

  <main v-if="historyOpen || taskId" class="container">
    <HistoryView :key="route" :task-id="taskId" :from-history="historyOpen" />
  </main>
  <main v-else class="container">
    <h1>人员名单校验</h1>
    <p v-if="!result" class="intro">上传 CSV 名单，检查必填项、邮箱格式和重复邮箱。</p>

    <form class="panel" :class="{ compact: result }" :aria-busy="processing" @submit.prevent="submit">
      <label class="picker" :class="{ dragging }" @dragover.prevent="dragging = !processing"
        @dragleave="dragging = false" @drop.prevent="select($event.dataTransfer?.files ?? null)">
        <input type="file" aria-label="选择 CSV 文件" accept=".csv,text/csv"
          :disabled="processing" @change="onChange" />

        <template v-if="file">
          <span class="tile"><Icon name="file" /></span>
          <span class="file-info">
            <strong>{{ result?.fileName ?? file.name }}</strong>
            <span>{{ file.size < 1024 ? file.size + ' B' : (file.size / 1024).toFixed(1) + ' KB' }}</span>
          </span>
          <span v-if="!processing" class="change"><Icon name="replace" />更换文件</span>
        </template>
        <template v-else>
          <svg class="upload" width="76" height="66" viewBox="0 0 76 66" fill="none" aria-hidden="true">
            <path d="M16 44A11 11 0 0 1 13 23a15 15 0 0 1 23-11A17 17 0 0 1 65 25a10 10 0 0 1-5 19Z" fill="#d8e7ff"/>
            <rect x="18" y="10" width="40" height="48" rx="6" fill="white" stroke="#8db2ff" stroke-width="2"/>
            <path d="M25 20h26M25 26h26M25 32h26" stroke="#b9d3ff" stroke-width="2" stroke-linecap="round"/>
            <circle cx="38" cy="47" r="16" fill="#3168e4"/>
            <path d="M38 54V40m-6 6 6-6 6 6" stroke="white" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"/>
          </svg>
          <strong>拖放 CSV 文件到此处，或<span class="link">选择文件</span></strong>
          <span class="hint">仅支持 UTF-8 编码的 CSV 文件</span>
        </template>
      </label>

      <div class="actions" role="status">
        <span v-if="result" class="complete"><Icon name="success" />校验完成</span>
        <template v-else>
          <span>{{ processing ? '正在上传文件并校验数据…' : file ? '已选择 1 个文件' : '尚未选择文件' }}</span>
          <button type="submit" :disabled="!file || processing">
            {{ processing ? '处理中' : '开始校验' }}
            <Icon :name="processing ? 'spinner' : 'arrow'" :class="{ spin: processing }" />
          </button>
        </template>
      </div>
    </form>

    <p v-if="error" class="error" role="alert">
      <Icon name="error" />{{ error }}{{ result ? '仍显示上一次校验结果。' : '' }}
    </p>
    <ValidationResults v-if="result" :result="result" />
    <section v-else class="guide">
      <h2>表头要求</h2>
      <p>仅包含以下三列，列名区分大小写，顺序不限。</p>
      <ul class="panel">
        <li><code>name</code><span>姓名 · 必填</span></li>
        <li><code>email</code><span>邮箱 · 必填</span></li>
        <li><code>department</code><span>部门 · 可为空</span></li>
      </ul>
    </section>
  </main>
</template>
