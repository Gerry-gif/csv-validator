<script setup lang="ts">
import Icon from './Icon.vue'
import type { ValidationResult } from './validation'

defineProps<{ result: ValidationResult }>()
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
    <h2>校验明细</h2>
    <div v-if="result.records.length" class="table-scroll">
      <table aria-label="校验明细">
        <thead>
          <tr><th>序号</th><th>姓名</th><th>邮箱</th><th>部门</th><th>校验结果</th><th>错误原因</th></tr>
        </thead>
        <tbody>
          <tr v-for="row in result.records" :key="row.recordNo">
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
    <p v-else class="empty">文件只有表头，没有数据记录。</p>
  </section>
</template>
