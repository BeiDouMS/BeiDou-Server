import axios from 'axios';
import type { HelperSetting } from './gameHelperStates';

/**
 * 侧栏统一功能菜单 API — 对接 org.gms.controller.SideMenuController（/sideMenu/v1/**）。
 * POST 走全局 interceptor 自动包 {requestId, data}，命中后端 SubmitBody<Map>。
 */

export interface SideMenuSnapshot {
  revision: number;
  jsonText: string | null;
}

/** 菜单项：folder 只展开目录；leaf 绑定功能（Builtin/NpcScript/ChatCmd）。 */
export interface SideMenuItem {
  id: string;
  parentId: string | null;
  kind: 'folder' | 'leaf';
  enabled: boolean;
  title: string;
  iconKey: string;
  order: number;
  action: 'Builtin' | 'NpcScript' | 'ChatCmd';
  arg: string;
  /** 192 语义：有更新（NORMAL 也循环 Notify 帧 + 角标） */
  hasUpdate?: boolean;
  /** 有子项时显示展开箭头 */
  showArrow?: boolean;
}

export interface SideMenuDocument {
  schemaVersion: number;
  revision: number;
  features: { id: string; title: string; openKey: string; enabled: boolean }[];
  icons: { key: string }[];
  items: SideMenuItem[];
  helperStates?: HelperSetting[];
}

export interface BindableFeature {
  id: string;
  title: string;
  enabled: boolean;
}

export function getSideMenu() {
  return axios.get<SideMenuSnapshot>('/sideMenu/v1/get');
}

export function getSideMenuRevision() {
  return axios.get<{ revision: number }>('/sideMenu/v1/revision');
}

/** 保存整棵菜单树；后端 revision++ 后返回新版本号。 */
export function saveSideMenu(jsonText: string, remark = '') {
  return axios.post<{ revision: number }>('/sideMenu/v1/save', { jsonText, remark });
}

export function listBindableFeatures() {
  return axios.get<BindableFeature[]>('/sideMenu/v1/feature/list');
}

export function listIconKeys() {
  return axios.get<string[]>('/sideMenu/v1/icon/list');
}

/** NPC 脚本绑定选项：scripts/npc/{id}.js */
export interface NpcScriptOption {
  id: string;
  file: string;
  label: string;
}

export function listNpcScripts() {
  return axios.get<NpcScriptOption[]>('/sideMenu/v1/npc-script/list');
}
