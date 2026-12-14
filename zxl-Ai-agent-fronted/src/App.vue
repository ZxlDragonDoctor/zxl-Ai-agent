<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { locale, t, toggleLocale } from './i18n'
import AuthGate from './components/AuthGate.vue'
const router = useRouter()
const currentYear = ref(new Date().getFullYear())
const navItems = [
  { path: '/', label: ['工作台', 'Studio'], icon: '◒' },
  { path: '/multi-agent', labelKey: 'nav.agentHub', icon: '♧' },
  { path: '/chat-room', labelKey: 'nav.chatRoom', icon: '◌' },
  { path: '/knowledge', label: ['知识库', 'Library'], icon: '▤' },
  { path: '/learning', labelKey: 'nav.learningGraph', icon: '✧' },
]
onMounted(() => {
  const saved = localStorage.getItem('zxl_agent_route')
  if (saved && saved !== '/' && router.currentRoute.value.path === '/') router.push(saved)
})
</script>
<template>
  <div class="app-shell plush-studio">
    <a class="skip-link" href="#main-content">{{ locale === 'zh-CN' ? '跳到主要内容' : 'Skip to content' }}</a>
    <header class="studio-header">
      <router-link to="/" class="nav-brand" :aria-label="locale === 'zh-CN' ? 'Zxl AI 工作台首页' : 'Zxl AI studio home'">
        <span class="brand-plush"><img src="/brand/stellar-plush.png" alt="" width="64" height="64" /></span>
        <span class="brand-wordmark"><strong>Zxl AI<span class="brand-stitch">✳</span></strong><small>{{ locale === 'zh-CN' ? '智能体工作室' : 'AGENT STUDIO' }}</small></span>
      </router-link>
      <nav class="nav-links" :aria-label="locale === 'zh-CN' ? '主导航' : 'Main navigation'">
        <router-link v-for="item in navItems" :key="item.path" :to="item.path" class="nav-link" active-class="nav-link--active">
          <span class="nav-glyph" aria-hidden="true">{{ item.icon }}</span>{{ item.labelKey ? t(item.labelKey) : item.label?.[locale === 'zh-CN' ? 0 : 1] }}
        </router-link>
      </nav>
      <button class="language-toggle" type="button" :aria-label="locale === 'zh-CN' ? t('nav.switchToEnglish') : t('nav.switchToChinese')" @click="toggleLocale"><span aria-hidden="true">◎</span>{{ locale === 'zh-CN' ? 'EN' : '中文' }}</button>
    </header>
    <main id="main-content" class="main" tabindex="-1">
      <AuthGate v-slot="{ generation }">
        <router-view v-slot="{ Component }"><transition name="page" mode="out-in"><component :is="Component" :key="generation" /></transition></router-view>
      </AuthGate>
    </main>
    <footer class="footer"><span class="footer-mark" aria-hidden="true">✳</span><span>© {{ currentYear }} Zxl AI</span><span class="footer-tagline">{{ locale === 'zh-CN' ? '让想法有伙伴，让知识有回响。' : 'A companion for ideas. A home for knowledge.' }}</span><router-link to="/learning">{{ locale === 'zh-CN' ? '在这里，慢慢学会 Agent ↗' : 'Make room to learn Agent development ↗' }}</router-link></footer>
  </div>
