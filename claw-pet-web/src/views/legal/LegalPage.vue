<template>
  <div class="legal-page page-container">
    <div class="legal-card">
      <h1>{{ isPrivacy ? '隐私政策' : '用户协议' }}</h1>
      <p class="legal-updated">更新日期：2026-12-30 生效日期：2026-12-30</p>
      <template v-if="isPrivacy">
        <p>Claw Pet 宠物领养平台（以下简称“本平台”）重视您的个人信息保护。本政策说明我们在您使用领养服务时如何收集、使用、存储和保护您的信息。</p>
        <h2>一、我们收集的信息</h2>
        <p>1. 账号信息：用户名、昵称、头像、手机号；2. 实名与领养信息：真实姓名、身份证号、居住地址、养宠经验与住房条件；3. 领养过程信息：领养申请、电子协议签署记录（含签署时间与 IP/UA 摘要）、回访记录与照片；4. 日志信息：登录日志、操作审计日志与请求 ID。</p>
        <h2>二、信息的使用目的</h2>
        <p>上述信息仅用于账号登录、领养资格审核、电子协议存档、领养后回访、安全审计与纠纷处理。我们不会将您的个人信息用于与领养服务无关的用途，也不会向无关第三方出售。</p>
        <h2>三、最小必要与脱敏</h2>
        <p>登录响应不返回手机号、身份证号、住址等敏感信息；管理端列表与数据导出默认脱敏展示，管理员查看完整实名信息会记录审计日志。请仅提供领养审核所必需的信息。</p>
        <h2>四、存储与安全</h2>
        <p>我们采取访问控制、HTTPS 传输、权限校验、日志审计、定期备份与恢复演练等措施保护数据安全。备份数据按运营需要保留并限制访问。</p>
        <h2>五、您的权利</h2>
        <p>您可以在个人中心查询、更正个人资料，或联系收容所管理员申请更正、删除相关信息；注销账号前请确认已完成领养协议与回访义务。法律法规要求留存的协议、审计与交易记录将在法定期限内保存。</p>
        <h2>六、未成年人保护</h2>
        <p>本平台领养服务面向具有完全民事行为能力的成年人；未成年人请在监护人陪同下阅读本政策，不单独提交实名或领养申请。</p>
        <h2>七、联系我们</h2>
        <p>如对本政策有疑问，请通过平台“收容所”页面公布的联系电话或邮箱与我们联系。</p>
      </template>
      <template v-else>
        <p>欢迎使用 Claw Pet 宠物领养平台（以下简称“本平台”）。注册或使用本平台服务前，请您认真阅读并同意本协议。</p>
        <h2>一、服务内容</h2>
        <p>本平台为收容所与领养人提供宠物信息展示、领养申请、在线签署领养协议、领养后回访与信息管理服务。领养不收取任何费用。</p>
        <h2>二、账号与使用规范</h2>
        <p>您应妥善保管账号与密码，不得将账号出借他人；不得发布虚假信息、骚扰他人、上传违法或侵权内容；不得利用技术手段攻击、爬取或干扰平台正常运行。</p>
        <h2>三、领养申请与审核</h2>
        <p>领养人应如实填写联系方式、居住条件与养宠经验，并同意收容所进行必要的资格审核。审核通过后，领养人需在线签署《领养协议》并按 7/30/90 天回访计划配合回访。</p>
        <h2>四、违约处理</h2>
        <p>领养人存在虐待、遗弃、擅自转送、提供虚假信息或长期拒绝回访等行为的，收容所有权要求整改、收回宠物、将其列入黑名单，并依法追究责任。</p>
        <h2>五、知识产权与内容</h2>
        <p>平台界面、文字、插画与代码等知识产权归平台或相应权利人所有；用户发布的领养故事等内容应保证真实合法，并授权平台在展示场景中使用。</p>
        <h2>六、协议变更与终止</h2>
        <p>本平台可根据运营需要更新本协议并在页面公示；您继续使用即视为接受更新后的协议。如不同意，可停止使用并申请注销账号。</p>
        <h2>七、其他</h2>
        <p>本协议适用中华人民共和国法律。因本协议产生的争议，双方应友好协商；协商不成的，提交收容所所在地有管辖权的人民法院处理。</p>
      </template>
      <p class="legal-back"><router-link to="/home">返回首页</router-link></p>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute } from 'vue-router'
const route = useRoute()
const isPrivacy = computed(() => route.path === '/privacy')
</script>

<style scoped>
.legal-page { padding: 24px 20px 60px; max-width: 900px; margin: 0 auto; }
.legal-card { background: var(--bg-card); border: 1px solid var(--border-light); border-radius: 20px; padding: 32px 36px; line-height: 1.8; color: var(--text-primary); }
.legal-card h1 { margin: 0 0 6px; font-size: 24px; }
.legal-card h2 { font-size: 16px; margin: 20px 0 6px; color: var(--brand-primary); }
.legal-card p { font-size: 14px; color: var(--text-secondary); margin: 0 0 8px; }
.legal-updated { font-size: 12px !important; color: var(--text-tertiary) !important; }
.legal-back { margin-top: 24px; }
.legal-back a { color: var(--brand-primary); text-decoration: none; }
</style>
