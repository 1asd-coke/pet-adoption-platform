<template>
  <!-- 前台布局容器：导航栏 + 路由视口 + 页脚 -->
  <el-container class="front-layout">
    <el-affix :offset="0" class="front-affix">
      <el-menu mode="horizontal" :ellipsis="false" :show-timeout="100" :hide-timeout="200" :default-active="activeMenu" class="front-navbar">
        <!-- Logo / 品牌标识 -->
        <el-menu-item index="logo" class="logo-item" @click="goHome">
          <span class="logo-text">Claw Pet</span>
        </el-menu-item>
        <button class="mobile-menu-btn" type="button" aria-label="打开导航菜单" @click="mobileMenuOpen = true">
          <svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round"><line x1="3" y1="6" x2="21" y2="6"/><line x1="3" y1="12" x2="21" y2="12"/><line x1="3" y1="18" x2="21" y2="18"/></svg>
        </button>
        <div class="flex-grow" />
        <el-menu-item index="home" class="desktop-only" @click="$router.push('/home')">
          <el-icon><HomeFilled /></el-icon>首页
        </el-menu-item>
        <!-- 宠物分类导航 - 动态加载所有活跃分类 -->
        <el-sub-menu index="pet" class="desktop-only" :class="{ 'route-active': activeMenu === 'pet' }">
          <template #title>
            <span class="nav-title-clickable" @click.stop="$router.push('/pet')">
              <el-icon><Goods /></el-icon>宠物列表
            </span>
            <el-icon class="el-sub-menu__icon-arrow"><ArrowDown /></el-icon>
          </template>
          <el-menu-item index="pet-all" @click="$router.push('/pet')">
            <span class="cat-all">全部</span>
          </el-menu-item>
          <el-menu-item
            v-for="cat in categories"
            :key="cat.id"
            :index="'pet-cat-' + cat.id"
            @click="$router.push(`/pet?categoryId=${cat.id}`)"
          >
            {{ cat.icon }} {{ cat.name }}
          </el-menu-item>
        </el-sub-menu>
        <el-sub-menu index="learn" class="desktop-only" :class="{ 'route-active': activeMenu === 'learn' }">
          <template #title>
            <span class="nav-title-clickable" @click.stop="$router.push('/guide')">
              <el-icon><Reading /></el-icon>关于领养
            </span>
            <el-icon class="el-sub-menu__icon-arrow"><ArrowDown /></el-icon>
          </template>
          <el-menu-item index="guide" @click="$router.push('/guide')">
            <el-icon><Document /></el-icon>领养须知
          </el-menu-item>
          <el-menu-item index="tip" @click="$router.push('/tip')">
            <el-icon><Tickets /></el-icon>小常识
          </el-menu-item>
        </el-sub-menu>
        <el-menu-item index="story" class="desktop-only" @click="$router.push('/adoption-stories')">
          <el-icon><PictureFilled /></el-icon>领养故事
        </el-menu-item>
        <el-menu-item index="dark" class="desktop-only" @click="toggleDark">
          <el-icon><Moon v-if="!isDark" /><Sunny v-else /></el-icon>{{ isDark ? '浅色模式' : '深色模式' }}
        </el-menu-item>
        <!-- 联系收容所 -->
        <el-sub-menu index="shelter" class="desktop-only" :class="{ 'route-active': activeMenu === 'shelter' }">
          <template #title>
            <el-icon><Location /></el-icon>联系收容所
            <el-icon class="el-sub-menu__icon-arrow"><ArrowDown /></el-icon>
          </template>
          <div class="shelter-dropdown" @click.stop>
            <div class="sd-name">{{ shelter?.name || '收容所信息' }}</div>
            <div class="sd-item"><el-icon><Location /></el-icon> {{ shelter?.address || '暂无' }}</div>
            <div class="sd-item"><el-icon><Phone /></el-icon> {{ shelter?.phone || '暂无' }}</div>
            <div class="sd-item" v-if="shelter?.workHours"><el-icon><Clock /></el-icon> {{ shelter.workHours }}</div>
            <div class="sd-item" v-if="shelter?.wechat"><el-icon><ChatLineSquare /></el-icon> 微信: {{ shelter.wechat }}</div>
          </div>
        </el-sub-menu>
        <div class="flex-grow" />
        <!-- 已登录用户：通知铃铛 + 用户菜单 -->
        <div class="nav-right">
        <template v-if="userStore.isLoggedIn">
          <NotificationBell />
          <el-sub-menu index="user">
            <template #title>
              <!-- 用户头像，未设置头像时展示首字母 -->
              <el-avatar :size="28" :src="userStore.userInfo?.avatar" class="user-avatar">
                {{ userStore.username?.charAt(0)?.toUpperCase() }}
              </el-avatar>
              <span class="username-text">{{ userStore.userInfo?.nickname || userStore.username }}</span>
              <el-tag
                :type="userStore.isAdmin ? 'danger' : 'primary'"
                size="small"
                class="role-tag"
              >{{ userStore.isAdmin ? '管理员' : '用户' }}</el-tag>
            </template>
            <!-- 普通用户可访问我的申请 -->
            <el-menu-item index="my-adopt" v-if="!userStore.isAdmin" @click="$router.push('/adopt')">
              <el-icon><Document /></el-icon>我的申请
            </el-menu-item>
            <el-menu-item index="my-fav" @click="$router.push('/favorite')">
              <el-icon><Star /></el-icon>我的收藏
            </el-menu-item>
            <el-menu-item index="my-comments" @click="$router.push('/message?tab=my')">
              <el-icon><ChatLineSquare /></el-icon>我的评论
            </el-menu-item>
            <el-menu-item index="profile" @click="$router.push('/profile')">
              <el-icon><User /></el-icon>个人中心
            </el-menu-item>
            <!-- 管理员入口 -->
            <el-menu-item index="admin" v-if="userStore.isAdmin" @click="$router.push('/admin/dashboard')">
              <el-icon><Setting /></el-icon>管理后台
            </el-menu-item>
            <el-menu-item index="theme" @click="showThemeSwitcher">
              <el-icon><MagicStick /></el-icon>主题切换
            </el-menu-item>
            <el-divider style="margin:4px 0" />
            <el-menu-item index="logout" @click="handleLogout">
              <el-icon><SwitchButton /></el-icon>退出登录
            </el-menu-item>
          </el-sub-menu>
        </template>
        <!-- 未登录用户：登录/注册按钮 -->
        <template v-else>
          <el-menu-item index="login" @click="$router.push('/login')">登录</el-menu-item>
          <el-menu-item index="register" @click="$router.push('/register')">注册</el-menu-item>
        </template>
        </div>
      </el-menu>
    </el-affix>

    <!-- 移动端导航抽屉 -->
    <el-drawer v-model="mobileMenuOpen" direction="ltr" size="280px" title="Claw Pet" class="mobile-nav-drawer">
      <nav class="mobile-nav">
        <button class="mobile-nav-item" @click="goMobile('/home')">首页</button>
        <div class="mobile-nav-group">宠物列表</div>
        <button class="mobile-nav-item sub" @click="goMobile('/pet')">全部宠物</button>
        <button v-for="cat in categories" :key="cat.id" class="mobile-nav-item sub" @click="goMobile(`/pet?categoryId=${cat.id}`)">
          {{ cat.icon }} {{ cat.name }}
        </button>
        <div class="mobile-nav-group">关于领养</div>
        <button class="mobile-nav-item sub" @click="goMobile('/guide')">领养须知</button>
        <button class="mobile-nav-item sub" @click="goMobile('/tip')">小常识</button>
        <button class="mobile-nav-item" @click="goMobile('/adoption-stories')">领养故事</button>
        <div v-if="shelter" class="mobile-shelter">
          <div class="sd-name">{{ shelter.name || '收容所信息' }}</div>
          <div class="sd-item">{{ shelter.address || '暂无地址' }}</div>
          <div class="sd-item">{{ shelter.phone || '暂无电话' }}</div>
          <div v-if="shelter.workHours" class="sd-item">{{ shelter.workHours }}</div>
        </div>
        <div class="mobile-nav-divider"></div>
        <template v-if="userStore.isLoggedIn">
          <button v-if="!userStore.isAdmin" class="mobile-nav-item" @click="goMobile('/adopt')">我的申请</button>
          <button class="mobile-nav-item" @click="goMobile('/favorite')">我的收藏</button>
          <button class="mobile-nav-item" @click="goMobile('/message?tab=my')">我的评论</button>
          <button class="mobile-nav-item" @click="goMobile('/profile')">个人中心</button>
          <button v-if="userStore.isAdmin" class="mobile-nav-item" @click="goMobile('/admin/dashboard')">管理后台</button>
          <button class="mobile-nav-item" @click="mobileMenuOpen = false; showThemeSwitcher()">主题切换</button>
          <button class="mobile-nav-item" @click="mobileMenuOpen = false; toggleDark()">{{ isDark ? '浅色模式' : '深色模式' }}</button>
          <button class="mobile-nav-item danger" @click="mobileMenuOpen = false; handleLogout()">退出登录</button>
        </template>
        <template v-else>
          <button class="mobile-nav-item" @click="goMobile('/login')">登录</button>
          <button class="mobile-nav-item" @click="goMobile('/register')">注册</button>
        </template>
      </nav>
    </el-drawer>

    <!-- 页面主体 - 带路由切换动画 -->
    <el-main class="front-main">
      <router-view v-slot="{ Component }">
        <transition name="fade" mode="out-in">
          <component :is="Component" />
        </transition>
      </router-view>
    </el-main>

    <!-- 页脚 -->
    <el-footer class="front-footer">
      <div class="footer-content">
        <div class="footer-brand">Claw Pet</div>
        <p class="footer-text">用爱给毛孩子一个家 · 宠物领养平台</p>
        <p class="footer-links">
          <router-link to="/terms">用户协议</router-link>
          <span>·</span>
          <router-link to="/privacy">隐私政策</router-link>
        </p>
      </div>
    </el-footer>
  </el-container>
  <!-- 主题选择面板（右侧滑出） -->
  <ThemeSwitcher ref="themeSwitcherRef" mode="panel" />
