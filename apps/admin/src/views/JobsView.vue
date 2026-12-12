<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'
import { ApiError } from '@/stores/auth'
import { cancelJob, fetchJobs, retryJob, type JobResponse } from '@/api/adminClient'

const jobs = ref<JobResponse[]>([])
const errorMessage = ref('')

async function load() {
  try {
    jobs.value = await fetchJobs()
    errorMessage.value = ''
  } catch (error) {
    errorMessage.value = error instanceof ApiError ? error.message : '加载失败'
  }
}

async function retry(jobId: string) {
  try {
    await retryJob(jobId)
    await load()
  } catch (error) {
    errorMessage.value = error instanceof ApiError ? error.message : '重试失败'
  }
}

async function cancel(jobId: string) {
  try {
    await cancelJob(jobId)
    await load()
  } catch (error) {
    errorMessage.value = error instanceof ApiError ? error.message : '取消失败'
  }
}

let timer: ReturnType<typeof setInterval>
onMounted(() => {
  void load()
  timer = setInterval(() => {
    if (!document.hidden && jobs.value.some(j => j.cleanupPending || j.cancellationPending || ['RUNNING', 'QUEUED'].includes(j.status))) void load()
  }, 10000)
})
onUnmounted(() => clearInterval(timer))
</script>

<template>
  <div>
    <div class="admin-actions" style="margin-bottom: 16px">
      <h2 class="admin-page-title" style="margin: 0">训练任务</h2>
      <button class="cloud-btn cloud-btn--ghost" type="button" @click="load">刷新</button>
    </div>
    <p v-if="errorMessage" class="error-text">{{ errorMessage }}</p>
    <table class="admin-table">
      <thead>
        <tr>
          <th>名称</th>
          <th>状态</th>
          <th>进度</th>
          <th>阶段</th>
          <th>云资源与诊断</th>
          <th>创建时间</th>
          <th>操作</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="job in jobs" :key="job.id">
          <td>{{ job.name }}</td>
          <td>{{ job.status }}</td>
          <td>{{ job.progress }}%</td>
          <td>{{ job.stage }} {{ job.message }}</td>
          <td>
            <div>服务商：{{ job.provider || '未记录' }}</div>
            <div>任务状态：{{ job.computeStatus || '未获取' }}；云状态：{{ job.cloudStatus || '未获取' }}</div>
            <div v-if="job.errorMessage">失败原因：{{ job.errorMessage }}</div>
            <div v-if="job.computeStatusReason && job.computeStatusReason !== job.errorMessage">云状态说明：{{ job.computeStatusReason }}</div>
            <div v-if="job.cancellationPending">取消待确认</div>
            <div v-if="job.cleanupPending">资源清理待确认，暂不可重试</div>
            <div v-else-if="job.computeStatus && ['FAILED', 'COMPLETED', 'CANCELLED'].includes(job.status)">资源清理已确认或无需清理</div>
          </td>
          <td>{{ new Date(job.createdAt).toLocaleString('zh-CN') }}</td>
          <td class="admin-actions">
            <button
              v-if="job.status === 'FAILED' || job.status === 'CANCELLED'"
              :disabled="job.cleanupPending || job.cancellationPending"
              class="cloud-btn cloud-btn--primary"
              type="button"
              @click="retry(job.id)"
            >
              重试
            </button>
            <button
              v-if="job.status !== 'COMPLETED' && job.status !== 'CANCELLED'"
              class="cloud-btn cloud-btn--danger"
              type="button"
              @click="cancel(job.id)"
            >
              取消
            </button>
            <a v-if="job.downloadUrl" class="cloud-btn cloud-btn--ghost" :href="job.downloadUrl" target="_blank">下载</a>
          </td>
        </tr>
      </tbody>
    </table>
  </div>
</template>
