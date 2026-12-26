<template>
  <div class="container">
    <Breadcrumb />
    <a-card class="general-card" :title="$t('sideMenu.title')">
      <div class="status-bar">
        <a-space wrap :size="12">
          <a-tag color="arcoblue">{{ $t('sideMenu.revision') }}: {{ doc.revision }}</a-tag>
          <a-tag :color="dirty ? 'orange' : 'green'">
            {{ dirty ? $t('sideMenu.dirty') : $t('sideMenu.clean') }}
          </a-tag>
          <a-tag color="gray">{{ $t('sideMenu.count') }}: {{ doc.items.length }}</a-tag>
        </a-space>
        <a-space>
          <a-button @click="loadClick">{{ $t('sideMenu.reload') }}</a-button>
          <a-button type="primary" :loading="saving" @click="saveClick">{{ $t('sideMenu.save') }}</a-button>
        </a-space>
      </div>

      <a-space wrap class="assistant-toolbar">
        <a-radio-group v-model="section" type="button">
          <a-radio value="sidebar">{{ $t('sideMenu.folderList') }}</a-radio>
          <a-radio value="assistant">{{ $t('sideMenu.helper') }}</a-radio>
        </a-radio-group>
        <template v-if="section === 'assistant'">
          <a-select v-model="helperGroup" :style="{ width: '190px' }">
            <a-option v-for="key in ['all', 'legacy', 'pinned', 'extra']" :key="key" :value="key">{{ $t('sideMenu.helper.' + key) }}</a-option>
          </a-select>
          <a-input v-model="helperSearch" allow-clear :placeholder="$t('sideMenu.helper.search')" :style="{ width: '245px' }" />
        </template>
      </a-space>
      <section v-if="section === 'assistant'">
        <a-alert>{{ $t('sideMenu.helper.hint') }}</a-alert>
        <div class="assistant-list">
          <div v-for="row in visibleHelpers" :key="row.id" class="assistant-item">
            <div>
              <b>{{ row.title }}</b>
              <a-tag v-if="row.blocked" size="small" color="orange">{{ $t('sideMenu.helper.blocked') }}</a-tag>
              <a-tag v-if="row.restricted" size="small" color="orange">{{ $t('sideMenu.helper.unsupported') }}</a-tag>
              <div class="folder-sub">{{ row.id }}</div>
            </div>
            <a-radio-group type="button" :model-value="row.state" :disabled="saving" size="small"
                           @change="changeHelper(row, $event as HelperState, row.reason)">
              <a-radio v-for="key in ['open', 'disabled', 'hidden']" :key="key" :value="key">{{ $t('sideMenu.helper.' + key) }}</a-radio>
            </a-radio-group>
            <a-input v-if="row.state !== 'open'" :model-value="row.reason" :disabled="saving"
                     :placeholder="$t('sideMenu.helper.reason')" :max-length="40" show-word-limit allow-clear
                     @update:model-value="changeHelper(row, row.state, $event)" />
          </div>
          <a-empty v-if="!visibleHelpers.length" />
        </div>
      </section>
      <div v-else class="layout">
        <!-- 左侧目录 -->
        <aside class="folder-pane">
          <div class="pane-head">
            <span>{{ $t('sideMenu.folderList') }}</span>
            <a-button type="text" size="mini" @click="openAdd('folder')">+ {{ $t('sideMenu.addFolder') }}</a-button>
          </div>
          <div
            class="folder-item"
            :class="{ active: selectedFolderId === ROOT_KEY }"
            @click="selectedFolderId = ROOT_KEY"
          >
            <span class="folder-title">{{ $t('sideMenu.rootLeaves') }}</span>
            <a-tag size="small">{{ rootLeaves.length }}</a-tag>
          </div>
          <div
            v-for="f in foldersSorted"
            :key="f.id"
            class="folder-item"
            :class="{ active: selectedFolderId === f.id }"
            @click="selectedFolderId = f.id"
          >
            <img class="icon-thumb" :src="iconUrl(f.iconKey)" :alt="f.iconKey" @error="onImgError" />
            <div class="folder-meta">
              <div class="folder-title">{{ f.title }}</div>
              <div class="folder-sub">{{ f.id }} · {{ $t('sideMenu.order') }} {{ f.order }}</div>
            </div>
            <a-tag size="small">{{ childrenOf(f.id).length }}</a-tag>
          </div>
          <div v-if="!foldersSorted.length" class="pane-empty">{{ $t('sideMenu.noFolder') }}</div>
        </aside>

        <!-- 右侧成员 -->
        <section class="member-pane">
          <div class="pane-head">
            <span>
              {{ $t('sideMenu.memberList') }}
              <template v-if="activeFolder"> — {{ activeFolder.title }}</template>
              <template v-else-if="selectedFolderId === ROOT_KEY"> — {{ $t('sideMenu.rootLeaves') }}</template>
            </span>
            <a-space>
              <a-button
                v-if="activeFolder"
                size="mini"
                @click="openEdit(asRow(activeFolder))"
              >{{ $t('sideMenu.editFolder') }}</a-button>
              <a-button type="primary" size="mini" @click="openAddLeafInCurrent">
                + {{ $t('sideMenu.addLeaf') }}
              </a-button>
            </a-space>
          </div>

          <a-table
            :columns="memberColumns"
            :data="memberRows"
            row-key="_key"
            :pagination="false"
            size="small"
          >
            <template #iconKey="{ record }">
              <a-select
                v-model="record.iconKey"
                size="small"
                :style="{ width: '180px' }"
                allow-search
                allow-clear
                @change="markDirty"
              >
                <template #label>
                  <span class="opt-with-icon" v-if="record.iconKey">
                    <img class="icon-thumb" :src="iconUrl(record.iconKey)" @error="onImgError" />
                    <span>{{ record.iconKey }}</span>
                  </span>
                </template>
                <a-option v-for="k in iconKeys" :key="k" :value="k">
                  <span class="opt-with-icon">
                    <img class="icon-thumb" :src="iconUrl(k)" @error="onImgError" />
                    <span>{{ k }}</span>
                  </span>
                </a-option>
              </a-select>
            </template>
            <template #action="{ record }">
              <a-select
                v-model="record.action"
                size="small"
                :style="{ width: '140px' }"
                @change="() => onActionChange(record)"
              >
                <a-option value="Builtin">{{ $t('sideMenu.actionBuiltin') }}</a-option>
                <a-option value="NpcScript">{{ $t('sideMenu.actionNpcScript') }}</a-option>
                <a-option value="ChatCmd">{{ $t('sideMenu.actionChatCmd') }}</a-option>
              </a-select>
            </template>
            <template #arg="{ record }">
              <template v-if="record.action === 'Builtin'">
                <a-select
                  v-model="record.arg"
                  size="small"
                  :style="{ width: '200px' }"
                  allow-search
                  allow-clear
                  @change="markDirty"
                >
                  <a-option v-for="f in enabledFeatures" :key="f.id" :value="f.id">
                    {{ featureLabel(f) }}
                  </a-option>
                </a-select>
              </template>
              <template v-else-if="record.action === 'NpcScript'">
                <a-space>
                  <a-select
                    :model-value="npcIdOf(record.arg)"
                    size="small"
                    :style="{ width: '170px' }"
                    allow-search
                    allow-clear
                    :placeholder="$t('sideMenu.npcScriptHint')"
                    @change="(v) => setNpcBind(record, String(v ?? ''), npcModeOf(record.arg))"
                  >
                    <template #label>
                      <span>{{ npcLabelOf(npcIdOf(record.arg)) }}</span>
                    </template>
                    <a-option v-for="s in npcScripts" :key="s.id" :value="s.id">
                      {{ s.label }} · {{ s.id }} · {{ s.file }}
                    </a-option>
                  </a-select>
                  <a-select
                    :model-value="npcModeOf(record.arg)"
                    size="small"
                    :style="{ width: '100px' }"
                    @change="(v) => setNpcBind(record, npcIdOf(record.arg), String(v ?? 'talk'))"
                  >
                    <a-option value="talk">{{ $t('sideMenu.npcTalk') }}</a-option>
                    <a-option value="shop">{{ $t('sideMenu.npcShop') }}</a-option>
                  </a-select>
                </a-space>
              </template>
              <a-input
                v-else
                v-model="record.arg"
                size="small"
                :placeholder="$t('sideMenu.argHint')"
                @change="markDirty"
              />
            </template>
            <template #operation="{ record }">
              <a-space>
                <a-link @click="openEdit(record)">{{ $t('sideMenu.edit') }}</a-link>
                <a-link @click="move(record, -1)">↑</a-link>
                <a-link @click="move(record, 1)">↓</a-link>
                <a-popconfirm :content="$t('sideMenu.confirmDelete')" @confirm="remove(record)">
                  <a-link status="danger">{{ $t('sideMenu.delete') }}</a-link>
                </a-popconfirm>
              </a-space>
            </template>
          </a-table>
          <div v-if="!memberRows.length" class="pane-empty">{{ $t('sideMenu.noMember') }}</div>
        </section>
      </div>
    </a-card>

    <a-modal
      v-model:visible="modalVisible"
      :title="editing ? $t('sideMenu.edit') : $t('sideMenu.add')"
      :on-before-ok="saveItem"
      width="560px"
    >
      <a-form :model="form" layout="vertical">
        <a-form-item :label="$t('sideMenu.id')">
          <a-input v-model="form.id" :disabled="editing" />
        </a-form-item>
        <a-form-item :label="$t('sideMenu.name')"><a-input v-model="form.title" /></a-form-item>
        <a-form-item v-if="form.kind === 'leaf'" :label="$t('sideMenu.parent')">
          <a-select v-model="parentIdModel" allow-clear>
            <a-option value="">{{ $t('sideMenu.rootLeaves') }}</a-option>
            <a-option v-for="f in foldersSorted" :key="f.id" :value="f.id">{{ f.title }}</a-option>
          </a-select>
        </a-form-item>
        <a-form-item :label="$t('sideMenu.kind')">
          <a-select v-model="form.kind" :disabled="editing">
            <a-option value="folder">{{ $t('sideMenu.folder') }}</a-option>
            <a-option value="leaf">{{ $t('sideMenu.leaf') }}</a-option>
          </a-select>
        </a-form-item>
        <a-form-item :label="$t('sideMenu.order')"><a-input-number v-model="form.order" /></a-form-item>
        <a-form-item :label="$t('sideMenu.enabled')">
          <a-switch v-model="form.enabled" />
        </a-form-item>
        <a-form-item :label="$t('sideMenu.hasUpdate')">
          <a-switch v-model="form.hasUpdate" />
          <span class="form-hint">{{ $t('sideMenu.hasUpdateHint') }}</span>
        </a-form-item>
        <a-form-item :label="$t('sideMenu.showArrow')">
          <a-switch v-model="form.showArrow" />
        </a-form-item>
        <a-form-item :label="$t('sideMenu.icon')">
          <a-select v-model="form.iconKey" allow-search allow-clear>
            <template #label>
              <span class="opt-with-icon" v-if="form.iconKey">
                <img class="icon-thumb" :src="iconUrl(form.iconKey)" @error="onImgError" />
                <span>{{ form.iconKey }}</span>
              </span>
            </template>
            <a-option v-for="k in iconKeys" :key="k" :value="k">
              <span class="opt-with-icon">
                <img class="icon-thumb" :src="iconUrl(k)" @error="onImgError" />
                <span>{{ k }}</span>
              </span>
            </a-option>
          </a-select>
        </a-form-item>
        <template v-if="form.kind === 'leaf'">
          <a-form-item :label="$t('sideMenu.action')">
            <a-select v-model="form.action" @change="onFormActionChange">
              <a-option value="Builtin">{{ $t('sideMenu.actionBuiltin') }}</a-option>
              <a-option value="NpcScript">{{ $t('sideMenu.actionNpcScript') }}</a-option>
              <a-option value="ChatCmd">{{ $t('sideMenu.actionChatCmd') }}</a-option>
            </a-select>
          </a-form-item>
          <a-form-item v-if="form.action === 'Builtin'" :label="$t('sideMenu.arg')">
            <a-select v-model="form.arg" allow-search allow-clear>
              <a-option v-for="f in enabledFeatures" :key="f.id" :value="f.id">
                {{ featureLabel(f) }}
              </a-option>
            </a-select>
          </a-form-item>
          <template v-else-if="form.action === 'NpcScript'">
            <a-form-item :label="$t('sideMenu.npcScript')">
              <a-select
                :model-value="npcIdOf(form.arg)"
                allow-search
                allow-clear
                :placeholder="$t('sideMenu.npcScriptHint')"
                @change="(v) => { form.arg = composeNpcArg(String(v ?? ''), npcModeOf(form.arg)); }"
              >
                <a-option v-for="s in npcScripts" :key="s.id" :value="s.id">
                  {{ s.label }} · {{ s.id }} · {{ s.file }}
                </a-option>
              </a-select>
            </a-form-item>
            <a-form-item :label="$t('sideMenu.npcMode')">
              <a-select
                :model-value="npcModeOf(form.arg)"
                @change="(v) => { form.arg = composeNpcArg(npcIdOf(form.arg), String(v ?? 'talk')); }"
              >
                <a-option value="talk">{{ $t('sideMenu.npcTalk') }}</a-option>
                <a-option value="shop">{{ $t('sideMenu.npcShop') }}</a-option>
              </a-select>
            </a-form-item>
            <a-form-item :label="$t('sideMenu.argManual')">
              <a-input v-model="form.arg" :placeholder="$t('sideMenu.argHint')" />
            </a-form-item>
          </template>
          <a-form-item v-else :label="$t('sideMenu.arg')">
            <a-input v-model="form.arg" :placeholder="$t('sideMenu.argHint')" />
          </a-form-item>
        </template>
      </a-form>
    </a-modal>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue';