</template>

<script setup>
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useUserStore } from '@/stores/user'
import { getShelter } from '@/api/shelter'
import { listCategories } from '@/api/pet'
import ThemeSwitcher from '@/components/ThemeSwitcher.vue'
import { toggleDarkMode, getSavedDarkMode } from '@/utils/dark'

// 主题切换弹窗引用
const themeSwitcherRef = ref(null)
const isDark = ref(document.documentElement.classList.contains('dark') || getSavedDarkMode())
function toggleDark() {
  isDark.value = toggleDarkMode()
}
/** 打开主题选择弹窗 */
function showThemeSwitcher() {
  themeSwitcherRef.value?.show()
}
import NotificationBell from '@/components/NotificationBell.vue'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const mobileMenuOpen = ref(false)
function goMobile(path) {
  mobileMenuOpen.value = false
  router.push(path)
}
// 收容所信息和分类列表（用于导航栏展示）
const shelter = ref(null)
const categories = ref([])

// 页面挂载时并行获取收容所信息与宠物分类
onMounted(async () => {
  try {
    const [shelterRes, catRes] = await Promise.all([
      getShelter(),
      listCategories()
    ])
    shelter.value = shelterRes.data
    // 只展示状态为 active 的活跃分类
    categories.value = (catRes.data || []).filter(c => c.status === 'active')
  } catch { /* ignore */ }
})

