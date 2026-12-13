import { createRouter, createWebHistory } from 'vue-router'
import { useAdminAuthStore } from '@/stores/auth'

const router = createRouter({
  history: createWebHistory('/admin/'),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/LoginView.vue'),
    },
    {
      path: '/',
      component: () => import('@/layouts/AdminLayout.vue'),
      meta: { requiresAuth: true },
      children: [
        { path: '', name: 'dashboard', component: () => import('@/views/DashboardView.vue') },
        { path: 'oss', name: 'oss', component: () => import('@/views/OssSettingsView.vue') },
        {
          path: 'cloud-services',
          name: 'cloud-services',
          component: () => import('@/views/CloudServicesView.vue'),
        },
        {
          path: 'cloud-access-keys',
          redirect: { name: 'cloud-services' },
        },
        { path: 'workers', name: 'workers', component: () => import('@/views/WorkersView.vue') },
        { path: 'jobs', name: 'jobs', component: () => import('@/views/JobsView.vue') },
        { path: 'training-settings', name: 'training-settings', component: () => import('@/views/TrainingSettingsView.vue') },
        { path: 'config-backup', name: 'config-backup', component: () => import('@/views/ConfigBackupView.vue') },
      ],
    },
  ],
})

router.beforeEach((to) => {
  const authStore = useAdminAuthStore()
  if (to.meta.requiresAuth && !authStore.isAuthenticated) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  if (to.name === 'login' && authStore.isAuthenticated) {
    return { name: 'dashboard' }
  }
  return true
})

export default router
