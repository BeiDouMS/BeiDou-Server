<template>
  <el-dialog v-model="visible" :title="t('road')" width="min(94vw,680px)" append-to-body>
    <p>{{ t('planHint') }}</p>
    <div v-for="row in plan" :key="row.key" class="plan-row">
      <GameIcon :kind="row.icon" width="30" />
      <div><strong>{{ t(row.key) }}</strong><p>{{ t(row.key + 'Detail') }}</p>
        <code v-for="code in row.permissions" :key="code">{{ code }}</code>
      </div>
    </div>
    <template #footer><router-link class="maple-button blue" to="/portal">{{ t('enterPortal') }}</router-link></template>
  </el-dialog>
</template>
<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import GameIcon from '@maple/components/GameIcon.vue'
const visible = defineModel<boolean>({ required: true })
const plan = [
  { key: 'system', icon: 'book', permissions: ['system:user:assign', 'system:role:edit', 'system:audit:list'] },
  { key: 'support', icon: 'bag', permissions: ['game:account:list', 'game:character:query', 'game:inventory:list'] },
  { key: 'content', icon: 'scroll', permissions: ['game:content:edit', 'game:content:publish'] },
  { key: 'rewards', icon: 'gift', permissions: ['game:gift:list', 'game:cdk:list', 'game:product:list', 'game:product:edit'] },
  { key: 'payment', icon: 'coin', permissions: ['game:order:receive', 'game:order:review', 'game:order:deliver', 'game:order:reconcile'] },
  { key: 'self', icon: 'star', permissions: [] }
]
const { t } = useI18n({ useScope: 'local', messages: {
  'zh-CN': {
    road: '功能规划', enterPortal: '进入玩家中心', planHint: '通过系统管理分配岗位，服务端会核验各项操作所需的权限。',
    system: '若依基础管理', systemDetail: '负责人分配岗位，菜单按权限展示。账号和岗位变更留存审计。',
    support: '玩家服务', supportDetail: '客服可按授权查询账号、关联角色、背包和装备。玩家可自行查询本人角色资料和玩法进度。',
    content: '内容中心', contentDetail: '公告、玩法说明和攻略按草稿、审核、发布管理，编辑与审核分离。',
    rewards: '活动与权益', rewardsDetail: '运营人员可按权限管理礼包、CDK 批次，以及兑换、会员和充值商品。',
    payment: '充值与对账', paymentDetail: '线下收款与复核由不同人员执行。复核通过后离线发货，按订单状态汇总。',
    self: '玩家自助', selfDetail: '独立登录，只查看和操作本人的角色与订单。会员不授予后台权限。'
  },
  'en-US': {
    road: 'Roadmap', enterPortal: 'Enter Player Center', planHint: 'Assign roles in System. The server checks permissions for each action.',
    system: 'RuoYi foundation', systemDetail: 'Owners manage roles and menus. Account and role changes are audited.',
    support: 'Player support', supportDetail: 'Authorized staff can look up accounts, characters, inventory and gear. Players can view their own character details and progress.',
    content: 'Content', contentDetail: 'Separate editors and publishers for news, activity information and guides.',
    rewards: 'Events and benefits', rewardsDetail: 'Manage gift bags, CDK batches, exchanges, membership and top-ups with the appropriate permissions.',
    payment: 'Payments and reconciliation', paymentDetail: 'A different operator reviews offline payments. Deliver offline after approval and reconcile by status.',
    self: 'Player self-service', selfDetail: 'Separate session, own characters and orders only. Membership grants no administrative rights.'
  }
} })
</script>
<style scoped>
.plan-row { display: flex; gap: 12px; align-items: flex-start; margin-top: 12px; border-top: 1px solid var(--line); padding-top: 12px; }
p { line-height: 1.55; margin-top: 4px; }
code { display: inline-block; padding: 3px 5px; margin: 5px 5px 0 0; font-size: 12px; background: var(--soft); color: var(--accent); overflow-wrap: anywhere; }
.plan-row div { min-width: 0; }
</style>