</template>
<style scoped>
.app-shell{min-height:100vh;display:flex;flex-direction:column;position:relative}
.studio-header{position:sticky;top:14px;z-index:100;display:flex;align-items:center;gap:28px;min-height:86px;margin:18px auto 0;padding:10px 18px 10px 12px;width:calc(100% - 48px);max-width:1512px;border:1px solid #e5dccf;border-radius:25px;background:#fffdf8f5;box-shadow:0 5px 0 #e9e0d34d,0 8px 30px #65524208;backdrop-filter:blur(14px)}
.nav-brand{display:flex;align-items:center;gap:8px;flex-shrink:0}.brand-plush{display:grid;place-items:center;width:62px;height:62px;border-radius:19px;background:#f0e7d8;box-shadow:inset 0 2px 6px #b9a38a19;overflow:hidden}.brand-plush img{width:58px;height:65px;object-fit:contain;margin-top:7px;filter:drop-shadow(0 2px 1px #806c4330)}
.brand-wordmark{display:grid;gap:0}.brand-wordmark strong{font-family:var(--font-display);font-size:24px;line-height:1.3;letter-spacing:-.8px}.brand-wordmark small{font-size:10px;letter-spacing:1.7px;color:var(--color-text-secondary)}.brand-stitch{font-size:15px;margin-left:5px;color:var(--color-primary)}
.nav-links{display:flex;align-items:center;justify-content:center;gap:4px;margin:auto;flex-wrap:wrap}.nav-link{display:flex;align-items:center;gap:8px;padding:11px 17px;border:1px solid transparent;border-radius:15px;color:var(--color-text-secondary);font-size:13px;font-weight:600;white-space:nowrap;transition:background .18s,color .18s}.nav-glyph{font-size:18px;font-weight:400;line-height:1}.nav-link:hover{background:#f4eee3;color:var(--color-text)}.nav-link--active{background:#e5eee6;border-color:#d0ded2;color:#356052;box-shadow:inset 0 1px 2px #fff9,0 2px 0 #d7e2d5}
.language-toggle{display:flex;align-items:center;gap:8px;justify-content:center;min-width:64px;height:40px;padding:8px;border:1px dashed #cfbfae;border-radius:13px;font-size:12px;color:var(--color-text);background:#faf5ec}.language-toggle:hover{background:#eee4d5}.language-toggle span{color:var(--color-primary);font-size:17px}
.main{flex:1;position:relative;width:100%;max-width:1512px;margin:0 auto;padding:26px 32px 48px;outline:none}.footer{display:flex;align-items:center;gap:12px;max-width:1448px;width:calc(100% - 64px);margin:0 auto;padding:22px 0 28px;border-top:1px dashed #d5c7b7;color:var(--color-text-secondary);font-size:11px}.footer-mark{font-size:22px;color:#9bad91}.footer a{margin-left:auto;color:var(--color-primary)}.footer-tagline{padding-left:12px;border-left:1px solid var(--color-border)}
.skip-link{position:fixed;top:-100px;left:24px;z-index:200;background:var(--color-text);color:white;border-radius:12px;padding:10px 18px}.skip-link:focus{top:10px}
.page-enter-active,.page-leave-active{transition:opacity .18s ease,transform .18s ease}.page-enter-from,.page-leave-to{opacity:0;transform:translateY(6px)}
@media(max-width:1100px){.studio-header{gap:12px}.nav-link{padding:10px 11px;gap:6px}.nav-glyph{display:none}.brand-wordmark strong{font-size:22px}.main{padding-inline:24px}}
@media(max-width:760px){.studio-header{top:0;margin-top:10px;width:calc(100% - 24px);flex-wrap:wrap;gap:8px;padding:8px 12px;border-radius:20px}.brand-plush{width:44px;height:44px;border-radius:14px}.brand-plush img{width:44px;height:48px}.brand-wordmark strong{font-size:20px}.brand-wordmark small{font-size:9px}.language-toggle{margin-left:auto}.nav-links{order:3;flex-wrap:nowrap;width:100%;justify-content:flex-start;overflow-x:auto;padding:5px 0;gap:3px}.nav-link{flex-shrink:0;padding:8px 12px;font-size:12px}.main{padding:20px 16px 32px}.footer{width:calc(100% - 32px);flex-wrap:wrap;gap:8px}.footer a{margin-left:0;width:100%}.footer-tagline{border:0;padding:0}}
@media(prefers-reduced-motion:reduce){.page-enter-active,.page-leave-active{transition:none}}
</style>
