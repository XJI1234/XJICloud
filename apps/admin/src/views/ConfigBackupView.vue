<script setup lang="ts">
import { ref, watch } from 'vue'
import { adminRequest } from '@/api/adminClient'

type Preview = { ticket: string; changes: string[]; warnings: string[]; deploymentChanged: boolean }
const password = ref(''), repeat = ref(''), unlock = ref('')
const file = ref<File>(), preview = ref<Preview>()
const busy = ref(false), error = ref(''), result = ref('')
watch([file, unlock], () => { preview.value = undefined })

async function run(action: 'export' | 'preview' | 'restore') {
  if (busy.value) return
  if (action === 'restore' && (!preview.value || !window.confirm('确认合并列出的运行配置和凭据？同名项将被覆盖。'))) return
  busy.value = true
  error.value = result.value = ''
  const path = `/api/v1/admin/config-backup/${action}`
  try {
    if (action === 'export') {
      if (password.value !== repeat.value) throw new Error('两次输入的密码不同')
      const data = await adminRequest<string>(path, { method: 'POST', body: JSON.stringify({ password: password.value }) })
      const bytes = Uint8Array.from(atob(data), c => c.charCodeAt(0))
      const link = document.createElement('a')
      link.href = URL.createObjectURL(new Blob([bytes], { type: 'application/octet-stream' }))
      link.download = `xjicloud-${new Date().toISOString().slice(0, 10)}.xjicfg`
      link.click()
      setTimeout(() => URL.revokeObjectURL(link.href), 10000)
      password.value = repeat.value = ''
      result.value = '已生成加密备份，请妥善保存文件和密码。'
      return
    }
    if (!file.value || file.value.size > 8388660) throw new Error('请选择有效的备份文件，最大约 8 MiB')
    const bytes = new Uint8Array(await file.value.arrayBuffer())
    let raw = ''
    for (let i = 0; i < bytes.length; i += 32768) raw += String.fromCharCode(...bytes.subarray(i, i + 32768))
    const body = JSON.stringify({ file: btoa(raw), password: unlock.value, ticket: preview.value?.ticket })
    preview.value = undefined
    if (action === 'preview') preview.value = await adminRequest<Preview>(path, { method: 'POST', body })
    else {
      result.value = await adminRequest<string>(path, { method: 'POST', body })
      unlock.value = ''
    }
  } catch (e) { error.value = e instanceof Error ? e.message : '操作失败，请重试' }
  finally { busy.value = false }
}
</script>

<template>
  <section class="backup">
    <h1 class="admin-page-title">备份/恢复</h1>
    <p>包含训练、云服务、OSS、AutoDL Token 和含 JWT 密钥的部署配置。不包含用户数据、任务或模型。</p>
    <form @submit.prevent="run('export')">
      <fieldset :disabled="busy">
        <legend>导出加密备份</legend>
        <label>设置备份密码（至少 12 位）<input v-model="password" type="password" autocomplete="new-password" minlength="12" maxlength="1024" required></label>
        <label>再次输入密码<input v-model="repeat" type="password" autocomplete="new-password" required></label>
        <button class="cloud-btn" type="submit">下载加密备份</button>
      </fieldset>
    </form>
    <form @submit.prevent="run('preview')">
      <fieldset :disabled="busy">
        <legend>导入与恢复</legend>
        <label>备份文件<input type="file" accept=".xjicfg" required @change="file = ($event.target as HTMLInputElement).files?.[0]"></label>
        <label>备份密码<input v-model="unlock" type="password" autocomplete="off" minlength="12" maxlength="1024" required></label>
        <button class="cloud-btn cloud-btn--ghost" type="submit">预览差异</button>
        <template v-if="preview">
          <h3>将合并 {{ preview.changes.length }} 项运行配置</h3>
          <p>预览 5 分钟内有效。缺少的项保留当前值，部署文件需离线恢复。</p>
          <ul><li v-for="line in preview.changes" :key="line">{{ line }}</li></ul>
          <h3 v-if="preview.warnings.length">兼容性与离线项</h3>
          <ul><li v-for="line in preview.warnings" :key="line">{{ line }}</li></ul>
          <button class="cloud-btn" type="button" :disabled="!preview.changes.length" @click="run('restore')">确认恢复运行配置</button>
        </template>
      </fieldset>
    </form>
    <p v-if="error" class="error-text" role="alert">{{ error }}</p>
    <p role="status">{{ busy ? '处理中…' : result }}</p>
  </section>
</template>

<style scoped>
.backup { max-width: 760px; overflow-wrap: anywhere; }
fieldset { display: grid; gap: 16px; margin: 24px 0; padding: 20px; border: 1px solid #cbd5e1; border-radius: 10px; min-width: 0; }
legend { font-weight: 600; padding: 0 8px; }
label { display: grid; gap: 6px; }
input { max-width: 100%; padding: 9px; border: 1px solid #cbd5e1; border-radius: 6px; }
button { justify-self: start; }
ul, h3, p { margin: 0; line-height: 1.7; }
</style>
