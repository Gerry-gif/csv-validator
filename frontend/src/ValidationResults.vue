<script setup lang="ts">
import { computed, ref } from 'vue'
import Icon from './Icon.vue'
import { downloadResult, type ExportFile, type ValidationResult } from './validation'

const props = defineProps<{ result: ValidationResult }>()
const filters = ['全部', '合格', '不合格'] as const
const filter = ref<typeof filters[number]>('全部')
const rows = computed(() => filter.value === '全部' ? props.result.records
  : props.result.records.filter(row => row.valid === (filter.value === '合格')))
const downloads = [
  { file: 'valid.csv', label: '下载合格' },
  { file: 'invalid.csv', label: '下载不合格' },
] as const
const downloading = ref<ExportFile>()
const error = ref('')

async function download(filename: ExportFile) {
  downloading.value = filename
  error.value = ''
  try {
    await downloadResult(props.result.id, filename)
  } catch (reason) {
    error.value = reason instanceof Error ? reason.message : '下载失败，请稍后重试。'
  } finally {
    downloading.value = undefined
  }
}
</script>

<template>
  <dl aria-label="校验统计">
    <div class="panel">
      <dt><span class="tile"><Icon name="records" /></span>总记录数</dt>
      <dd>{{ result.totalCount }}</dd>
    </div>
    <div class="panel pass">
      <dt><span class="tile"><Icon name="success" /></span>合格</dt>
      <dd>{{ result.validCount }}</dd>
    </div>
    <div class="panel fail">
      <dt><span class="tile"><Icon name="error" /></span>不合格</dt>
      <dd>{{ result.invalidCount }}</dd>
    </div>
  </dl>

  <section class="panel details">
    <div class="toolbar">
      <h2>校验明细</h2>
      <div class="filters" role="group" aria-label="筛选校验结果">
        <button v-for="option in filters" :key="option" type="button" :aria-pressed="option === filter"
          @click="filter = option">{{ option }}</button>
      </div>
      <div class="exports">
        <button v-for="item in downloads" :key="item.file" type="button" :title="item.file"
          :disabled="!!downloading" @click="download(item.file)">
          <Icon v-if="downloading === item.file" name="spinner" class="spin" />
          <Icon v-else name="download" />{{ item.label }}
        </button>
      </div>
    </div>
    <p v-if="error" class="error" role="alert"><Icon name="error" />{{ error }}</p>
    <div v-if="rows.length" :key="filter" class="table-scroll">
      <table aria-label="校验明细">
        <thead>
          <tr><th>序号</th><th>姓名</th><th>邮箱</th><th>部门</th><th>校验结果</th><th>错误原因</th></tr>
        </thead>
        <tbody>
          <tr v-for="row in rows" :key="row.recordNo">
            <td>{{ row.recordNo }}</td>
            <td>{{ row.name }}</td>
            <td>{{ row.email }}</td>
            <td>{{ row.department }}</td>
            <td>
              <span class="badge" :class="row.valid ? 'pass' : 'fail'">
                <Icon :name="row.valid ? 'success' : 'error'" />{{ row.valid ? '合格' : '不合格' }}
              </span>
            </td>
            <td :class="{ fail: !row.valid }">{{ row.errors.join('；') }}</td>
          </tr>
        </tbody>
      </table>
    </div>
    <p v-else class="empty">{{ result.records.length ? '暂无' + filter + '记录' : '文件只有表头，没有数据记录。' }}</p>
  </section>
</template>