import { Message } from '@arco-design/web-vue';
import { useI18n } from 'vue-i18n';
import Breadcrumb from '@/components/breadcrumb/index.vue';
import {
  getSideMenu, saveSideMenu, listBindableFeatures, listIconKeys, listNpcScripts,
  type SideMenuDocument, type SideMenuItem, type BindableFeature, type NpcScriptOption,
} from '@/api/sideMenu';

import {
  helperRows, publishedHelperStates, updateHelper, type HelperGroup, type HelperRow, type HelperState,
} from '@/api/gameHelperStates';

const { t, te, locale } = useI18n();

const ROOT_KEY = '__root__';
const PLACEHOLDER_ICON = 'data:image/svg+xml;utf8,'
  + encodeURIComponent('<svg xmlns="http://www.w3.org/2000/svg" width="28" height="28"><rect width="28" height="28" rx="4" fill="#e5e6eb"/><text x="14" y="18" text-anchor="middle" font-size="10" fill="#86909c">?</text></svg>');

const doc = reactive<SideMenuDocument>({
  schemaVersion: 1, revision: 0, features: [], icons: [], items: [],
});
const features = ref<BindableFeature[]>([]);
const iconKeys = ref<string[]>([]);
const npcScripts = ref<NpcScriptOption[]>([]);
const dirty = ref(false);
const saving = ref(false);
const selectedFolderId = ref<string>(ROOT_KEY);

