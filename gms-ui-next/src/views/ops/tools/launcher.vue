<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  launcherApi,
  type BasePackageScan,
  type ClientPatchRelease,
  type LauncherBanner,
  type LauncherConfig,
  type LauncherServerNode,
  type PatchStagingPreview
} from '@maple/api/launcher'
import { useTool } from './useTool'

defineOptions({ name: 'MapleOpsLauncher' })

const { t, busy } = useTool('launcher')
const activeTab = ref('config')
const channel = ref('stable')
const loading = ref(false)

const config = reactive<LauncherConfig>({
  channel: 'stable',
  versionTitle: '金银岛怀旧篇',
  versionName: 'V083.1',
  packageSizeText: '增量同步',
  releaseDateText: '',
  serverStatus: 'ONLINE',
  maintenanceNotice: '',
  patchTips: '',
  quickLinksJson: '[]',
  basePackageJson: '',
  launcherSelfJson: '',
  cdnBaseUrl: '',
  minClientVersion: '0.83.0',
  allowMultiClient: 1
})

const staging = ref<PatchStagingPreview>()
const releases = ref<ClientPatchRelease[]>([])
const baseScan = ref<BasePackageScan>()
const banners = ref<LauncherBanner[]>([])
const nodes = ref<LauncherServerNode[]>([])

const publishForm = reactive({
  version: '',
  versionTitle: '',
  releaseDateText: '',
  minClientVersion: '0.83.0',
  releaseNotes: '',
  deleteFilesText: '',
  ignoreImgWarnings: false,
  activateNow: true
})

const bannerDialogVisible = ref(false)
const bannerForm = reactive<LauncherBanner>({
  channel: 'stable',
  slotType: 'CAROUSEL',
  title: '',
  imageUrl: '',
  linkUrl: '',
  sortOrder: 0,
  enabled: 1
})

const nodeDialogVisible = ref(false)
const nodeForm = reactive<LauncherServerNode>({
  name: '',
  host: '127.0.0.1',
  port: 8484,
  channel: 'stable',
  statusOverride: 'AUTO',
  sortOrder: 10,
  enabled: 1
})

function formatBytes(bytes: number) {
  if (!bytes || bytes < 1024) return `${bytes || 0} B`
  const kb = bytes / 1024
  if (kb < 1024) return `${kb.toFixed(1)} KB`
  const mb = kb / 1024
  if (mb < 1024) return `${mb.toFixed(2)} MB`
  return `${(mb / 1024).toFixed(2)} GB`
}

async function loadAll() {
  loading.value = true
  try {
    const [cfg, rels, bns, nds] = await Promise.all([
      launcherApi.getConfig(channel.value),
      launcherApi.listReleases(channel.value),
      launcherApi.listBanners(),
      launcherApi.listNodes()
    ])
    Object.assign(config, cfg)
    releases.value = rels || []
    banners.value = bns || []
    nodes.value = nds || []
    if (!publishForm.version) {
      publishForm.version = cfg.versionName || 'V083.1'
      publishForm.versionTitle = cfg.versionTitle || ''
      publishForm.minClientVersion = cfg.minClientVersion || '0.83.0'
    }
  } finally {
    loading.value = false
  }
}

async function saveConfig() {
  loading.value = true
  try {
    config.channel = channel.value
    const saved = await launcherApi.saveConfig({ ...config })
    Object.assign(config, saved)
    ElMessage.success(t('启动器配置已保存', 'Launcher config saved'))
  } finally {
    loading.value = false
  }
}

async function scanStaging() {
  loading.value = true
  try {
    staging.value = await launcherApi.previewStaging()
    ElMessage.success(
      t(`已扫描 ${staging.value.fileCount} 个待发布文件`, `Scanned ${staging.value.fileCount} staging files`)
    )
  } finally {
    loading.value = false
  }
}

async function publishPatch() {
  if (!publishForm.version.trim()) {
    ElMessage.warning(t('请填写发布版本号', 'Please enter release version'))
    return
  }
  const deleteFiles = publishForm.deleteFilesText
    .split(/\r?\n/)
    .map(s => s.trim())
    .filter(Boolean)
  loading.value = true
  try {
    await launcherApi.publishRelease({
      channel: channel.value,
      version: publishForm.version.trim(),
      versionTitle: publishForm.versionTitle.trim(),
      releaseDateText: publishForm.releaseDateText.trim(),
      minClientVersion: publishForm.minClientVersion.trim(),
      releaseNotes: publishForm.releaseNotes.trim(),
      deleteFiles,
      ignoreImgWarnings: publishForm.ignoreImgWarnings,
      activateNow: publishForm.activateNow
    })
    ElMessage.success(t('补丁已归档并发布成功！', 'Patch archived and published'))
    await loadAll()
  } finally {
    loading.value = false
  }
}

