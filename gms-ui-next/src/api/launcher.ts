import request from '@maple/utils/request'

export interface LauncherConfig {
  id?: number
  channel: string
  versionTitle: string
  versionName: string
  packageSizeText: string
  releaseDateText: string
  serverStatus: 'ONLINE' | 'MAINTENANCE'
  maintenanceNotice: string
  patchTips: string
  quickLinksJson: string
  basePackageJson?: string
  launcherSelfJson?: string
  cdnBaseUrl: string
  minClientVersion: string
  allowMultiClient: number
  activeReleaseId?: number
}

export interface LauncherBanner {
  id?: number
  channel: string
  slotType: 'HERO' | 'CAROUSEL'
  title: string
  imageUrl: string
  linkUrl: string
  sortOrder: number
  enabled: number
}

export interface LauncherServerNode {
  id?: number
  name: string
  host: string
  port: number
  channel: string
  statusOverride: 'AUTO' | 'ONLINE' | 'MAINTENANCE' | 'OFFLINE'
  sortOrder: number
  enabled: number
}

export interface StagingFileItem {
  path: string
  size: number
  sha256: string
  format: string
  imgCheckPassed: boolean
  imgCheckMessage: string
}

export interface PatchStagingPreview {
  stagingDir: string
  fileCount: number
  totalBytes: number
  warningCount: number
  files: StagingFileItem[]
}

export interface ClientPatchRelease {
  id: number
  channel: string
  version: string
  manifestRelPath: string
  manifestSha256: string
  manifestSig: string
  minClientVersion: string
  fileCount: number
  totalBytes: number
  deleteFilesJson?: string
  releaseNotes?: string
  status: string
  createTime: string
}

export interface PatchPublishReq {
  channel: string
  version: string
  versionTitle?: string
  releaseDateText?: string
  minClientVersion?: string
  releaseNotes?: string
  deleteFiles?: string[]
  ignoreImgWarnings?: boolean
  activateNow?: boolean
}

export interface BasePackageScan {
  baseDir: string
  version: string
  totalCompressedBytes: number
  estimatedExtractBytes: number
  basePackageJson: string
  parts: Array<{ name: string; url: string; size: number; sha256: string }>
}

export const launcherApi = {
  getConfig: (channel = 'stable') =>
    request.get<LauncherConfig>('/launcher/v1/config', { params: { channel } }),
  saveConfig: (data: LauncherConfig) =>
    request.put<LauncherConfig>('/launcher/v1/config', data),

  listBanners: () =>
    request.get<LauncherBanner[]>('/launcher/v1/banners'),
  saveBanner: (data: LauncherBanner) =>
    request.post<LauncherBanner>('/launcher/v1/banners/save', data),
  deleteBanner: (id: number) =>
    request.delete<void>(`/launcher/v1/banners/${id}`),
  uploadBanner: (file: File) => {
    const fd = new FormData()
    fd.append('file', file)
    return request.post<{ path: string }>('/launcher/v1/banners/upload', fd, { timeout: 30000 })
  },

  listNodes: () =>
    request.get<LauncherServerNode[]>('/launcher/v1/nodes'),
  saveNode: (data: LauncherServerNode) =>
    request.post<LauncherServerNode>('/launcher/v1/nodes/save', data),
  deleteNode: (id: number) =>
    request.delete<void>(`/launcher/v1/nodes/${id}`),

  listReleases: (channel = 'stable') =>
    request.get<ClientPatchRelease[]>('/launcher/v1/releases', { params: { channel } }),
  previewStaging: () =>
    request.get<PatchStagingPreview>('/launcher/v1/releases/staging', { timeout: 60000 }),
  publishRelease: (data: PatchPublishReq) =>
    request.post<ClientPatchRelease>('/launcher/v1/releases/publish', data, { timeout: 120000 }),
  rollbackRelease: (id: number) =>
    request.post<LauncherConfig>(`/launcher/v1/releases/rollback/${id}`, {}),
  scanBasePackages: (channel = 'stable', apply = true) =>
    request.post<BasePackageScan>('/launcher/v1/base/scan', {}, { params: { channel, apply }, timeout: 120000 })
}