/** 退出登录：清除用户状态并跳转首页 */
function handleLogout() {
  userStore.logout()
  mobileMenuOpen.value = false
  router.push('/home')
}

/** 根据当前路由计算激活的菜单项 */
const activeMenu = computed(() => {
  const p = route.path
  if (p === '/home') return 'home'
  if (p === '/pet') return 'pet'
  if (p === '/guide' || p === '/tip' || p.startsWith('/tip/')) return 'learn'
  if (p === '/adoption-stories' || p.startsWith('/story')) return 'story'
  if (p === '/shelter' || p.startsWith('/shelter')) return 'shelter'
  return ''
})

/** 回到首页：只做路由跳转，避免整页刷新 */
function goHome() {
  mobileMenuOpen.value = false
  router.push('/home')
}
</script>

<style scoped>
.front-layout {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
}

.front-affix { width: 100%; }
.front-navbar {
  padding: 0 24px;
  background: var(--bg-card);
  background: color-mix(in srgb, var(--bg-card) 92%, transparent);
  backdrop-filter: saturate(180%) blur(20px);
  -webkit-backdrop-filter: saturate(180%) blur(20px);
  height: 52px;
  display: flex;
  align-items: center;
  border-bottom: 1px solid var(--border-light);
  gap: 2px;
  width: 100%;
}
.mobile-menu-btn {
  display: none;
  align-items: center;
  justify-content: center;
  width: 36px;
  height: 36px;
  margin-left: 6px;
  border: none;
  border-radius: 10px;
  background: transparent;
  color: var(--text-primary);
  cursor: pointer;
}
.mobile-menu-btn:hover { background: var(--bg-secondary); }
.mobile-nav { display: flex; flex-direction: column; gap: 4px; }
.mobile-nav-item {
  text-align: left;
  border: none;
  background: transparent;
  padding: 10px 12px;
  border-radius: 10px;
  font-size: 14px;
  color: var(--text-primary);
  cursor: pointer;
  font-family: inherit;
}
.mobile-nav-item:hover { background: var(--bg-secondary); }
.mobile-nav-item.sub { padding-left: 24px; color: var(--text-secondary); }
.mobile-nav-item.danger { color: var(--color-danger); }
.mobile-nav-group {
  margin: 10px 12px 2px;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-tertiary);
  letter-spacing: 0.05em;
}
.mobile-nav-divider { height: 1px; background: var(--border-light); margin: 10px 4px; }
.mobile-shelter {
  margin: 8px 12px;
  padding: 10px 12px;
  border-radius: 10px;
  background: var(--bg-secondary);
  font-size: 12px;
  color: var(--text-secondary);
  line-height: 1.7;
}
.nav-right {
  display: flex;
  align-items: center;
  margin-left: 12px;
  padding-left: 12px;
  border-left: 1px solid var(--border-light);
  height: 32px;
}
.nav-right:empty { display: none; }
.nav-title-clickable {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  cursor: pointer;
  padding: 0 20px;
  height: 52px;
  line-height: 52px;
  color: var(--text-primary);
  transition: color 0.2s;
}
.nav-title-clickable:hover {
  color: var(--brand-primary);
}