async function rollbackRelease(row: ClientPatchRelease) {
  const ok = await ElMessageBox.confirm(
    t(`确认将频道 ${row.channel} 回滚至版本 ${row.version}？客户端重启后将自动恢复该版本文件。`, `Rollback ${row.channel} to ${row.version}?`),
    t('确认回滚', 'Confirm rollback'),
    { type: 'warning' }
  ).then(() => true, () => false)
  if (!ok) return
  loading.value = true
  try {
    await launcherApi.rollbackRelease(row.id)
    ElMessage.success(t('已秒级回滚至选定版本', 'Rolled back successfully'))
    await loadAll()
  } finally {
    loading.value = false
  }
}

async function scanBase() {
  loading.value = true
  try {
    baseScan.value = await launcherApi.scanBasePackages(channel.value, true)
    await loadAll()
    ElMessage.success(
      t(`已扫描 ${baseScan.value.parts.length} 个底包分卷并写入配置`, `Scanned ${baseScan.value.parts.length} base parts`)
    )
  } finally {
    loading.value = false
  }
}

function openBannerModal(row?: LauncherBanner) {
  if (row) {
    Object.assign(bannerForm, row)
  } else {
    Object.assign(bannerForm, {
      id: undefined,
      channel: channel.value,
      slotType: 'CAROUSEL',
      title: '',
      imageUrl: '',
      linkUrl: '',
      sortOrder: 0,
      enabled: 1
    })
  }
  bannerDialogVisible.value = true
}

async function onBannerFileChange(ev: Event) {
  const input = ev.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  loading.value = true
  try {
    const res = await launcherApi.uploadBanner(file)
    bannerForm.imageUrl = res.path
    ElMessage.success(t('图片上传成功', 'Image uploaded'))
  } finally {
    loading.value = false
    input.value = ''
  }
}

async function saveBanner() {
  loading.value = true
  try {
    await launcherApi.saveBanner({ ...bannerForm })
    bannerDialogVisible.value = false
    ElMessage.success(t('海报已保存', 'Banner saved'))
    await loadAll()
  } finally {
    loading.value = false
  }
}

async function removeBanner(id?: number) {
  if (!id) return
  await launcherApi.deleteBanner(id)
  ElMessage.success(t('已删除', 'Deleted'))
  await loadAll()
}

function openNodeModal(row?: LauncherServerNode) {
  if (row) {
    Object.assign(nodeForm, row)
  } else {
    Object.assign(nodeForm, {
      id: undefined,
      name: '',
      host: '127.0.0.1',
      port: 8484,
      channel: channel.value,
      statusOverride: 'AUTO',
      sortOrder: 10,
      enabled: 1
    })
  }
  nodeDialogVisible.value = true
}

async function saveNode() {
  loading.value = true
  try {
    await launcherApi.saveNode({ ...nodeForm })
    nodeDialogVisible.value = false
    ElMessage.success(t('线路已保存', 'Server node saved'))
    await loadAll()
  } finally {
    loading.value = false
  }
}

async function removeNode(id?: number) {
  if (!id) return
  await launcherApi.deleteNode(id)
  ElMessage.success(t('已删除', 'Deleted'))
  await loadAll()
}

onMounted(() => {
  void loadAll()
})
</script>