type Row = SideMenuItem & { _key: string };

const memberColumns = [
  { title: () => t('sideMenu.id'), dataIndex: 'id', width: 140 },
  { title: () => t('sideMenu.name'), dataIndex: 'title', width: 120 },
  { title: () => t('sideMenu.order'), dataIndex: 'order', width: 70 },
  { title: () => t('sideMenu.icon'), slotName: 'iconKey', width: 200 },
  { title: () => t('sideMenu.action'), slotName: 'action', width: 150 },
  { title: () => t('sideMenu.arg'), slotName: 'arg', width: 280 },
  { title: () => t('sideMenu.operation'), slotName: 'operation', width: 160 },
];

const foldersSorted = computed(() =>
  doc.items
    .filter((i) => i.kind === 'folder')
    .slice()
    .sort((a, b) => a.order - b.order || a.id.localeCompare(b.id))
);

const rootLeaves = computed(() =>
  doc.items
    .filter((i) => i.kind === 'leaf' && !i.parentId)
    .slice()
    .sort((a, b) => a.order - b.order || a.id.localeCompare(b.id))
);

const activeFolder = computed(() =>
  selectedFolderId.value === ROOT_KEY
    ? null
    : doc.items.find((i) => i.id === selectedFolderId.value && i.kind === 'folder') || null
);

