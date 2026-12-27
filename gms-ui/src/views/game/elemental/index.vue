<template>
  <div class="container">
    <Breadcrumb />
    <a-card class="general-card" :title="t('menu.game.elemental')">
      <div class="toolbar">
        <a-alert type="info" style="flex: 1">
          {{ t('elemental.hint') }}
        </a-alert>
        <a-space>
          <a-button :loading="loading" @click="reloadConfig">
            {{ t('elemental.button.reload') }}
          </a-button>
          <a-button type="primary" :loading="saving" @click="saveConfig">
            {{ t('elemental.button.save') }}
          </a-button>
        </a-space>
      </div>

      <a-form :model="form" :auto-label-width="true">
        <a-divider orientation="left">{{
          t('elemental.section.basic')
        }}</a-divider>
        <a-row :gutter="24">
          <a-col :xs="24" :md="12" :lg="8">
            <a-form-item
              :label="t('elemental.field.enabled')"
              :extra="t('elemental.field.enabled.extra')"
            >
              <a-switch v-model="form.enabled" />
            </a-form-item>
          </a-col>
          <a-col :xs="24" :md="12" :lg="8">
            <a-form-item
              :label="t('elemental.field.secondary_line_enabled')"
              :extra="t('elemental.field.secondary_line_enabled.extra')"
            >
              <a-switch v-model="form.secondary_line_enabled" />
            </a-form-item>
          </a-col>
          <a-col :xs="24" :md="12" :lg="8">
            <a-form-item
              :label="t('elemental.field.switch_cooldown_ms')"
              :extra="t('elemental.field.switch_cooldown_ms.extra')"
            >
              <a-input-number
                v-model="form.switch_cooldown_ms"
                :min="0"
                :max="600000"
                :step="100"
                :precision="0"
                style="width: 100%"
              />
            </a-form-item>
          </a-col>
        </a-row>

        <a-divider orientation="left">{{
          t('elemental.section.power')
        }}</a-divider>
        <a-row :gutter="24">
          <a-col
            v-for="field in powerFields"
            :key="field.key"
            :xs="24"
            :md="12"
            :lg="8"
          >
            <a-form-item :label="t(field.label)" :extra="t(field.extra)">
              <a-input-number
                v-model="form[field.key]"
                :min="field.min"
                :max="field.max"
                :step="field.step"
                :precision="2"
                style="width: 100%"
              />
            </a-form-item>
          </a-col>
        </a-row>

        <a-divider orientation="left">{{
          t('elemental.section.combat')
        }}</a-divider>
        <a-row :gutter="24">
          <a-col
            v-for="field in combatFields"
            :key="field.key"
            :xs="24"
            :md="12"
            :lg="8"
          >
            <a-form-item :label="t(field.label)" :extra="t(field.extra)">
              <a-input-number
                v-model="form[field.key]"
                :min="field.min"
                :max="field.max"
                :step="field.step"
                :precision="2"
                style="width: 100%"
              />
            </a-form-item>
          </a-col>
        </a-row>
      </a-form>

      <a-card
        class="preview-card"
        size="small"
        :title="t('elemental.preview.title')"
      >
        <a-alert
          v-if="!form.enabled"
          type="warning"
          style="margin-bottom: 12px"
        >
          {{ t('elemental.preview.disabled') }}
        </a-alert>
        <div class="preview-formula">
          {{ t('elemental.preview.formula') }}
        </div>
        <a-row :gutter="12">
          <a-col v-for="item in previews" :key="item.power" :xs="24" :sm="8">
            <a-statistic
              :title="
                t('elemental.preview.row', {
                  power: item.power,
                  powerUnit: t('elemental.preview.powerUnit'),
                  bonus: item.bonus.toFixed(2),
                })
              "
              :value="item.bonus"
              suffix="%"
            />
          </a-col>
        </a-row>
        <div class="preview-summary">
          {{
            t('elemental.preview.summary', {
              powers: SAMPLE_POWERS.join(' / '),
              powerUnit: t('elemental.preview.powerUnit'),
              bonuses: previews
                .map((item) => `+${item.bonus.toFixed(2)}%`)
                .join(' / '),
            })
          }}
        </div>
      </a-card>
    </a-card>
  </div>
</template>

