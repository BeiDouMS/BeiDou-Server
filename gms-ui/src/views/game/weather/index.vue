<template>
  <div class="container">
    <Breadcrumb />
    <a-card class="general-card" :title="$t('menu.game.weather')">
      <!-- 顶部实时气象仪表盘条（极简清晰，一眼看懂） -->
      <div class="status-bar">
        <a-space wrap :size="10">
          <a-tag color="arcoblue" size="medium">
            {{ $t('weather.status.clock') }}: {{ state?.clock ?? '-' }}
          </a-tag>
          <a-tag color="green" size="medium">
            {{ $t('weather.status.sky') }}: {{ state?.sky ?? '-' }}
          </a-tag>
          <a-tag color="orange" size="medium">
            {{ $t('weather.status.season') }}:
            {{ state?.season ? $t(`weather.season.${state.season}`) : '-' }}
          </a-tag>
          <a-tag color="lime" size="medium">
            {{ $t('weather.nightLevel') }}:
            {{ state?.nightLevel == null ? '-' : Math.round(state.nightLevel * 100) + '%' }}
          </a-tag>
          <a-tag v-if="state?.skyOverridden" color="red">
            {{ $t('weather.status.skyOverridden') }}
          </a-tag>
          <a-tag v-if="state?.timeOverridden" color="purple">
            {{ $t('weather.status.timeOverridden') }}
          </a-tag>
        </a-space>
        <a-space>
          <a-button size="small" :loading="stateLoading" @click="refreshState">
            {{ $t('weather.button.refreshState') }}
          </a-button>
          <a-button type="primary" status="warning" size="small" :loading="reloading" @click="reloadClick">
            {{ $t('weather.button.reload') }}
          </a-button>
        </a-space>
      </div>

      <!-- 2026-12-23 Phase 4 重构：10 个零散 Tab 收拢为 3 大高内聚工作台 -->
      <a-tabs v-model:active-key="workspace" type="rounded" size="large" @change="onWorkspaceChange">
        <!-- 工作台 1：实时控制台（快速切换 + 强度/现象微调） -->
        <a-tab-pane key="live" title="实时控制台">
          <div class="sub-bar">
            <a-radio-group v-model="liveSub" type="button" size="small">
              <a-radio value="quick">即时切换与重置</a-radio>
              <a-radio value="intensity">强度档调节</a-radio>
              <a-radio value="element">现象与元素规则</a-radio>
            </a-radio-group>
          </div>
          <weather-quick-tab v-show="liveSub === 'quick'" @refresh-state="refreshState" />
          <weather-intensity-tab v-if="liveSub === 'intensity'" />
          <weather-element-tab v-if="liveSub === 'element'" />
        </a-tab-pane>

        <!-- 工作台 2：战斗与生态规则（行为/战斗/刷怪生态 + 气候总览） -->
        <a-tab-pane key="rules" title="战斗与生态规则">
          <div class="sub-bar">
            <a-radio-group v-model="rulesSub" type="button" size="small">
              <a-radio value="behavior">行为、物理与全职业战斗 V3</a-radio>
              <a-radio value="climate">气候与节气总览</a-radio>
            </a-radio-group>
          </div>
          <weather-behavior-tab v-if="rulesSub === 'behavior'" />
          <weather-climate-tab v-if="rulesSub === 'climate'" />
        </a-tab-pane>

        <!-- 工作台 3：区域与时钟高级设置 -->
        <a-tab-pane key="advanced" title="区域与时钟设置">
          <div class="sub-bar">
            <a-radio-group v-model="advSub" type="button" size="small">
              <a-radio value="timing">{{ $t('weather.tab.timing') }}</a-radio>
              <a-radio value="override">{{ $t('weather.tab.override') }}</a-radio>
              <a-radio value="region">{{ $t('weather.tab.region') }}</a-radio>
              <a-radio value="seasonWeight">{{ $t('weather.tab.seasonWeight') }}</a-radio>
              <a-radio value="mapRegion">{{ $t('weather.tab.mapRegion') }}</a-radio>
            </a-radio-group>
          </div>
          <weather-timing-tab v-if="advSub === 'timing'" />
          <weather-override-tab v-if="advSub === 'override'" :state="state" @refresh-state="refreshState" />
          <weather-region-tab v-if="advSub === 'region'" />
          <weather-season-weight-tab v-if="advSub === 'seasonWeight'" />
          <weather-map-region-tab v-if="advSub === 'mapRegion'" />
        </a-tab-pane>
      </a-tabs>
    </a-card>
  </div>
</template>

<script lang="ts" setup>
  import { ref, onMounted, onUnmounted } from 'vue';
  import { Message } from '@arco-design/web-vue';
  import { useI18n } from 'vue-i18n';
  import { getWeatherState, reloadWeather, WeatherStateResult } from '@/api/weather';
  import WeatherQuickTab from './quickTab.vue';
  import WeatherRegionTab from './regionTab.vue';
  import WeatherSeasonWeightTab from './seasonWeightTab.vue';
  import WeatherMapRegionTab from './mapRegionTab.vue';
  import WeatherOverrideTab from './overrideTab.vue';
  import WeatherTimingTab from './timingTab.vue';
  import WeatherIntensityTab from './intensityTab.vue';
  import WeatherClimateTab from './climateTab.vue';
  import WeatherElementTab from './elementTab.vue';
  import WeatherBehaviorTab from './behaviorTab.vue';

  const { t } = useI18n();
  const state = ref<WeatherStateResult | null>(null);
  const stateLoading = ref(false);
  const reloading = ref(false);

  const workspace = ref<'live' | 'rules' | 'advanced'>('live');
  const liveSub = ref<'quick' | 'intensity' | 'element'>('quick');
  const rulesSub = ref<'behavior' | 'climate'>('behavior');
  const advSub = ref<'timing' | 'override' | 'region' | 'seasonWeight' | 'mapRegion'>('timing');

  const onWorkspaceChange = (key: string | number) => {
    workspace.value = String(key) as 'live' | 'rules' | 'advanced';
  };

  const refreshState = async () => {
    stateLoading.value = true;
    try {
      const { data } = await getWeatherState();
      state.value = data;
    } finally {
      stateLoading.value = false;
    }
  };

  const reloadClick = async () => {
    reloading.value = true;
    try {
      await reloadWeather();
      Message.success(t('weather.message.reloadSuccess'));
      await refreshState();
    } finally {
      reloading.value = false;
    }
  };

  let timer: number | undefined;
  onMounted(() => {
    refreshState();
    timer = window.setInterval(refreshState, 10000);
  });
  onUnmounted(() => {
    if (timer !== undefined) window.clearInterval(timer);
  });
</script>

<script lang="ts">
  export default {
    name: 'Weather',
  };
</script>

<style scoped lang="less">
  .status-bar {
    display: flex;
    justify-content: space-between;
    align-items: center;
    flex-wrap: wrap;
    gap: 8px;
    margin-bottom: 14px;
    padding: 10px 14px;
    border-radius: 6px;
    background: var(--color-fill-2);
  }

  .sub-bar {
    margin-bottom: 12px;
  }
</style>
