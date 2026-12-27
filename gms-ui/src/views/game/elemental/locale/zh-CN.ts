export default {
  'menu.game.elemental': '元素系统热配置',

  'elemental.hint':
    '配置元素切换冷却、属强递减收益、独立追伤与克制/抗性/破免规则。保存后立即写入 game_config 并热重载，无需重启游戏服。',
  'elemental.button.reload': '重新加载',
  'elemental.button.save': '保存配置',

  'elemental.section.basic': '基础开关与冷却',
  'elemental.section.power': '属强与共鸣公式',
  'elemental.section.combat': '克制、抗性与破免',

  'elemental.field.enabled': '启用元素系统',
  'elemental.field.enabled.extra': '关闭后主伤害与独立追伤均不结算元素效果。',
  'elemental.field.secondary_line_enabled': '启用独立追伤段',
  'elemental.field.secondary_line_enabled.extra':
    '开启后按基础追伤比例 × 属强倍率 × 同源共鸣 × 克制倍率结算额外追伤。',
  'elemental.field.switch_cooldown_ms': '切换冷却 (ms)',
  'elemental.field.switch_cooldown_ms.extra':
    '左轮 / 充能切换激活元素的冷却毫秒数。',

  'elemental.field.power_divisor': '属强基数 (power_divisor)',
  'elemental.field.power_divisor.extra':
    '属强收益公式分母常数，越大收益越平缓。',
  'elemental.field.power_diminish': '属强递减系数 (power_diminish)',
  'elemental.field.power_diminish.extra':
    '属强收益递减斜率，越大高属强收益衰减越快。',
  'elemental.field.off_element_ratio': '非元素占比 (off_element_ratio)',
  'elemental.field.off_element_ratio.extra':
    '非元素伤害部分参与元素结算的占比。',
  'elemental.field.base_bonus_ratio': '基础追伤比例 (base_bonus_ratio)',
  'elemental.field.base_bonus_ratio.extra':
    '独立追伤段的主伤害基准比例（上限 120%）。',
  'elemental.field.same_origin_bonus': '同源共鸣加成 (same_origin_bonus)',
  'elemental.field.same_origin_bonus.extra':
    '技能原生元素与激活元素一致时的追伤额外加成。',

  'elemental.field.weak_base_mult': '克制基础倍率 (weak_base_mult)',
  'elemental.field.weak_base_mult.extra':
    '克制关系基础倍率，与克制加成相加后封顶 1.85。',
  'elemental.field.resist_base_mult': '抗性基础倍率 (resist_base_mult)',
  'elemental.field.resist_base_mult.extra':
    '抗性关系基础倍率，与穿透率相加后封顶 1.00。',
  'elemental.field.break_immune_pen': '破免穿透阈值 (break_immune_pen)',
  'elemental.field.break_immune_pen.extra':
    '穿透率达到该阈值（或具备破免能力）时可破免疫。',
  'elemental.field.break_immune_mult': '破免残留倍率 (break_immune_mult)',
  'elemental.field.break_immune_mult.extra':
    '成功破免后保留的伤害倍率，否则免疫伤害为 0。',

  'elemental.preview.title': '实时属强收益预览',
  'elemental.preview.formula':
    'M_power = 1 + effectivePower / (power_divisor + power_diminish × effectivePower)',
  'elemental.preview.powerUnit': '属强',
  'elemental.preview.summary': '示例：{powers} {powerUnit} → {bonuses}',
  'elemental.preview.row': '{power} {powerUnit} → +{bonus}%',
  'elemental.preview.disabled':
    '元素系统当前已关闭，实战中不结算属强加成；下方仅为公式预览。',

  'elemental.message.saved': '元素系统配置已保存并热重载',
  'elemental.message.reloaded': '已重新加载元素系统配置',
};
