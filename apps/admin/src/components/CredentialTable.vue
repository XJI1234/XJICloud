<script setup lang="ts" generic="Row extends { id: string; name: string; current: boolean; updatedAt: string } & ({ accessKeyHint: string } | { tokenHint: string })">
defineProps<{
  rows: Row[]
  pending: boolean
  testResults: Record<string, string>
  formatTime: (value: string) => string
}>()

defineEmits<{
  select: [row: Row]
  test: [row: Row]
  rename: [row: Row]
  delete: [row: Row]
}>()
</script>

<template>
  <div class="credential-table-wrap">
    <table class="admin-table credential-table">
      <thead>
        <tr>
          <th>名称</th>
          <th>脱敏值</th>
          <th>当前</th>
          <th>更新时间</th>
          <th>操作</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="item in rows" :key="item.id">
          <td>{{ item.name }}</td>
          <td><code>{{ 'tokenHint' in item ? item.tokenHint : item.accessKeyHint }}</code></td>
          <td>
            <span v-if="item.current" class="badge badge--success">当前</span>
            <span v-else class="credential-muted">非当前</span>
          </td>
          <td>{{ formatTime(item.updatedAt) }}</td>
          <td>
            <div class="credential-actions">
              <button class="cloud-btn cloud-btn--ghost" type="button" :disabled="pending || item.current" @click="$emit('select', item)">选用</button>
              <button class="cloud-btn cloud-btn--ghost" type="button" :disabled="pending" @click="$emit('test', item)">测通</button>
              <button class="cloud-btn cloud-btn--ghost" type="button" :disabled="pending" @click="$emit('rename', item)">改名</button>
              <button class="cloud-btn cloud-btn--danger" type="button" :disabled="pending || item.current" @click="$emit('delete', item)">删除</button>
            </div>
            <p v-if="testResults[item.id]" class="credential-test-detail">{{ testResults[item.id] }}</p>
          </td>
        </tr>
      </tbody>
    </table>
  </div>
</template>

<style scoped>
.credential-table-wrap { overflow-x: auto; }
.credential-table td { vertical-align: top; }
.credential-actions { display: flex; flex-wrap: wrap; gap: 8px; }
.credential-actions .cloud-btn { min-height: 32px; padding: 0 10px; }
.credential-test-detail, .credential-muted { color: #94a3b8; }
.credential-test-detail { margin: 8px 0 0; font-size: 12px; }
</style>