<script lang="ts" setup>
  import { computed, onMounted, reactive, ref } from 'vue';
  import { Message } from '@arco-design/web-vue';
  import { useI18n } from 'vue-i18n';
  import {
    ElementalConfigMap,
    getElementalConfig,
    updateElementalConfig,
  } from '@/api/elemental';

  const { t } = useI18n();

  type NumberFieldKey =
    | 'switch_cooldown_ms'
    | 'power_divisor'
    | 'power_diminish'
    | 'off_element_ratio'
    | 'base_bonus_ratio'
    | 'same_origin_bonus'
    | 'weak_base_mult'
    | 'resist_base_mult'
    | 'break_immune_pen'
    | 'break_immune_mult';

  interface NumberField {
    key: NumberFieldKey;
    label: string;
    extra: string;
    min: number;
    max: number;
    step: number;
  }

  const powerFields: NumberField[] = [
    {
      key: 'power_divisor',
      label: 'elemental.field.power_divisor',
      extra: 'elemental.field.power_divisor.extra',
      min: 1,
      max: 100000,
      step: 10,
    },
    {
      key: 'power_diminish',
      label: 'elemental.field.power_diminish',
      extra: 'elemental.field.power_diminish.extra',
      min: 0,
      max: 10,
      step: 0.05,
    },
    {
      key: 'off_element_ratio',
      label: 'elemental.field.off_element_ratio',
      extra: 'elemental.field.off_element_ratio.extra',
      min: 0,
      max: 1,
      step: 0.05,
    },
    {
      key: 'base_bonus_ratio',
      label: 'elemental.field.base_bonus_ratio',
      extra: 'elemental.field.base_bonus_ratio.extra',
      min: 0,
      max: 1.2,
      step: 0.05,
    },
    {
      key: 'same_origin_bonus',
      label: 'elemental.field.same_origin_bonus',
      extra: 'elemental.field.same_origin_bonus.extra',
      min: 0,
      max: 5,
      step: 0.05,
    },
  ];

  const combatFields: NumberField[] = [
    {
      key: 'weak_base_mult',
      label: 'elemental.field.weak_base_mult',
      extra: 'elemental.field.weak_base_mult.extra',
      min: 0,
      max: 10,
      step: 0.05,
    },
    {
      key: 'resist_base_mult',
      label: 'elemental.field.resist_base_mult',
      extra: 'elemental.field.resist_base_mult.extra',
      min: 0,
      max: 1,
      step: 0.05,
    },
    {
      key: 'break_immune_pen',
      label: 'elemental.field.break_immune_pen',
      extra: 'elemental.field.break_immune_pen.extra',
      min: 0,
      max: 1,
      step: 0.05,
    },
    {
      key: 'break_immune_mult',
      label: 'elemental.field.break_immune_mult',
      extra: 'elemental.field.break_immune_mult.extra',
      min: 0,
      max: 10,
      step: 0.05,
    },
  ];

  const SAMPLE_POWERS = [50, 150, 300];

  const form = reactive({
    enabled: true,
    secondary_line_enabled: true,
    switch_cooldown_ms: 1000,
    power_divisor: 220,
    power_diminish: 0.3,
    off_element_ratio: 0.25,
    base_bonus_ratio: 0.15,
    same_origin_bonus: 0.15,
    weak_base_mult: 1.5,
    resist_base_mult: 0.5,
    break_immune_pen: 0.3,
    break_immune_mult: 0.25,
  });

  const loading = ref(false);
  const saving = ref(false);

  const asBool = (value: string | undefined, fallback: boolean) => {
    if (value === undefined) return fallback;
    return value === 'true' || value === '1';
  };

  const asNumber = (value: string | undefined, fallback: number) => {
    if (value === undefined) return fallback;
    const parsed = Number(value);
    return Number.isFinite(parsed) ? parsed : fallback;
  };

  const applyConfig = (config: ElementalConfigMap) => {
    form.enabled = asBool(config.enabled, form.enabled);
    form.secondary_line_enabled = asBool(
      config.secondary_line_enabled,
      form.secondary_line_enabled
    );
    form.switch_cooldown_ms = asNumber(
      config.switch_cooldown_ms,
      form.switch_cooldown_ms
    );
    powerFields.forEach((f) => {
      form[f.key] = asNumber(config[f.key], form[f.key]);
    });
    combatFields.forEach((f) => {
      form[f.key] = asNumber(config[f.key], form[f.key]);
    });
  };

  const loadConfig = async () => {
    loading.value = true;
    try {
      const { data } = await getElementalConfig();
      applyConfig(data || {});
    } finally {
      loading.value = false;
    }
  };

  const reloadConfig = async () => {
    await loadConfig();
    Message.success(t('elemental.message.reloaded'));
  };

  const saveConfig = async () => {
    saving.value = true;
    try {
      const payload: ElementalConfigMap = {
        enabled: String(form.enabled),
        secondary_line_enabled: String(form.secondary_line_enabled),
        switch_cooldown_ms: String(form.switch_cooldown_ms),
      };
      [...powerFields, ...combatFields].forEach((f) => {
        payload[f.key] = String(form[f.key]);
      });
      const { data } = await updateElementalConfig(payload);
      applyConfig(data || payload);
      Message.success(t('elemental.message.saved'));
    } finally {
      saving.value = false;
    }
  };

  const previews = computed(() =>
    SAMPLE_POWERS.map((power) => {
      const p = Math.max(0, power);
      const denom = form.power_divisor + form.power_diminish * p;
      const bonus = denom > 0 ? (p / denom) * 100 : 0;
      return { power, bonus };
    })
  );

  onMounted(() => loadConfig());
</script>

<script lang="ts">
  export default {
    name: 'ElementalConfig',
  };
</script>

<style scoped lang="less">
  .toolbar {
    display: flex;
    gap: 12px;
    align-items: flex-start;
    flex-wrap: wrap;
    margin-bottom: 16px;
  }

  .preview-card {
    margin-top: 8px;
  }

  .preview-formula {
    margin-bottom: 12px;
    font-family: monospace;
    color: var(--color-text-2);
  }

  .preview-summary {
    margin-top: 8px;
    color: var(--color-text-3);
  }
</style>
