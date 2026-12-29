<template>
  <div class="pet-detail-page" v-loading="loading">
    <div class="page-container" v-if="pet">
      <section class="hero-section">
        <div class="hero-grid">
          <PetImageCarousel :images="petImages" :pet-name="pet?.name" />
          <PetInfoCard :pet="pet" :is-favorited="isFavorited" @toggle-favorite="toggleFavorite">
            <template #actions>
              <button
                v-if="!userStore.isAdmin"
                class="visit-btn"
                @click="openVisitDialog"
              >预约探访</button>
              <button
                v-if="!userStore.isAdmin"
                class="adopt-btn"
                :disabled="pet.status && pet.status !== 'available'"
                @click="openAdoptDialog"
              >
                <span>{{ !pet.status || pet.status === 'available' ? '立即申请领养' : statusText }}</span>
                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12h14M12 5l7 7-7 7"/></svg>
              </button>
              <div v-else class="admin-tip">管理员账号无法申请领养</div>
            </template>
          </PetInfoCard>
        </div>
      </section>

      <CommentSection
        :pet-id="pet.id"
        :comments="comments"
        :loading="commentLoading"
        :is-logged-in="userStore.isLoggedIn"
        :is-admin="userStore.isAdmin"
        :current-user-id="userStore.userInfo?.id"
        @load-comments="loadComments"
        @submit-comment="submitComment"
        @delete-comment="removeComment"
      />
    </div>

    <div v-if="!loading && !pet" class="not-found">
      <el-empty :description="loadError ? '没有找到这只宠物，可能已下架或被删除' : '宠物不存在'">
        <el-button type="primary" @click="$router.push('/pet')">返回宠物列表</el-button>
      </el-empty>
    </div>

    <AdoptFormDialog
      v-model:visible="showAdoptDialog"
      :pet-id="pet?.id"
      :pet-name="pet?.name || ''"
      :loading="adoptLoading"
      :initial-form="adoptInitialForm"
      @submit="submitAdopt"
    >
      <template #pet-image>
        <img v-if="currentImage" :src="currentImage" />
      </template>
    </AdoptFormDialog>

    <el-dialog v-model="visitVisible" title="预约探访" width="min(480px, calc(100vw - 24px))">
      <el-form label-width="86px">
        <el-form-item label="到访日期">
          <el-date-picker v-model="visitForm.visitDate" type="date" value-format="YYYY-MM-DD"
            :disabled-date="disableVisitDate" placeholder="选择日期" style="width:100%" @change="loadSlots" />
        </el-form-item>
        <el-form-item label="到访时段">
          <el-select v-model="visitForm.timeSlot" placeholder="选择时段" style="width:100%">
            <el-option v-for="s in visitSlots" :key="s.slot" :value="s.slot"
              :label="`${s.slot}（余 ${s.remaining}）`" :disabled="!s.available" />
          </el-select>
        </el-form-item>
        <el-form-item label="到访人">
          <el-input v-model="visitForm.visitorName" maxlength="50" placeholder="到访人真实姓名" />
        </el-form-item>
        <el-form-item label="手机号">
          <el-input v-model="visitForm.phone" maxlength="11" placeholder="用于接收预约结果" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="visitForm.note" type="textarea" :rows="2" maxlength="500" placeholder="同行人数、方便到访的时间等（可选）" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="visitVisible = false">取消</el-button>
        <el-button type="primary" :loading="visitSubmitting" @click="submitVisit">提交预约</el-button>
      </template>
    </el-dialog>

    <LoginPrompt
      v-model:visible="showLoginPrompt"
      :title="loginPromptMsg.title"
      :message="loginPromptMsg.message"
      :confirm-text="loginPromptMsg.confirmText"
      @confirm="loginPromptMsg.onConfirm && loginPromptMsg.onConfirm()"
    />
  </div>
</template>