const memberRows = computed<Row[]>(() => {
  const list = selectedFolderId.value === ROOT_KEY
    ? rootLeaves.value
    : childrenOf(selectedFolderId.value);
  return list.map((it) => ({ ...it, _key: it.id }));
});

const enabledFeatures = computed(() => features.value.filter((x) => x.enabled));

function childrenOf(folderId: string): SideMenuItem[] {
  return doc.items
    .filter((i) => i.kind === 'leaf' && i.parentId === folderId)
    .slice()
    .sort((a, b) => a.order - b.order || a.id.localeCompare(b.id));
}

function asRow(item: SideMenuItem): Row {
  return { ...item, _key: item.id };
}

function markDirty() { dirty.value = true; }

const section = ref('sidebar');
const helperGroup = ref<HelperGroup | 'all'>('all');
const helperSearch = ref('');
const visibleHelpers = computed(() => {
  const query = helperSearch.value.trim().toLowerCase();
  const rows = helperRows(doc, (zh, en) => locale.value.startsWith('en') ? en : zh);
  return rows.filter((row) => (helperGroup.value === 'all' || row.group === helperGroup.value)
    && (!query || row.id.includes(query) || row.title.toLowerCase().includes(query)));
});
function changeHelper(row: HelperRow, state: HelperState, reason?: string) {
  if (saving.value) return;
  updateHelper(doc, row, state, reason);
  markDirty();
}