<template>
  <div class="launcher-admin" v-loading="loading || busy">
    <div class="header-bar">
      <div>
        <h2>{{ t('083 启动器与全链路热更新管理', 'MapleLauncher & Patch Manager') }}</h2>
        <p class="sub">
          {{ t('修改客户端文件后拷入服务端 client-patch/staging/ 目录，在此扫描并一键归档发布即可全服热更。', 'Drop updated client files into client-patch/staging/ and publish here.') }}
        </p>
      </div>
      <div class="channel-picker">
        <span>{{ t('当前频道：', 'Channel:') }}</span>
        <el-select v-model="channel" style="width: 140px" @change="loadAll">
          <el-option label="stable (正式)" value="stable" />
          <el-option label="beta (测试)" value="beta" />
          <el-option label="dev (开发)" value="dev" />
        </el-select>
        <el-button @click="loadAll">{{ t('刷新', 'Refresh') }}</el-button>
      </div>
    </div>

    <el-tabs v-model="activeTab" type="border-card">
      <!-- Tab 1: Basic & Maintenance Config -->
      <el-tab-pane :label="t('基础与维护状态', 'General & Status')" name="config">
        <el-form label-width="150px" style="max-width: 780px">
          <el-form-item :label="t('版本横幅标题', 'Version Title')">
            <el-input v-model="config.versionTitle" />
          </el-form-item>
          <el-form-item :label="t('展示版本号', 'Version Name')">
            <el-input v-model="config.versionName" placeholder="V083.12" />
          </el-form-item>
          <el-form-item :label="t('包体大小文案', 'Size Label')">
            <el-input v-model="config.packageSizeText" />
          </el-form-item>
          <el-form-item :label="t('更新时间文案', 'Release Date')">
            <el-input v-model="config.releaseDateText" placeholder="2026年12月26日" />
          </el-form-item>
          <el-form-item :label="t('服务器开放状态', 'Server Status')">
            <el-radio-group v-model="config.serverStatus">
              <el-radio-button value="ONLINE">{{ t('正常开放 (ONLINE)', 'ONLINE') }}</el-radio-button>
              <el-radio-button value="MAINTENANCE">{{ t('维护预下载 (MAINTENANCE)', 'MAINTENANCE') }}</el-radio-button>
            </el-radio-group>
          </el-form-item>
          <el-form-item :label="t('维护提示文案', 'Maintenance Notice')">
            <el-input v-model="config.maintenanceNotice" type="textarea" :rows="2" />
          </el-form-item>
          <el-form-item :label="t('更新提示框文案', 'Patch Tips')">
            <el-input v-model="config.patchTips" type="textarea" :rows="2" />
          </el-form-item>
          <el-form-item :label="t('外部 CDN 根地址', 'CDN Base URL')">
            <el-input v-model="config.cdnBaseUrl" :placeholder="t('留空则使用当前服务端 /public/patch', 'Leave blank for local /public/patch')" />
          </el-form-item>
          <el-form-item :label="t('最低客户端版本', 'Min Client Version')">
            <el-input v-model="config.minClientVersion" style="width: 220px" />
          </el-form-item>
          <el-form-item :label="t('允许多开客户端', 'Allow Multi-Client')">
            <el-switch v-model="config.allowMultiClient" :active-value="1" :inactive-value="0" />
          </el-form-item>
          <el-form-item :label="t('底部快捷链接 JSON', 'Quick Links JSON')">
            <el-input v-model="config.quickLinksJson" type="textarea" :rows="3" />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" @click="saveConfig">{{ t('保存配置', 'Save Config') }}</el-button>
          </el-form-item>
        </el-form>
      </el-tab-pane>

      <!-- Tab 2: Patch Staging, Publish & Rollback -->
      <el-tab-pane :label="t('补丁发布与回滚', 'Patch Release & Rollback')" name="releases">
        <div class="section-actions">
          <el-button type="primary" @click="scanStaging">{{ t('1. 扫描 staging 目录', '1. Scan staging/') }}</el-button>
          <span v-if="staging" class="hint">
            {{ staging.stagingDir }} | {{ staging.fileCount }} {{ t('文件', 'files') }} | {{ formatBytes(staging.totalBytes) }}
            <el-tag v-if="staging.warningCount > 0" type="danger" style="margin-left: 8px">
              {{ staging.warningCount }} {{ t('个异常 .img', 'IMG warnings') }}
            </el-tag>
          </span>
        </div>

        <el-table v-if="staging" :data="staging.files" border size="small" max-height="260" style="margin: 12px 0">
          <el-table-column prop="path" :label="t('相对路径', 'Path')" min-width="260" />
          <el-table-column :label="t('大小', 'Size')" width="110">
            <template #default="{ row }">{{ formatBytes(row.size) }}</template>
          </el-table-column>
          <el-table-column prop="sha256" label="SHA-256" min-width="180" show-overflow-tooltip />
          <el-table-column :label="t('IMG 红线检查', 'IMG Check')" width="180">
            <template #default="{ row }">
              <el-tag :type="row.imgCheckPassed ? 'success' : 'danger'">{{ row.imgCheckMessage }}</el-tag>
            </template>
          </el-table-column>
        </el-table>

        <el-divider content-position="left">{{ t('2. 归档至不可变对象池并发布', '2. Archive to CAS & Publish') }}</el-divider>
        <el-form :inline="false" label-width="140px" style="max-width: 720px">
          <el-form-item :label="t('补丁版本号', 'Patch Version')">
            <el-input v-model="publishForm.version" placeholder="V083.12" style="width: 240px" />
          </el-form-item>
          <el-form-item :label="t('版本说明', 'Release Notes')">
            <el-input v-model="publishForm.releaseNotes" type="textarea" :rows="2" />
          </el-form-item>
          <el-form-item :label="t('清理废弃文件', 'Delete Files')">
            <el-input v-model="publishForm.deleteFilesText" type="textarea" :rows="2"
              :placeholder="t('每行一个相对路径（可选），客户端更新后将自动删除', 'One relative path per line (optional)')" />
          </el-form-item>
          <el-form-item :label="t('选项', 'Options')">
            <el-checkbox v-model="publishForm.activateNow">{{ t('发布后立即激活为线上版本', 'Activate immediately') }}</el-checkbox>
            <el-checkbox v-model="publishForm.ignoreImgWarnings">{{ t('忽略 .img 魔数预警强行发布', 'Ignore IMG warnings') }}</el-checkbox>
          </el-form-item>
          <el-form-item>
            <el-button type="success" @click="publishPatch">{{ t('一键归档并发布补丁', 'Publish Patch') }}</el-button>
          </el-form-item>
        </el-form>

        <el-divider content-position="left">{{ t('历史发布版本（支持秒级回滚）', 'Release History') }}</el-divider>
        <el-table :data="releases" border size="small">
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column prop="version" :label="t('版本', 'Version')" width="120">
            <template #default="{ row }">
              <span>{{ row.version }}</span>
              <el-tag v-if="config.activeReleaseId === row.id" type="success" size="small" style="margin-left: 6px">
                {{ t('生效中', 'Active') }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="fileCount" :label="t('文件数', 'Files')" width="90" />
          <el-table-column :label="t('总大小', 'Total Size')" width="110">
            <template #default="{ row }">{{ formatBytes(row.totalBytes) }}</template>
          </el-table-column>
          <el-table-column prop="manifestRelPath" :label="t('清单路径', 'Manifest')" min-width="200" />
          <el-table-column prop="releaseNotes" :label="t('说明', 'Notes')" min-width="160" show-overflow-tooltip />
          <el-table-column prop="createTime" :label="t('发布时间', 'Created')" width="165" />
          <el-table-column :label="t('操作', 'Actions')" width="120" fixed="right">
            <template #default="{ row }">
              <el-button size="small" type="warning" :disabled="config.activeReleaseId === row.id" @click="rollbackRelease(row as ClientPatchRelease)">
                {{ t('一键回滚', 'Rollback') }}
              </el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <!-- Tab 3: First-Time Base Zip Package -->
      <el-tab-pane :label="t('首装底包 (.zip)', 'Base Package')" name="base">
        <p class="sub">
          {{ t('将首次完整客户端压缩为标准 .zip（或分卷 .zip.001/.zip.002）放入 client-patch/base/ 目录后，点击下方按钮自动生成校验清单，新玩家仅凭单文件 MapleLauncher.exe 即可自动下载安装。', 'Place base .zip files in client-patch/base/ and scan.') }}
        </p>
        <el-button type="primary" @click="scanBase" style="margin-bottom: 12px">
          {{ t('扫描 base/ 目录并写入当前频道配置', 'Scan base/ & Apply') }}
        </el-button>
        <el-input v-model="config.basePackageJson" type="textarea" :rows="10" readonly />
      </el-tab-pane>

      <!-- Tab 4: Banners & Server Nodes -->
      <el-tab-pane :label="t('海报与线路节点', 'Banners & Nodes')" name="visuals">
        <div class="section-actions">
          <strong>{{ t('启动器主视觉与右侧轮播海报', 'Hero & Carousel Banners') }}</strong>
          <el-button type="primary" size="small" @click="openBannerModal()">{{ t('新增海报', 'Add Banner') }}</el-button>
        </div>
        <el-table :data="banners" border size="small" style="margin: 10px 0 22px">
          <el-table-column prop="channel" :label="t('频道', 'Channel')" width="90" />
          <el-table-column prop="slotType" :label="t('位置', 'Slot')" width="110" />
          <el-table-column prop="title" :label="t('标题', 'Title')" min-width="140" />
          <el-table-column prop="imageUrl" :label="t('图片路径/URL', 'Image')" min-width="220" show-overflow-tooltip />
          <el-table-column prop="sortOrder" :label="t('排序', 'Order')" width="80" />
          <el-table-column :label="t('操作', 'Actions')" width="150">
            <template #default="{ row }">
              <el-button size="small" @click="openBannerModal(row as LauncherBanner)">{{ t('编辑', 'Edit') }}</el-button>
              <el-button size="small" type="danger" @click="removeBanner(row.id)">{{ t('删除', 'Delete') }}</el-button>
            </template>
          </el-table-column>
        </el-table>

        <div class="section-actions">
          <strong>{{ t('多区服线路节点（启动器实时测速切换）', 'Server Nodes') }}</strong>
          <el-button type="primary" size="small" @click="openNodeModal()">{{ t('新增线路', 'Add Node') }}</el-button>
        </div>
        <el-table :data="nodes" border size="small" style="margin-top: 10px">
          <el-table-column prop="name" :label="t('线路名称', 'Name')" min-width="180" />
          <el-table-column prop="host" :label="t('主机 IP/域名', 'Host')" width="160" />
          <el-table-column prop="port" :label="t('端口', 'Port')" width="90" />
          <el-table-column prop="channel" :label="t('绑定频道', 'Channel')" width="100" />
          <el-table-column prop="statusOverride" :label="t('状态覆写', 'Status')" width="120" />
          <el-table-column :label="t('操作', 'Actions')" width="150">
            <template #default="{ row }">
              <el-button size="small" @click="openNodeModal(row as LauncherServerNode)">{{ t('编辑', 'Edit') }}</el-button>
              <el-button size="small" type="danger" @click="removeNode(row.id)">{{ t('删除', 'Delete') }}</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>
    </el-tabs>

    <!-- Banner Modal -->
    <el-dialog v-model="bannerDialogVisible" :title="t('编辑海报', 'Edit Banner')" width="520px">
      <el-form label-width="100px">
        <el-form-item :label="t('展示位', 'Slot')">
          <el-select v-model="bannerForm.slotType">
            <el-option label="HERO (中部主视觉 752x118)" value="HERO" />
            <el-option label="CAROUSEL (右侧海报 248x258)" value="CAROUSEL" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('频道', 'Channel')">
          <el-select v-model="bannerForm.channel">
            <el-option label="all" value="all" />
            <el-option label="stable" value="stable" />
            <el-option label="beta" value="beta" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('标题', 'Title')">
          <el-input v-model="bannerForm.title" />
        </el-form-item>
        <el-form-item :label="t('图片地址', 'Image')">
          <el-input v-model="bannerForm.imageUrl" />
          <input type="file" accept="image/png,image/jpeg,image/webp" style="margin-top: 6px" @change="onBannerFileChange" />
        </el-form-item>
        <el-form-item :label="t('跳转链接', 'Link URL')">
          <el-input v-model="bannerForm.linkUrl" />
        </el-form-item>
        <el-form-item :label="t('排序权重', 'Sort Order')">
          <el-input-number v-model="bannerForm.sortOrder" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="bannerDialogVisible = false">{{ t('取消', 'Cancel') }}</el-button>
        <el-button type="primary" @click="saveBanner">{{ t('保存', 'Save') }}</el-button>
      </template>
    </el-dialog>

    <!-- Node Modal -->
    <el-dialog v-model="nodeDialogVisible" :title="t('编辑线路节点', 'Edit Server Node')" width="480px">
      <el-form label-width="100px">
        <el-form-item :label="t('线路名称', 'Name')">
          <el-input v-model="nodeForm.name" />
        </el-form-item>
        <el-form-item :label="t('主机地址', 'Host')">
          <el-input v-model="nodeForm.host" />
        </el-form-item>
        <el-form-item :label="t('登录端口', 'Port')">
          <el-input-number v-model="nodeForm.port" :min="1" :max="65535" />
        </el-form-item>
        <el-form-item :label="t('绑定频道', 'Channel')">
          <el-select v-model="nodeForm.channel">
            <el-option label="stable" value="stable" />
            <el-option label="beta" value="beta" />
            <el-option label="dev" value="dev" />
          </el-select>
        </el-form-item>
        <el-form-item :label="t('状态覆写', 'Status')">
          <el-select v-model="nodeForm.statusOverride">
            <el-option label="AUTO (TCP探活)" value="AUTO" />
            <el-option label="ONLINE" value="ONLINE" />
            <el-option label="MAINTENANCE" value="MAINTENANCE" />
            <el-option label="OFFLINE" value="OFFLINE" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="nodeDialogVisible = false">{{ t('取消', 'Cancel') }}</el-button>
        <el-button type="primary" @click="saveNode">{{ t('保存', 'Save') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.launcher-admin {
  padding: 16px;
}
.header-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 14px;
  gap: 12px;
}
.header-bar h2 {
  margin: 0 0 4px;
  font-size: 18px;
}
.sub {
  margin: 0;
  color: #606266;
  font-size: 13px;
}
.channel-picker {
  display: flex;
  align-items: center;
  gap: 8px;
}
.section-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.hint {
  font-size: 13px;
  color: #409eff;
}
</style>