<script setup>
import { ref, computed, onMounted, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { getPet } from '@/api/pet'
import { applyAdoption } from '@/api/adopt'
import { listComments, addComment, deleteComment } from '@/api/comment'
import { addFavorite, removeFavorite, checkFavorite } from '@/api/favorite'
import { getVisitSlots, createVisitAppointment } from '@/api/visit'
import { useUserStore } from '@/stores/user'
import { ElMessage, ElMessageBox } from 'element-plus'
import { PET_PLACEHOLDER } from '@/utils/placeholder'
import PetImageCarousel from '@/components/pet/PetImageCarousel.vue'
import PetInfoCard from '@/components/pet/PetInfoCard.vue'
import CommentSection from '@/components/pet/CommentSection.vue'
import AdoptFormDialog from '@/components/pet/AdoptFormDialog.vue'
import LoginPrompt from '@/components/LoginPrompt.vue'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const loading = ref(true)
const pet = ref(null)
const loadError = ref(false)
const currentImage = ref('')
const isFavorited = ref(false)
const showAdoptDialog = ref(false)
const adoptLoading = ref(false)
const comments = ref([])
const commentLoading = ref(false)
const showLoginPrompt = ref(false)
const loginPromptMsg = ref({ title: '', message: '', onConfirm: null })

const visitVisible = ref(false)
const visitSubmitting = ref(false)
const visitSlots = ref([])
const visitForm = ref({ visitDate: '', timeSlot: '', visitorName: '', phone: '', note: '' })

function formatDate(d) {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}
function disableVisitDate(date) {
  const today = new Date(); today.setHours(0, 0, 0, 0)
  const max = new Date(today); max.setDate(max.getDate() + 30)
  return date < today || date > max
}
async function loadSlots() {
  if (!visitForm.value.visitDate) { visitSlots.value = []; return }
  try {
    const res = await getVisitSlots(visitForm.value.visitDate)
    visitSlots.value = res.data || []
    const current = visitSlots.value.find(s => s.slot === visitForm.value.timeSlot)
    if (!current || !current.available) {
      visitForm.value.timeSlot = visitSlots.value.find(s => s.available)?.slot || ''
    }
  } catch { visitSlots.value = [] }
}
function openVisitDialog() {
  if (!userStore.isLoggedIn) {
    promptLogin({ title: '请先登录', message: '预约探访需要登录账号，是否先去登录？', confirmText: '去登录', onConfirm: () => router.push('/login') })
    return
  }
  const user = userStore.userInfo || {}
  const tomorrow = new Date(); tomorrow.setDate(tomorrow.getDate() + 1)
  visitForm.value = {
    visitDate: formatDate(tomorrow),
    timeSlot: '',
    visitorName: user.realName || user.nickname || '',
    phone: user.phone || '',
    note: ''
  }
  visitVisible.value = true
  loadSlots()
}
async function submitVisit() {
  const f = visitForm.value
  if (!f.visitDate || !f.timeSlot) { ElMessage.warning('请选择到访日期和时段'); return }
  if (!f.visitorName.trim()) { ElMessage.warning('请填写到访人姓名'); return }
  if (!/^1[3-9]\d{9}$/.test(f.phone.trim())) { ElMessage.warning('请填写正确的手机号'); return }
  visitSubmitting.value = true
  try {
    await createVisitAppointment({
      petId: pet.value?.id,
      visitDate: f.visitDate,
      timeSlot: f.timeSlot,
      visitorName: f.visitorName.trim(),
      phone: f.phone.trim(),
      note: f.note.trim()
    })
    ElMessage.success('探访预约已提交，请等待管理员确认')
    visitVisible.value = false
  } finally { visitSubmitting.value = false }
}

const adoptInitialForm = computed(() => {
  const user = userStore.userInfo
  return { phone: user?.phone || '', address: user?.address || '', reason: '' }
})

const statusMap = { available: '待领养', adopting: '领养中', adopted: '已领养', offline: '已下架' }
const statusText = computed(() => {
  const s = pet.value?.status
  if (!s) return '待领养'
  return statusMap[s] || '待领养'
})

const petImages = computed(() => {
  if (!pet.value) return []
  const imgs = []
  if (pet.value.imageUrls?.length) imgs.push(...pet.value.imageUrls)
  else if (pet.value.cover) imgs.push(pet.value.cover)
  return imgs.length ? imgs : [PET_PLACEHOLDER]
})

async function loadPet() {
  loading.value = true
  loadError.value = false
  try {
    const res = await getPet(route.params.id)
    if (!res.data) throw new Error('not found')
    pet.value = res.data
    currentImage.value = petImages.value[0]
  } catch {
    pet.value = null
    loadError.value = true
  } finally { loading.value = false }
}

async function loadFavStatus() {
  if (!userStore.isLoggedIn) return
  try {
    const res = await checkFavorite(route.params.id)
    isFavorited.value = res.data ?? false
  } catch {}
}

async function toggleFavorite() {
  if (!userStore.isLoggedIn) {
    promptLogin({ title: '请先登录', message: '收藏功能需要登录账号，是否先去登录？', confirmText: '去登录', onConfirm: () => router.push('/login') })
    return
  }
  try {
    if (isFavorited.value) {
      await removeFavorite(route.params.id)
      isFavorited.value = false
      ElMessage.success('已取消收藏')
    } else {
      await addFavorite(route.params.id)
      isFavorited.value = true
      ElMessage.success('收藏成功')
    }
  } catch {}
}

function promptLogin({ title, message, confirmText, onConfirm }) {
  loginPromptMsg.value = { title, message, confirmText, onConfirm }
  showLoginPrompt.value = true
}

function openAdoptDialog() {
  if (!userStore.isLoggedIn) {
    promptLogin({ title: '请先登录', message: '领养申请需要登录账号，是否先去登录？', confirmText: '去登录', onConfirm: () => router.push('/login') })
    return
  }
  const user = userStore.userInfo
  if (!user?.phone || !user?.address) {
    promptLogin({ title: '信息不完整', message: '领养需要填写联系电话和地址，是否先去个人中心完善资料？', confirmText: '去完善', onConfirm: () => router.push('/profile') })
  } else {
    showAdoptDialog.value = true
  }
}

async function submitAdopt(data) {
  adoptLoading.value = true
  try {
    await applyAdoption({ petId: pet.value.id, ...data })
    ElMessage.success('申请提交成功，请等待审核')
    showAdoptDialog.value = false
    await loadPet()
  } finally { adoptLoading.value = false }
}

async function loadComments() {
  commentLoading.value = true
  try {
    const res = await listComments(route.params.id, { page: 1, size: 100 })
    comments.value = res.data?.records || res.data || []
  } finally { commentLoading.value = false }
}

async function submitComment(data, done) {
  try {
    await addComment({ petId: Number(route.params.id), ...data })
    ElMessage.success(data.parentId ? '回复成功' : '评论成功')
    done?.()
    loadComments()
  } catch {
    // 提交失败时保留输入内容，由用户重试
  }
}

async function removeComment(id) {
  try {
    await ElMessageBox.confirm('确定删除这条评论吗？', '提示', { type: 'warning' })
    await deleteComment(id)
    ElMessage.success('删除成功')
    loadComments()
  } catch {}
}

onMounted(() => {
  loadPet()
  loadFavStatus()
  loadComments().then(() => {
    const hash = route.hash
    if (hash && hash.startsWith('#comment-')) {
      nextTick(() => {
        const target = document.querySelector(hash)
        if (target) target.scrollIntoView({ behavior: 'smooth', block: 'center' })
      })
    }
  })
})
</script>

<style scoped>
.pet-detail-page {
  min-height: 100vh;
  background: rgba(255, 255, 255, 0.3);
}
.page-container {
  max-width: 1200px;
  margin: 0 auto;
  padding: 24px 20px 60px;
}
.not-found {
  max-width: 640px;
  margin: 60px auto;
  padding: 24px;
  background: var(--bg-card);
  border: 1px solid var(--border-light);
  border-radius: 20px;
}
.hero-section { margin-bottom: 32px; }
.hero-grid {
  display: grid;
  grid-template-columns: 1.05fr 1fr;
  gap: 24px;
  align-items: start;
}
.visit-btn {
  width: 100%;
  padding: 12px 16px;
  border-radius: 12px;
  border: 1px solid var(--brand-primary);
  background: transparent;
  color: var(--brand-primary);
  font-weight: 600;
  cursor: pointer;
  margin-bottom: 10px;
  transition: all 0.2s;
}
.visit-btn:hover { background: var(--surface-primary); }
.adopt-btn {
  display: flex; align-items: center; justify-content: center; gap: 8px;
  width: 100%;
  background: var(--brand-primary);
  color: #fff;
  border: none;
  padding: 14px 24px;
  border-radius: 14px;
  font-size: 15px;
  font-weight: 600;
  letter-spacing: 0.05em;
  cursor: pointer;
  box-shadow: 0 4px 16px var(--shadow-primary-30);
  transition: all 0.25s ease;
}
.adopt-btn:hover:not(:disabled) {
  background: var(--brand-primary-active);
  transform: translateY(-2px);
  box-shadow: 0 8px 24px var(--shadow-primary-40);
}
.adopt-btn svg { width: 18px; height: 18px; transition: transform 0.25s ease; }
.adopt-btn:hover:not(:disabled) svg { transform: translateX(4px); }
.adopt-btn:disabled {
  background: #d4d4dc;
  cursor: not-allowed;
  box-shadow: none;
}
.admin-tip {
  text-align: center;
  font-size: 13px;
  color: var(--text-secondary);
  padding: 14px;
  background: rgba(120, 120, 120, 0.06);
  border-radius: 14px;
}
@media (max-width: 768px) {
  .page-container { padding: 12px 12px 40px; }
  .hero-grid { grid-template-columns: 1fr; gap: 16px; }
  .hero-section { margin-bottom: 20px; }
}
</style>