.logo-item {
  pointer-events: auto !important;
  cursor: pointer !important;
}

.logo-text {
  font-size: 18px;
  font-weight: 700;
  color: var(--text-primary);
  letter-spacing: -0.02em;
}

.flex-grow {
  flex-grow: 1;
}

.username-text {
  margin-left: 6px;
  font-size: 13px;
}

.role-tag {
  margin-left: 6px;
}

.shelter-dropdown {
  padding: 14px 16px;
  min-width: 260px;
  line-height: 2;
  font-size: 13px;
  color: var(--text-primary);
  cursor: default;
}

.sd-name {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary);
  margin-bottom: 6px;
  padding-bottom: 6px;
  border-bottom: 0.5px solid var(--border-light);
}

.sd-item {
  display: flex;
  align-items: center;
  gap: 6px;
  color: var(--text-secondary);
  font-size: 13px;
}

.front-main {
  flex: 1;
  padding: 0;
  background: linear-gradient(135deg, var(--bg-page) 0%, var(--brand-primary-light) 50%, var(--bg-page) 100%);
  background-attachment: fixed;
}

.front-footer {
  background: var(--bg-card);
  background: color-mix(in srgb, var(--bg-card) 72%, transparent);
  backdrop-filter: saturate(180%) blur(16px);
  -webkit-backdrop-filter: saturate(180%) blur(16px);
  border-top: 1px solid var(--border-light);
  color: var(--text-secondary);
  text-align: center;
  padding: 18px 16px;
  height: auto !important;
  flex-shrink: 0;
  position: relative;
  z-index: 5;
}

.footer-content {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
}

.footer-brand {
  font-size: 14px;
  font-weight: 700;
  color: var(--brand-primary);
  letter-spacing: 0.05em;
}

.footer-links { font-size: 12px; color: var(--text-tertiary); margin: 6px 0 0; display: flex; gap: 8px; justify-content: center; }
.footer-links a { color: var(--text-secondary); text-decoration: none; }
.footer-links a:hover { color: var(--brand-primary); }
.footer-text {
  margin: 0;
  font-size: 12px;
  color: var(--text-secondary);
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.2s ease;
}
.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}

@media (max-width: 768px) {
  .front-navbar { padding: 0 10px; }
  .desktop-only { display: none !important; }
  .mobile-menu-btn { display: flex; }
  .logo-text { font-size: 16px; }
  .username-text, .role-tag { display: none; }
  .nav-right { margin-left: 4px; padding-left: 4px; border-left: none; }
  .front-navbar :deep(.el-menu-item),
  .front-navbar :deep(.el-sub-menu__title) {
    min-width: 0 !important;
    padding: 0 10px !important;
    margin: 0 !important;
  }
  .front-navbar :deep(.logo-item) { padding: 0 4px !important; }
}
</style>