function unwrap<T = any>(res: any): T {
  return (res?.data?.data ?? res?.data ?? res) as T;
}

function iconUrl(key?: string | null): string {
  if (!key) return PLACEHOLDER_ICON;
  return `/side-icons/${encodeURIComponent(key)}.png`;
}
function onImgError(e: Event) {
  const img = e.target as HTMLImageElement | null;
  if (img && img.src !== PLACEHOLDER_ICON) img.src = PLACEHOLDER_ICON;
}

function featureLabel(f: BindableFeature): string {
  const key = `sideMenu.feature.${f.id}`;
  return te(key) ? t(key) : `${f.title} (${f.id})`;
}

function npcIdOf(arg: string | undefined | null): string {
  if (!arg) return '';
  const i = arg.indexOf(':');
  return i >= 0 ? arg.slice(0, i) : arg;
}
/** 根据 npcId 解析脚本 label，供 memberColumns 的 arg 列展示 ID + 名称 */
function npcLabelOf(npcId: string): string {
  if (!npcId) return '';
  const s = npcScripts.value.find((x) => x.id === npcId);
  return s ? `${s.label} · ${s.id}` : t('sideMenu.npcScriptItem', { id: npcId });
}
function npcModeOf(arg: string | undefined | null): string {
  if (!arg) return 'talk';
  const i = arg.indexOf(':');
  if (i < 0) return 'talk';
  return arg.slice(i + 1).toLowerCase() === 'shop' ? 'shop' : 'talk';
}
function composeNpcArg(npcId: string, mode: string): string {
  if (!npcId) return '';
  return mode === 'shop' ? `${npcId}:shop` : npcId;
}
function setNpcBind(record: SideMenuItem, npcId: string, mode: string) {
  record.arg = composeNpcArg(npcId || '', mode || 'talk');
  markDirty();
}
function onActionChange(record: SideMenuItem) {
  record.arg = '';
  markDirty();
}
function onFormActionChange() {
  form.arg = '';
}

