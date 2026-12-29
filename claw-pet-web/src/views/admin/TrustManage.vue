<template>
  <div class="trust-page">
    <el-tabs v-model="activeTab" @tab-change="onTabChange">
      <!-- 运营看板 -->
      <el-tab-pane label="运营看板" name="overview">
        <div class="overview-grid">
          <div v-for="card in overviewCards" :key="card.label" class="overview-card">
            <div class="ov-label">{{ card.label }}</div>
            <div class="ov-value">{{ card.value }}</div>
            <div v-if="card.sub" class="ov-sub">{{ card.sub }}</div>
          </div>
        </div>
        <div class="toolbar">
          <el-button type="primary" :loading="reminding" @click="handleRunReminders">执行回访提醒任务</el-button>
          <el-button @click="loadOverview">刷新看板</el-button>
          <el-button @click="loadAll">刷新全部数据</el-button>
        </div>
      </el-tab-pane>

      <!-- 实名审核 -->
      <el-tab-pane label="实名审核" name="realname">
        <div class="toolbar">
          <el-select v-model="realNameStatus" placeholder="全部状态" clearable style="width: 150px" @change="loadRealName(1)">
            <el-option label="待审核" value="pending" />
            <el-option label="已认证" value="verified" />
            <el-option label="已拒绝" value="rejected" />
          </el-select>
          <el-button @click="loadRealName(1)">刷新</el-button>
        </div>
        <el-table :data="realNameList" v-loading="realNameLoading" stripe>
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column prop="username" label="用户名" />
          <el-table-column prop="nickname" label="昵称" />
          <el-table-column prop="phone" label="手机号（脱敏）" />
          <el-table-column prop="realName" label="姓名（脱敏）" />
          <el-table-column prop="idCard" label="身份证（脱敏）" width="190" />
          <el-table-column prop="authStatus" label="状态" width="100">
            <template #default="{ row }">
              <el-tag :type="authTag(row.authStatus)">{{ authLabel(row.authStatus) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="updatedAt" label="更新时间" width="170">
            <template #default="{ row }">{{ fmt(row.updatedAt) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="220" fixed="right">
            <template #default="{ row }">
              <el-button size="small" @click="openRealNameDetail(row.id)">查看</el-button>
              <el-button v-if="row.authStatus === 'pending'" size="small" type="success" @click="openReview(row, 'verified')">通过</el-button>
              <el-button v-if="row.authStatus === 'pending'" size="small" type="danger" @click="openReview(row, 'rejected')">拒绝</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination v-if="realNameTotal > 10" class="pager" layout="prev, pager, next" :total="realNameTotal" :page-size="10" :current-page="realNamePage" @current-change="loadRealName" />
      </el-tab-pane>

      <!-- 回访计划 -->
      <el-tab-pane label="回访计划" name="followups">
        <div class="toolbar">
          <el-select v-model="planStatus" placeholder="全部状态" clearable style="width: 150px" @change="loadPlans(1)">
            <el-option label="待回访" value="pending" />
            <el-option label="已完成" value="done" />
            <el-option label="已逾期" value="overdue" />
          </el-select>
          <el-button @click="loadPlans(1)">刷新</el-button>
          <el-button type="warning" :loading="reminding" @click="handleRunReminders">执行提醒任务</el-button>
        </div>
        <el-table :data="planList" v-loading="planLoading" stripe>
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column prop="petName" label="宠物" />
          <el-table-column prop="userName" label="领养人" />
          <el-table-column prop="phone" label="手机号（脱敏）" />
          <el-table-column prop="dueDate" label="应回访日期" width="120" />
          <el-table-column prop="status" label="状态" width="100">
            <template #default="{ row }">
              <el-tag :type="planTag(row.status)">{{ planLabel(row.status) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="completedAt" label="完成时间" width="170">
            <template #default="{ row }">{{ fmt(row.completedAt) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="120" fixed="right">
            <template #default="{ row }">
              <el-button v-if="row.status !== 'done'" size="small" type="primary" @click="openComplete(row)">填写回访</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination v-if="planTotal > 10" class="pager" layout="prev, pager, next" :total="planTotal" :page-size="10" :current-page="planPage" @current-change="loadPlans" />
      </el-tab-pane>

      <!-- 探访预约 -->
      <el-tab-pane label="探访预约" name="visits">
        <div class="toolbar">
          <el-select v-model="visitStatus" placeholder="全部状态" clearable style="width: 150px" @change="loadVisits(1)">
            <el-option label="待确认" value="pending" />
            <el-option label="已通过" value="approved" />
            <el-option label="已拒绝" value="rejected" />
            <el-option label="已到访" value="completed" />
            <el-option label="已取消" value="cancelled" />
          </el-select>
          <el-button @click="loadVisits(1)">刷新</el-button>
        </div>
        <el-table :data="visitList" v-loading="visitLoading" stripe>
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column prop="visitorName" label="到访人" />
          <el-table-column prop="phone" label="手机号" width="130" />
          <el-table-column prop="petName" label="意向宠物" />
          <el-table-column prop="visitDate" label="日期" width="110" />
          <el-table-column prop="timeSlot" label="时段" width="120" />
          <el-table-column prop="note" label="备注" show-overflow-tooltip />
          <el-table-column prop="status" label="状态" width="100">
            <template #default="{ row }">
              <el-tag :type="visitTag(row.status)">{{ visitLabel(row.status) }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="操作" width="200" fixed="right">
            <template #default="{ row }">
              <el-button v-if="row.status === 'pending'" size="small" type="success" @click="openVisitReview(row, 'approved')">通过</el-button>
              <el-button v-if="row.status === 'pending'" size="small" type="danger" @click="openVisitReview(row, 'rejected')">拒绝</el-button>
              <el-button v-if="row.status === 'approved'" size="small" type="primary" @click="openVisitReview(row, 'completed')">登记到访</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination v-if="visitTotal > 10" class="pager" layout="prev, pager, next" :total="visitTotal" :page-size="10" :current-page="visitPage" @current-change="loadVisits" />
      </el-tab-pane>

      <!-- 审计日志 -->
      <el-tab-pane label="审计日志" name="audit">
        <el-radio-group v-model="logView" class="log-switch" @change="onLogViewChange">
          <el-radio-button label="audit">操作审计</el-radio-button>
          <el-radio-button label="login">登录日志</el-radio-button>
        </el-radio-group>
        <template v-if="logView === 'audit'">
          <div class="toolbar">
            <el-input v-model="auditAction" placeholder="动作（如 SIGN_AGREEMENT）" clearable style="width: 240px" @keyup.enter="loadAudit(1)" />
            <el-button @click="loadAudit(1)">查询</el-button>
          </div>
          <el-table :data="auditList" v-loading="auditLoading" stripe>
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column prop="actorId" label="操作人" width="80" />
            <el-table-column prop="actorRole" label="角色" width="80" />
            <el-table-column prop="action" label="动作" width="190" />
            <el-table-column prop="resourceType" label="资源" width="160" />
            <el-table-column prop="resourceId" label="资源ID" width="90" />
            <el-table-column prop="ip" label="IP" width="130" />
            <el-table-column prop="requestId" label="请求ID" show-overflow-tooltip />
            <el-table-column prop="createdAt" label="时间" width="170">
              <template #default="{ row }">{{ fmt(row.createdAt) }}</template>
            </el-table-column>
          </el-table>
          <el-pagination v-if="auditTotal > 10" class="pager" layout="prev, pager, next" :total="auditTotal" :page-size="10" :current-page="auditPage" @current-change="loadAudit" />
        </template>
        <template v-else>
          <div class="toolbar">
            <el-select v-model="loginSuccess" placeholder="全部结果" clearable style="width: 150px" @change="loadLogin(1)">
              <el-option label="成功" :value="true" />
              <el-option label="失败" :value="false" />
            </el-select>
            <el-button @click="loadLogin(1)">刷新</el-button>
          </div>
          <el-table :data="loginList" v-loading="loginLoading" stripe>
            <el-table-column prop="id" label="ID" width="70" />
            <el-table-column prop="userId" label="用户ID" width="80" />
            <el-table-column prop="username" label="用户名/手机号" />
            <el-table-column prop="ip" label="IP" width="130" />
            <el-table-column prop="success" label="结果" width="80">
              <template #default="{ row }">
                <el-tag :type="row.success ? 'success' : 'danger'">{{ row.success ? '成功' : '失败' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="reason" label="原因" show-overflow-tooltip />
            <el-table-column prop="createdAt" label="时间" width="170">
              <template #default="{ row }">{{ fmt(row.createdAt) }}</template>
            </el-table-column>
          </el-table>
          <el-pagination v-if="loginTotal > 10" class="pager" layout="prev, pager, next" :total="loginTotal" :page-size="10" :current-page="loginPage" @current-change="loadLogin" />
        </template>
      </el-tab-pane>

      <!-- 黑名单 -->
      <el-tab-pane label="黑名单" name="blacklist">
        <div class="toolbar">
          <el-button type="danger" @click="blacklistDialog = true">加入黑名单</el-button>
          <el-button @click="loadBlacklist(1)">刷新</el-button>
        </div>
        <el-table :data="blacklistList" v-loading="blacklistLoading" stripe>
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column prop="userId" label="用户ID" width="90" />
          <el-table-column prop="username" label="用户名" />
          <el-table-column prop="nickname" label="昵称" />
          <el-table-column prop="phone" label="手机号（脱敏）" />
          <el-table-column prop="reason" label="原因" show-overflow-tooltip />
          <el-table-column prop="expiresAt" label="到期时间" width="170">
            <template #default="{ row }">{{ row.expiresAt ? fmt(row.expiresAt) : '永久' }}</template>
          </el-table-column>
          <el-table-column prop="createdAt" label="创建时间" width="170">
            <template #default="{ row }">{{ fmt(row.createdAt) }}</template>
          </el-table-column>
          <el-table-column label="操作" width="100" fixed="right">
            <template #default="{ row }">
              <el-button size="small" type="danger" @click="handleRemoveBlacklist(row.id)">移除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination v-if="blacklistTotal > 10" class="pager" layout="prev, pager, next" :total="blacklistTotal" :page-size="10" :current-page="blacklistPage" @current-change="loadBlacklist" />
      </el-tab-pane>

      <!-- 通知与导出 -->
      <el-tab-pane label="通知与导出" name="ops">
        <div class="toolbar">
          <el-select v-model="outboxStatus" placeholder="全部状态" clearable style="width: 150px" @change="loadOutbox(1)">
            <el-option label="待发送" value="pending" />
            <el-option label="已发送" value="sent" />
            <el-option label="失败" value="failed" />
          </el-select>
          <el-button @click="loadOutbox(1)">刷新</el-button>
        </div>
        <el-table :data="outboxList" v-loading="outboxLoading" stripe>
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column prop="channel" label="渠道" width="80" />
          <el-table-column prop="recipient" label="接收方" />
          <el-table-column prop="title" label="标题" />
          <el-table-column prop="status" label="状态" width="90">
            <template #default="{ row }">
              <el-tag :type="row.status === 'sent' ? 'success' : row.status === 'failed' ? 'danger' : 'warning'">{{ row.status }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="retryCount" label="重试次数" width="90" />
          <el-table-column prop="error" label="错误" show-overflow-tooltip />
          <el-table-column label="操作" width="100" fixed="right">
            <template #default="{ row }">
              <el-button v-if="row.status === 'failed'" size="small" @click="handleRetryOutbox(row.id)">重试</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-pagination v-if="outboxTotal > 10" class="pager" layout="prev, pager, next" :total="outboxTotal" :page-size="10" :current-page="outboxPage" @current-change="loadOutbox" />

        <h3 class="sub-title">数据导出（CSV，含脱敏）</h3>
        <div class="export-grid">
          <el-button v-for="item in exportTypes" :key="item.type" @click="handleExport(item.type)">
            {{ item.label }}
          </el-button>
        </div>
      </el-tab-pane>

      <!-- 协议模板 -->
      <el-tab-pane label="协议模板" name="templates">
        <div class="toolbar">
          <el-button type="primary" @click="templateDialog = true">新增模板版本</el-button>
          <el-button @click="loadTemplates">刷新</el-button>
        </div>
        <el-table :data="templateList" v-loading="templateLoading" stripe>
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column prop="version" label="版本" width="100" />
          <el-table-column prop="title" label="标题" />
          <el-table-column prop="active" label="当前生效" width="100">
            <template #default="{ row }">
              <el-tag :type="row.active === 1 ? 'success' : 'info'">{{ row.active === 1 ? '是' : '否' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="effectiveAt" label="生效时间" width="170">
            <template #default="{ row }">{{ fmt(row.effectiveAt) }}</template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
      <!-- 数据导入 -->
      <el-tab-pane label="数据导入" name="import">
        <div class="import-grid">
          <div class="import-card">
            <h3>宠物档案 CSV 导入</h3>
            <p class="import-hint">列：name,category,breed,age,gender,weight,healthStatus,vaccineStatus,description,image（支持中文表头；分类需已存在；单次 ≤500 行 / 2MB）。</p>
            <div class="toolbar">
              <el-button @click="handleTemplate('pets')">下载宠物模板</el-button>
              <input type="file" accept=".csv,text/csv" @change="e => onImportFile(e, 'pets')" />
              <el-button type="primary" :loading="importing === 'pets'" :disabled="!importFiles.pets" @click="handleImport('pets')">开始导入宠物</el-button>
            </div>
            <div v-if="importFiles.pets" class="import-file">已选择：{{ importFiles.pets.name }}</div>
          </div>
          <div class="import-card">
            <h3>历史领养记录 CSV 导入</h3>
            <p class="import-hint">列：username,petName,adoptTime,followupStatus（用户与宠物需已存在；同名宠物需先改名；导入后宠物状态更新为已领养）。</p>
            <div class="toolbar">
              <el-button @click="handleTemplate('records')">下载记录模板</el-button>
              <input type="file" accept=".csv,text/csv" @change="e => onImportFile(e, 'records')" />
              <el-button type="primary" :loading="importing === 'records'" :disabled="!importFiles.records" @click="handleImport('records')">开始导入记录</el-button>
            </div>
            <div v-if="importFiles.records" class="import-file">已选择：{{ importFiles.records.name }}</div>
          </div>
        </div>
        <div v-if="importResult" class="import-result">
          <h4>最近一次导入结果</h4>
          <p>共 {{ importResult.total }} 行，成功 {{ importResult.success }} 行，失败 {{ importResult.failed }} 行。</p>
          <ul v-if="importResult.errors?.length">
            <li v-for="(err, i) in importResult.errors" :key="i">{{ err }}</li>
          </ul>
        </div>
      </el-tab-pane>
    </el-tabs>

    <!-- 实名详情 -->
    <el-dialog v-model="detailDialog" title="实名认证详情（查看将记录审计日志）" width="min(560px, calc(100vw - 24px))">
      <el-descriptions :column="1" border v-if="detailUser">
        <el-descriptions-item label="用户名">{{ detailUser.username }}</el-descriptions-item>
        <el-descriptions-item label="真实姓名">{{ detailUser.realName }}</el-descriptions-item>
        <el-descriptions-item label="身份证号">{{ detailUser.idCard }}</el-descriptions-item>
        <el-descriptions-item label="手机号">{{ detailUser.phone }}</el-descriptions-item>
        <el-descriptions-item label="居住地址">{{ detailUser.address }}</el-descriptions-item>
        <el-descriptions-item label="状态">{{ authLabel(detailUser.authStatus) }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>

    <!-- 实名审核 -->
    <el-dialog v-model="reviewDialog" :title="reviewForm.status === 'verified' ? '通过实名认证' : '拒绝实名认证'" width="min(480px, calc(100vw - 24px))">
      <el-input v-model="reviewForm.remark" type="textarea" :rows="3" placeholder="备注/拒绝原因（拒绝时建议填写）" maxlength="200" />
      <template #footer>
        <el-button @click="reviewDialog = false">取消</el-button>
        <el-button type="primary" :loading="reviewing" @click="submitReview">确认</el-button>
      </template>
    </el-dialog>

    <!-- 完成回访 -->
    <el-dialog v-model="completeDialog" title="填写回访记录" width="min(520px, calc(100vw - 24px))">
      <p class="dialog-hint" v-if="completeTarget">{{ completeTarget.petName }} · {{ completeTarget.userName }} · 应回访日期 {{ completeTarget.dueDate }}</p>
      <el-input v-model="completeForm.content" type="textarea" :rows="4" placeholder="回访内容（宠物状态、健康、适应情况等）" maxlength="1000" />
      <el-input v-model="completeForm.images" placeholder="回访图片 URL（可选，多个用逗号分隔）" style="margin-top: 10px" />
      <template #footer>
        <el-button @click="completeDialog = false">取消</el-button>
        <el-button type="primary" :loading="completing" :disabled="!completeForm.content.trim()" @click="submitComplete">提交回访</el-button>
      </template>
    </el-dialog>

    <!-- 加入黑名单 -->
    <el-dialog v-model="blacklistDialog" title="加入黑名单" width="min(480px, calc(100vw - 24px))">
      <el-form label-width="90px">
        <el-form-item label="用户ID"><el-input v-model="blacklistForm.userId" placeholder="用户 ID" /></el-form-item>
        <el-form-item label="原因"><el-input v-model="blacklistForm.reason" type="textarea" :rows="2" placeholder="违约/失信原因" /></el-form-item>
        <el-form-item label="证据备注"><el-input v-model="blacklistForm.evidence" placeholder="可选" /></el-form-item>
        <el-form-item label="到期日期"><el-input v-model="blacklistForm.expiresAt" placeholder="yyyy-MM-dd，留空表示永久" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="blacklistDialog = false">取消</el-button>
        <el-button type="danger" :loading="blacklisting" @click="submitBlacklist">确认加入</el-button>
      </template>
    </el-dialog>

    <!-- 探访预约审核 -->
    <el-dialog v-model="visitReviewDialog" :title="visitReviewTitle" width="min(460px, calc(100vw - 24px))">
      <p class="dialog-hint" v-if="visitReviewTarget">{{ visitReviewTarget.visitorName }} · {{ visitReviewTarget.visitDate }} {{ visitReviewTarget.timeSlot }}</p>
      <el-input v-model="visitReviewForm.remark" type="textarea" :rows="3" placeholder="备注/拒绝原因（拒绝时必填）" maxlength="500" />
      <template #footer>
        <el-button @click="visitReviewDialog = false">取消</el-button>
        <el-button type="primary" :loading="visitReviewing" @click="submitVisitReview">确认</el-button>
      </template>
    </el-dialog>

    <!-- 新增协议模板 -->
    <el-dialog v-model="templateDialog" title="新增协议模板版本" width="min(720px, calc(100vw - 24px))">
      <el-form label-width="80px">
        <el-form-item label="版本号"><el-input v-model="templateForm.version" placeholder="如 v2" /></el-form-item>
        <el-form-item label="标题"><el-input v-model="templateForm.title" placeholder="协议标题" /></el-form-item>
        <el-form-item label="正文"><el-input v-model="templateForm.content" type="textarea" :rows="10" placeholder="协议正文（换行分段）" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="templateDialog = false">取消</el-button>
        <el-button type="primary" :loading="templateSaving" @click="submitTemplate">创建并设为生效</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ref, computed, onMounted, reactive } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { downloadImportTemplate, importPetsCsv, importRecordsCsv } from '@/api/import'
import { getAdminVisitAppointments, reviewVisitAppointment } from '@/api/visit'
import {
  getTrustOverview, getRealNameRequests, getRealNameDetail, reviewRealName,
  getFollowupPlans, completeFollowupPlan, runFollowupReminders,
  getAuditLogs, getLoginLogs, getBlacklist, addBlacklist, removeBlacklist,
  getOutbox, retryOutbox, exportData, getAgreementTemplates, createAgreementTemplate
} from '@/api/trust'

const activeTab = ref('overview')
const importing = ref('')
const importFiles = reactive({ pets: null, records: null })
const importResult = ref(null)

function onImportFile(e, type) {
  importFiles[type] = e.target.files?.[0] || null
}
async function handleTemplate(type) {
  const res = await downloadImportTemplate(type)
  const blob = new Blob([res.data], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `${type}-template.csv`
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(url)
}
async function handleImport(type) {
  const file = importFiles[type]
  if (!file) { ElMessage.warning('请先选择 CSV 文件'); return }
  importing.value = type
  try {
    const res = type === 'pets' ? await importPetsCsv(file) : await importRecordsCsv(file)
    importResult.value = res.data || null
    ElMessage.success(`导入完成：成功 ${res.data?.success ?? 0} 行，失败 ${res.data?.failed ?? 0} 行`)
    if (type === 'pets') loadOverview()
  } finally { importing.value = '' }
}
const overview = ref({})
const reminding = ref(false)

const overviewCards = computed(() => [
  { label: '待领养宠物', value: overview.value.petAvailable ?? 0, sub: `宠物总数 ${overview.value.petTotal ?? 0}` },
  { label: '已领养宠物', value: overview.value.petAdopted ?? 0, sub: `领养率 ${overview.value.adoptionRate ?? 0}%` },
  { label: '领养申请', value: overview.value.applicationTotal ?? 0, sub: `通过率 ${overview.value.approvalRate ?? 0}%` },
  { label: '协议签署', value: overview.value.agreementSigned ?? 0, sub: `签署率 ${overview.value.agreementRate ?? 0}%` },
  { label: '回访完成率', value: `${overview.value.followupCompletionRate ?? 0}%`, sub: `完成 ${overview.value.followupDone ?? 0} / 逾期 ${overview.value.followupOverdue ?? 0}` },
  { label: '平均滞留天数', value: overview.value.avgStayDays ?? 0, sub: '宠物创建到领养交接' },
  { label: '待审实名', value: overview.value.pendingRealName ?? 0, sub: '需人工审核' },
  { label: '黑名单生效', value: overview.value.blacklistActive ?? 0, sub: '当前禁止申请' },
  { label: '今日审计', value: overview.value.auditToday ?? 0, sub: `今日登录失败 ${overview.value.loginFailuresToday ?? 0}` },
  { label: 'Outbox', value: overview.value.outboxPending ?? 0, sub: `失败 ${overview.value.outboxFailed ?? 0}` }
])

function fmt(t) { return t ? String(t).replace('T', ' ').substring(0, 19) : '-' }
function authLabel(s) { return { unauth: '未认证', pending: '待审核', verified: '已认证', rejected: '已拒绝' }[s] || s }
function authTag(s) { return { pending: 'warning', verified: 'success', rejected: 'danger' }[s] || 'info' }
function planLabel(s) { return { pending: '待回访', done: '已完成', overdue: '已逾期' }[s] || s }
function planTag(s) { return { pending: 'warning', done: 'success', overdue: 'danger' }[s] || 'info' }
function visitLabel(s) { return { pending: '待确认', approved: '已通过', rejected: '已拒绝', completed: '已到访', cancelled: '已取消' }[s] || s }
function visitTag(s) { return { pending: 'warning', approved: 'success', rejected: 'danger', completed: 'primary', cancelled: 'info' }[s] || 'info' }

async function loadOverview() {
  try { overview.value = (await getTrustOverview()).data || {} } catch {}
}

const realNameStatus = ref('')
const realNameList = ref([])
const realNameTotal = ref(0)
const realNamePage = ref(1)
const realNameLoading = ref(false)
async function loadRealName(page = 1) {
  realNamePage.value = page
  realNameLoading.value = true
  try {
    const res = await getRealNameRequests({ page, size: 10, status: realNameStatus.value || undefined })
    realNameList.value = res.data?.records || []
    realNameTotal.value = res.data?.total || 0
  } finally { realNameLoading.value = false }
}
const detailDialog = ref(false)
const detailUser = ref(null)
async function openRealNameDetail(id) {
  const res = await getRealNameDetail(id)
  detailUser.value = res.data
  detailDialog.value = true
}
const reviewDialog = ref(false)
const reviewing = ref(false)
const reviewForm = reactive({ userId: null, status: 'verified', remark: '' })
function openReview(row, status) {
  reviewForm.userId = row.id
  reviewForm.status = status
  reviewForm.remark = ''
  reviewDialog.value = true
}
async function submitReview() {
  reviewing.value = true
  try {
    await reviewRealName(reviewForm.userId, { status: reviewForm.status, remark: reviewForm.remark })
    ElMessage.success('审核完成')
    reviewDialog.value = false
    loadRealName(realNamePage.value)
    loadOverview()
  } finally { reviewing.value = false }
}

const planStatus = ref('')
const planList = ref([])
const planTotal = ref(0)
const planPage = ref(1)
const planLoading = ref(false)
async function loadPlans(page = 1) {
  planPage.value = page
  planLoading.value = true
  try {
    const res = await getFollowupPlans({ page, size: 10, status: planStatus.value || undefined })
    planList.value = res.data?.records || []
    planTotal.value = res.data?.total || 0
  } finally { planLoading.value = false }
}
const completeDialog = ref(false)
const completing = ref(false)
const completeTarget = ref(null)
const completeForm = reactive({ content: '', images: '' })
function openComplete(row) {
  completeTarget.value = row
  completeForm.content = ''
  completeForm.images = ''
  completeDialog.value = true
}
async function submitComplete() {
  completing.value = true
  try {
    await completeFollowupPlan(completeTarget.value.id, { content: completeForm.content, images: completeForm.images })
    ElMessage.success('回访已完成')
    completeDialog.value = false
    loadPlans(planPage.value)
    loadOverview()
  } finally { completing.value = false }
}
async function handleRunReminders() {
  reminding.value = true
  try {
    const res = await runFollowupReminders()
    ElMessage.success(`提醒任务完成：提醒 ${res.data?.reminded ?? 0} 条，Outbox 处理 ${res.data?.outboxProcessed ?? 0} 条`)
    loadOverview()
    loadPlans(1)
  } finally { reminding.value = false }
}

const visitStatus = ref('')
const visitList = ref([])
const visitTotal = ref(0)
const visitPage = ref(1)
const visitLoading = ref(false)
const visitReviewDialog = ref(false)
const visitReviewing = ref(false)
const visitReviewTarget = ref(null)
const visitReviewForm = reactive({ status: 'approved', remark: '' })
const visitReviewTitle = computed(() => ({ approved: '通过探访预约', rejected: '拒绝探访预约', completed: '登记到访完成' }[visitReviewForm.status] || '审核探访预约'))
async function loadVisits(page = 1) {
  visitPage.value = page
  visitLoading.value = true
  try {
    const res = await getAdminVisitAppointments({ page, size: 10, status: visitStatus.value || undefined })
    visitList.value = res.data?.records || []
    visitTotal.value = res.data?.total || 0
  } finally { visitLoading.value = false }
}
function openVisitReview(row, status) {
  visitReviewTarget.value = row
  visitReviewForm.status = status
  visitReviewForm.remark = ''
  visitReviewDialog.value = true
}
async function submitVisitReview() {
  if (visitReviewForm.status === 'rejected' && !visitReviewForm.remark.trim()) {
    ElMessage.warning('拒绝预约时请填写原因'); return
  }
  visitReviewing.value = true
  try {
    await reviewVisitAppointment(visitReviewTarget.value.id, { status: visitReviewForm.status, remark: visitReviewForm.remark })
    ElMessage.success('预约状态已更新')
    visitReviewDialog.value = false
    loadVisits(visitPage.value)
  } finally { visitReviewing.value = false }
}

const logView = ref('audit')
const auditAction = ref('')
const auditList = ref([])
const auditTotal = ref(0)
const auditPage = ref(1)
const auditLoading = ref(false)
async function loadAudit(page = 1) {
  auditPage.value = page
  auditLoading.value = true
  try {
    const res = await getAuditLogs({ page, size: 10, action: auditAction.value || undefined })
    auditList.value = res.data?.records || []
    auditTotal.value = res.data?.total || 0
  } finally { auditLoading.value = false }
}
const loginSuccess = ref('')
const loginList = ref([])
const loginTotal = ref(0)
const loginPage = ref(1)
const loginLoading = ref(false)
async function loadLogin(page = 1) {
  loginPage.value = page
  loginLoading.value = true
  try {
    const params = { page, size: 10 }
    if (loginSuccess.value !== '' && loginSuccess.value !== null) params.success = loginSuccess.value
    const res = await getLoginLogs(params)
    loginList.value = res.data?.records || []
    loginTotal.value = res.data?.total || 0
  } finally { loginLoading.value = false }
}
function onLogViewChange() {
  if (logView.value === 'audit') loadAudit(1)
  else loadLogin(1)
}

const blacklistList = ref([])
const blacklistTotal = ref(0)
const blacklistPage = ref(1)
const blacklistLoading = ref(false)
const blacklistDialog = ref(false)
const blacklisting = ref(false)
const blacklistForm = reactive({ userId: '', reason: '', evidence: '', expiresAt: '' })
async function loadBlacklist(page = 1) {
  blacklistPage.value = page
  blacklistLoading.value = true
  try {
    const res = await getBlacklist({ page, size: 10 })
    blacklistList.value = res.data?.records || []
    blacklistTotal.value = res.data?.total || 0
  } finally { blacklistLoading.value = false }
}
async function submitBlacklist() {
  if (!blacklistForm.userId || !blacklistForm.reason.trim()) { ElMessage.warning('请填写用户ID和原因'); return }
  blacklisting.value = true
  try {
    await addBlacklist({
      userId: Number(blacklistForm.userId),
      reason: blacklistForm.reason.trim(),
      evidence: blacklistForm.evidence.trim(),
      expiresAt: blacklistForm.expiresAt.trim() || undefined
    })
    ElMessage.success('已加入黑名单')
    blacklistDialog.value = false
    blacklistForm.userId = ''
    blacklistForm.reason = ''
    blacklistForm.evidence = ''
    blacklistForm.expiresAt = ''
    loadBlacklist(1)
    loadOverview()
  } finally { blacklisting.value = false }
}
async function handleRemoveBlacklist(id) {
  try {
    await ElMessageBox.confirm('确定将该用户移出黑名单吗？', '提示', { type: 'warning' })
    await removeBlacklist(id)
    ElMessage.success('已移出黑名单')
    loadBlacklist(blacklistPage.value)
    loadOverview()
  } catch {}
}

const outboxStatus = ref('')
const outboxList = ref([])
const outboxTotal = ref(0)
const outboxPage = ref(1)
const outboxLoading = ref(false)
async function loadOutbox(page = 1) {
  outboxPage.value = page
  outboxLoading.value = true
  try {
    const res = await getOutbox({ page, size: 10, status: outboxStatus.value || undefined })
    outboxList.value = res.data?.records || []
    outboxTotal.value = res.data?.total || 0
  } finally { outboxLoading.value = false }
}
async function handleRetryOutbox(id) {
  await retryOutbox(id)
  ElMessage.success('已重新加入发送队列')
  loadOutbox(outboxPage.value)
}
const exportTypes = [
  { type: 'pets', label: '导出宠物' },
  { type: 'applications', label: '导出领养申请' },
  { type: 'records', label: '导出领养记录' },
  { type: 'followups', label: '导出回访记录' },
  { type: 'users', label: '导出用户（脱敏）' },
  { type: 'audit-logs', label: '导出审计日志' }
]
async function handleExport(type) {
  const res = await exportData(type)
  const blob = new Blob([res.data], { type: 'text/csv;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `clawpet-${type}-${new Date().toISOString().slice(0, 10)}.csv`
  document.body.appendChild(link)
  link.click()
  link.remove()
  URL.revokeObjectURL(url)
  ElMessage.success('导出完成')
}

const templateList = ref([])
const templateLoading = ref(false)
const templateDialog = ref(false)
const templateSaving = ref(false)
const templateForm = reactive({ version: '', title: '', content: '' })
async function loadTemplates() {
  templateLoading.value = true
  try {
    const res = await getAgreementTemplates()
    templateList.value = Array.isArray(res.data) ? res.data : []
  } finally { templateLoading.value = false }
}
async function submitTemplate() {
  if (!templateForm.version.trim() || !templateForm.title.trim() || !templateForm.content.trim()) {
    ElMessage.warning('请填写完整模板信息'); return
  }
  templateSaving.value = true
  try {
    await createAgreementTemplate({ ...templateForm })
    ElMessage.success('模板已创建并设为生效')
    templateDialog.value = false
    templateForm.version = ''
    templateForm.title = ''
    templateForm.content = ''
    loadTemplates()
  } finally { templateSaving.value = false }
}

function onTabChange(name) {
  if (name === 'overview') loadOverview()
  if (name === 'realname') loadRealName(1)
  if (name === 'followups') loadPlans(1)
  if (name === 'visits') loadVisits(1)
  if (name === 'audit') onLogViewChange()
  if (name === 'blacklist') loadBlacklist(1)
  if (name === 'ops') loadOutbox(1)
  if (name === 'templates') loadTemplates()
}
function loadAll() {
  loadOverview()
  loadRealName(1)
  loadPlans(1)
  loadVisits(1)
  loadAudit(1)
  loadBlacklist(1)
  loadOutbox(1)
  loadTemplates()
}
onMounted(() => { loadOverview() })
</script>

<style scoped>
.trust-page { display: flex; flex-direction: column; gap: 14px; }
.overview-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(180px, 1fr)); gap: 12px; margin-bottom: 16px; }
.overview-card { background: var(--bg-card); border: 1px solid var(--border-light); border-radius: 14px; padding: 16px; }
.ov-label { font-size: 12px; color: var(--text-secondary); }
.ov-value { font-size: 26px; font-weight: 800; color: var(--text-primary); margin: 4px 0; }
.ov-sub { font-size: 11px; color: var(--text-tertiary); }
.toolbar { display: flex; gap: 10px; align-items: center; margin-bottom: 12px; flex-wrap: wrap; }
.pager { margin-top: 14px; justify-content: flex-end; }
.sub-title { margin: 22px 0 10px; font-size: 15px; color: var(--text-primary); }
.export-grid { display: flex; flex-wrap: wrap; gap: 10px; }
.log-switch { margin-bottom: 12px; }
.dialog-hint { font-size: 13px; color: var(--text-secondary); margin: 0 0 10px; }
.import-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(320px, 1fr)); gap: 14px; }
.import-card { border: 1px solid var(--border-light); border-radius: 14px; padding: 16px; background: var(--bg-card); }
.import-card h3 { margin: 0 0 8px; font-size: 15px; }
.import-hint { font-size: 12px; color: var(--text-secondary); margin: 0 0 12px; line-height: 1.6; }
.import-file { font-size: 12px; color: var(--text-secondary); margin-top: 8px; }
.import-result { margin-top: 16px; padding: 14px; border-radius: 12px; background: var(--bg-secondary); }
.import-result h4 { margin: 0 0 8px; }
.import-result ul { margin: 8px 0 0; padding-left: 18px; color: var(--color-danger); font-size: 13px; }
</style>
