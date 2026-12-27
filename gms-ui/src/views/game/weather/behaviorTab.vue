<template>
  <div>
    <div class="toolbar">
      <a-alert type="info" style="flex: 1">
        {{ $t('weather.behavior.hint') }}
      </a-alert>
      <a-space>
        <a-button :loading="loading" @click="fetchList">
          {{ $t('weather.button.refreshState') }}
        </a-button>
        <a-button type="primary" status="warning" :loading="reloading" @click="onReload">
          {{ $t('weather.behavior.reload') }}
        </a-button>
      </a-space>
    </div>

    <a-table
      :data="rows"
      :loading="loading"
      :pagination="false"
      row-key="skyId"
      size="small"
      :scroll="{ x: 1280 }"
    >
      <template #columns>
        <a-table-column :title="$t('weather.behavior.sky')" :width="110" fixed="left">
          <template #cell="{ record }">
            <a-tag :color="record.skyId === 9 ? 'purple' : 'arcoblue'">
              {{ skyLabel(record.skyId) }}
            </a-tag>
          </template>
        </a-table-column>

        <a-table-column :title="$t('weather.behavior.physMelee')" :width="105">
          <template #cell="{ record }">
            <a-input-number v-model="record.physMeleeMul" :min="0.75" :max="1.35" :step="0.05" :precision="2" size="mini" />
          </template>
        </a-table-column>

        <a-table-column :title="$t('weather.behavior.physRanged')" :width="105">
          <template #cell="{ record }">
            <a-input-number v-model="record.physRangedMul" :min="0.75" :max="1.35" :step="0.05" :precision="2" size="mini" />
          </template>
        </a-table-column>

        <a-table-column :title="$t('weather.behavior.windDelta')" :width="100">
          <template #cell="{ record }">
            <a-input-number v-model="record.windRangedDelta" :min="0" :max="0.2" :step="0.01" :precision="2" size="mini" />
          </template>
        </a-table-column>

        <a-table-column :title="$t('weather.behavior.mobSpeed')" :width="105">
          <template #cell="{ record }">
            <a-input-number v-model="record.mobSpeedMul" :min="0.8" :max="1.25" :step="0.02" :precision="2" size="mini" />
          </template>
        </a-table-column>

        <a-table-column :title="$t('weather.behavior.dmgTaken')" :width="105">
          <template #cell="{ record }">
            <a-input-number v-model="record.playerDmgTakenMul" :min="0.75" :max="1.35" :step="0.05" :precision="2" size="mini" />
          </template>
        </a-table-column>

        <a-table-column :title="$t('weather.behavior.expMul')" :width="95">
          <template #cell="{ record }">
            <a-input-number v-model="record.expMul" :min="0.8" :max="1.5" :step="0.05" :precision="2" size="mini" />
          </template>
        </a-table-column>

        <a-table-column :title="$t('weather.behavior.dropMul')" :width="95">
          <template #cell="{ record }">
            <a-input-number v-model="record.dropMul" :min="0.8" :max="1.5" :step="0.05" :precision="2" size="mini" />
          </template>
        </a-table-column>

        <a-table-column :title="$t('weather.behavior.slipScale')" :width="95">
          <template #cell="{ record }">
            <a-input-number v-model="record.slipScale" :min="0" :max="1.5" :step="0.1" :precision="2" size="mini" />
          </template>
        </a-table-column>

        <a-table-column :title="$t('weather.behavior.windScale')" :width="95">
          <template #cell="{ record }">
            <a-input-number v-model="record.windScale" :min="0" :max="1.5" :step="0.1" :precision="2" size="mini" />
          </template>
        </a-table-column>

        <a-table-column :title="$t('weather.behavior.status')" :width="120">
          <template #cell="{ record }">
            <a-select v-model="record.statusCode" size="mini">
              <a-option :value="0">{{ $t('weather.behavior.status0') }}</a-option>
              <a-option :value="1">{{ $t('weather.behavior.status1') }}</a-option>
              <a-option :value="2">{{ $t('weather.behavior.status2') }}</a-option>
              <a-option :value="3">{{ $t('weather.behavior.status3') }}</a-option>
              <a-option :value="4">{{ $t('weather.behavior.status4') }}</a-option>
              <a-option :value="5">{{ $t('weather.behavior.status5') }}</a-option>
            </a-select>
          </template>
        </a-table-column>

        <a-table-column :title="$t('weather.region.column.enabled')" :width="70">
          <template #cell="{ record }">
            <a-switch
              :model-value="record.enabled === 1"
              size="small"
              @change="(v) => (record.enabled = v ? 1 : 0)"
            />
          </template>
        </a-table-column>

        <a-table-column :title="$t('weather.column.operate')" :width="85" fixed="right">
          <template #cell="{ record }">
            <a-button
              type="primary"
              size="mini"
              :loading="savingSky === record.skyId"
              @click="onSave(record)"
            >
              {{ $t('weather.behavior.save') }}
            </a-button>
          </template>
        </a-table-column>
      </template>
    </a-table>
  </div>
</template>

<script lang="ts" setup>
  import { ref, onMounted } from 'vue';
  import { Message } from '@arco-design/web-vue';
  import { useI18n } from 'vue-i18n';
  import {
    listWeatherBehaviorRules,
    saveWeatherBehaviorRule,
    reloadWeatherBehaviorRules,
    WeatherBehaviorRule,
  } from '@/api/weatherBehavior';

  const { t } = useI18n();
  const rows = ref<WeatherBehaviorRule[]>([]);
  const loading = ref(false);
  const reloading = ref(false);
  const savingSky = ref<number | null>(null);

  const skyKeys = [
    'clear',
    'rain',
    'snow',
    'overcast',
    'storm',
    'blizzard',
    'leaves',
    'blossom',
    'sandstorm',
    'night',
  ];

  const skyLabel = (skyId: number) => {
    const key = skyKeys[skyId] || String(skyId);
    return t(`weather.behavior.sky.${key}`);
  };

  const fetchList = async () => {
    loading.value = true;
    try {
      const { data } = await listWeatherBehaviorRules();
      rows.value = data || [];
    } finally {
      loading.value = false;
    }
  };

  const onSave = async (record: WeatherBehaviorRule) => {
    savingSky.value = record.skyId;
    try {
      await saveWeatherBehaviorRule(record);
      Message.success(t('weather.message.updated'));
      await fetchList();
    } finally {
      savingSky.value = null;
    }
  };

  const onReload = async () => {
    reloading.value = true;
    try {
      await reloadWeatherBehaviorRules();
      Message.success(t('weather.behavior.reloadSuccess'));
    } finally {
      reloading.value = false;
    }
  };

  onMounted(fetchList);
</script>

<style scoped lang="less">
  .toolbar {
    display: flex;
    gap: 12px;
    align-items: center;
    margin-bottom: 12px;
  }
</style>