async function loadClick() {
  try {
    const [menuRes, fsRes, iconsRes, npcsRes] = await Promise.all([
      getSideMenu(),
      listBindableFeatures(),
      listIconKeys(),
      listNpcScripts().catch(() => ({ data: [] })),
    ]);
    features.value = unwrap<BindableFeature[]>(fsRes) || [];
    iconKeys.value = unwrap<string[]>(iconsRes) || [];
    npcScripts.value = unwrap<NpcScriptOption[]>(npcsRes) || [];

    const snap = unwrap<{ revision?: number; jsonText?: string | null }>(menuRes) || {};
    doc.revision = snap.revision ?? 0;
    if (snap.jsonText) {
      const parsed = JSON.parse(snap.jsonText);
      doc.schemaVersion = parsed.schemaVersion ?? 1;
      doc.items = parsed.items ?? [];
      doc.features = parsed.features ?? [];
      doc.icons = parsed.icons ?? [];
      doc.helperStates = parsed.helperStates;
    } else {
      doc.items = [];
      doc.helperStates = undefined;
    }
    // 默认选中第一个目录，否则根叶子
    if (foldersSorted.value.length) {
      selectedFolderId.value = foldersSorted.value[0].id;
    } else {
      selectedFolderId.value = ROOT_KEY;
    }
    dirty.value = false;
    Message.success(t('sideMenu.message.loaded'));
  } catch (e: any) {
    Message.error(e?.message || t('sideMenu.message.failed'));
  }
}

function serializeItems(): string {
  return JSON.stringify({
    schemaVersion: doc.schemaVersion,
    revision: doc.revision + 1,
    features: doc.features,
    icons: doc.icons,
    helperStates: publishedHelperStates(doc),
    items: doc.items.map(({ ...rest }) => rest),
  });
}

async function saveClick() {
  saving.value = true;
  try {
    const res: any = await saveSideMenu(serializeItems(), 'web-edit');
    const body = unwrap<{ revision?: number }>(res) || {};
    doc.revision = body.revision ?? doc.revision + 1;
    doc.helperStates = publishedHelperStates(doc);
    dirty.value = false;
    Message.success(t('sideMenu.message.saved'));
  } catch (e: any) {
    Message.error(e?.message || t('sideMenu.message.failed'));
  } finally {
    saving.value = false;
  }
}

const modalVisible = ref(false);
const editing = ref(false);
const form = reactive<SideMenuItem>({
  id: '', parentId: '', kind: 'leaf', enabled: true, title: '',
  iconKey: '', order: 0, action: 'Builtin', arg: '',
  hasUpdate: false, showArrow: false,
});
const parentIdModel = computed<string>({
  get: () => form.parentId ?? '',
  set: (v: string) => { form.parentId = v || ''; },
});

function openAdd(kind: 'folder' | 'leaf') {
  editing.value = false;
  const parent = kind === 'leaf'
    ? (selectedFolderId.value === ROOT_KEY ? '' : selectedFolderId.value)
    : '';
  Object.assign(form, {
    id: `${kind}_${Date.now()}`,
    parentId: parent,
    kind,
    enabled: true,
    title: '',
    iconKey: kind === 'folder' ? 'Daily' : 'GalaxyStar',
    order: (kind === 'folder' ? foldersSorted.value.length : memberRows.value.length) * 10 + 10,
    action: 'Builtin',
    arg: '',
  });
  modalVisible.value = true;
}
function openAddLeafInCurrent() {
  openAdd('leaf');
}
function openEdit(row: Row | SideMenuItem) {
  editing.value = true;
  Object.assign(form, { ...row, parentId: row.parentId || '' });
  modalVisible.value = true;
}
function saveItem(): boolean {
  if (!form.id || !form.title) {
    Message.warning(t('sideMenu.message.required'));
    return false;
  }
  if (form.kind === 'leaf' && form.action === 'NpcScript' && !npcIdOf(form.arg)) {
    Message.warning(t('sideMenu.message.npcRequired'));
    return false;
  }
  // 防复发：Builtin/NpcScript/ChatCmd 的 arg 若被另一个 leaf 占用，点击时会打开同一个功能
  // （用户实测「好几个成员都开魔女森林」）。这里在保存前拦截重复绑定。
  if (form.kind === 'leaf' && form.arg) {
    const dup = doc.items.some(
      (i) => i.id !== form.id && i.kind === 'leaf' && i.arg === form.arg
    );
    if (dup) {
      Message.warning(t('sideMenu.message.argDup'));
      return false;
    }
  }
  const payload: SideMenuItem = {
    id: form.id,
    parentId: form.kind === 'folder' ? null : (form.parentId || null),
    kind: form.kind,
    enabled: form.enabled,
    title: form.title,
    iconKey: form.iconKey || '',
    order: Number(form.order) || 0,
    action: form.kind === 'folder' ? 'Builtin' : form.action,
    arg: form.kind === 'folder' ? '' : (form.arg || ''),
    hasUpdate: !!form.hasUpdate,
    showArrow: !!form.showArrow,
  };
  if (editing.value) {
    const idx = doc.items.findIndex((i) => i.id === payload.id);
    if (idx >= 0) doc.items[idx] = payload;
  } else {
    if (doc.items.some((i) => i.id === payload.id)) {
      Message.warning(t('sideMenu.message.idDup'));
      return false;
    }
    doc.items.push(payload);
  }
  if (payload.kind === 'folder') selectedFolderId.value = payload.id;
  else selectedFolderId.value = payload.parentId || ROOT_KEY;
  markDirty();
  modalVisible.value = false;
  return true;
}
function remove(row: Row) {
  if (row.kind === 'folder' || (row as any).kind === undefined) {
    // member table only has leaves; folder delete from edit is rare — still support by id
  }
  const victim = doc.items.find((i) => i.id === row.id);
  doc.items = doc.items.filter((i) => i.id !== row.id);
  if (victim?.kind === 'folder') {
    doc.items = doc.items.filter((i) => i.parentId !== row.id);
    if (selectedFolderId.value === row.id) selectedFolderId.value = ROOT_KEY;
  }
  markDirty();
}
function move(row: Row, delta: number) {
  const siblings = doc.items
    .filter((i) => i.kind === 'leaf' && (i.parentId || '') === (row.parentId || ''))
    .sort((a, b) => a.order - b.order);
  const idx = siblings.findIndex((i) => i.id === row.id);
  const target = siblings[idx + delta];
  if (!target) return;
  const a = row.order;
  row.order = target.order;
  target.order = a;
  // sync into doc.items
  const r1 = doc.items.find((i) => i.id === row.id);
  const r2 = doc.items.find((i) => i.id === target.id);
  if (r1) r1.order = row.order;
  if (r2) r2.order = target.order;
  markDirty();
}

watch(foldersSorted, (list) => {
  if (selectedFolderId.value !== ROOT_KEY && !list.some((f) => f.id === selectedFolderId.value)) {
    selectedFolderId.value = list[0]?.id || ROOT_KEY;
  }
});

onMounted(loadClick);
</script>

<style scoped>
.status-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}
.layout {
  display: grid;
  grid-template-columns: 260px 1fr;
  gap: 12px;
  min-height: 480px;
}
.assistant-toolbar { margin-bottom: 12px; }
.assistant-list { max-height: 560px; overflow-y: auto; margin-top: 8px; }
.assistant-item {
  display: grid;
  grid-template-columns: minmax(150px, 1fr) auto minmax(180px, 1fr);
  align-items: center;
  gap: 12px;
  padding: 12px 8px;
  border-bottom: 1px solid var(--color-border-2);
  overflow-wrap: anywhere;
}
.folder-pane,
.member-pane {
  border: 1px solid var(--color-border-2, #e5e6eb);
  border-radius: 8px;
  background: var(--color-bg-2, #fff);
  overflow: hidden;
}
.pane-head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  padding: 10px 12px;
  border-bottom: 1px solid var(--color-border-2, #e5e6eb);
  font-weight: 600;
}
.folder-item {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 10px 12px;
  cursor: pointer;
  border-bottom: 1px solid var(--color-fill-2, #f2f3f5);
}
.folder-item:hover { background: var(--color-fill-1, #f7f8fa); }
.folder-item.active {
  background: var(--color-primary-light-1, #e8f3ff);
}
.folder-meta { flex: 1; min-width: 0; }
.folder-title {
  font-size: 14px;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.folder-sub {
  font-size: 12px;
  color: var(--color-text-3, #86909c);
}
.member-pane { padding-bottom: 8px; }
.pane-empty {
  padding: 24px;
  text-align: center;
  color: var(--color-text-3, #86909c);
}
.icon-thumb {
  width: 28px;
  height: 28px;
  object-fit: contain;
  image-rendering: pixelated;
  flex-shrink: 0;
  background: #f2f3f5;
  border-radius: 4px;
}
.opt-with-icon {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}
@media (max-width: 960px) {
  .layout, .assistant-item { grid-template-columns: 1fr; }
}
</style>
