export default {
  'menu.game.elemental': 'Elemental System Config',

  'elemental.hint':
    'Configure elemental switch cooldown, diminishing effective power, bonus damage line, and weakness/resistance/immune-break rules. Saving writes to game_config and hot-reloads immediately with no server restart.',
  'elemental.button.reload': 'Reload',
  'elemental.button.save': 'Save Config',

  'elemental.section.basic': 'Toggles & Cooldown',
  'elemental.section.power': 'Effective Power & Resonance Formula',
  'elemental.section.combat': 'Weakness, Resistance & Immune Break',

  'elemental.field.enabled': 'Enable Elemental System',
  'elemental.field.enabled.extra':
    'When off, neither main damage nor bonus line applies elemental effects.',
  'elemental.field.secondary_line_enabled': 'Enable Bonus Damage Line',
  'elemental.field.secondary_line_enabled.extra':
    'When on, applies bonus damage = base bonus ratio × power multiplier × same-origin resonance × effectiveness.',
  'elemental.field.switch_cooldown_ms': 'Switch Cooldown (ms)',
  'elemental.field.switch_cooldown_ms.extra':
    'Cooldown in milliseconds for switching the active element.',

  'elemental.field.power_divisor': 'Power Divisor (power_divisor)',
  'elemental.field.power_divisor.extra':
    'Constant in the power formula denominator; higher values flatten gains.',
  'elemental.field.power_diminish': 'Power Diminish (power_diminish)',
  'elemental.field.power_diminish.extra':
    'Diminishing slope on effective power; higher values curb high-end gains.',
  'elemental.field.off_element_ratio': 'Off-Element Ratio (off_element_ratio)',
  'elemental.field.off_element_ratio.extra':
    'Share of non-elemental damage participating in elemental resolution.',
  'elemental.field.base_bonus_ratio': 'Base Bonus Ratio (base_bonus_ratio)',
  'elemental.field.base_bonus_ratio.extra':
    'Base main-damage ratio of the bonus line (capped at 120%).',
  'elemental.field.same_origin_bonus': 'Same-Origin Bonus (same_origin_bonus)',
  'elemental.field.same_origin_bonus.extra':
    'Extra bonus damage when the skill element matches the active element.',

  'elemental.field.weak_base_mult': 'Weakness Base Multiplier (weak_base_mult)',
  'elemental.field.weak_base_mult.extra':
    'Base weakness multiplier, added to weak bonus and capped at 1.85.',
  'elemental.field.resist_base_mult':
    'Resistance Base Multiplier (resist_base_mult)',
  'elemental.field.resist_base_mult.extra':
    'Base resistance multiplier, added to penetration and capped at 1.00.',
  'elemental.field.break_immune_pen':
    'Immune Break Penetration (break_immune_pen)',
  'elemental.field.break_immune_pen.extra':
    'Penetration threshold (or immune-break capability) required to break immunity.',
  'elemental.field.break_immune_mult':
    'Immune Break Multiplier (break_immune_mult)',
  'elemental.field.break_immune_mult.extra':
    'Damage multiplier retained after breaking immunity; otherwise immune damage is 0.',

  'elemental.preview.title': 'Live Effective Power Preview',
  'elemental.preview.formula':
    'M_power = 1 + effectivePower / (power_divisor + power_diminish × effectivePower)',
  'elemental.preview.powerUnit': 'power',
  'elemental.preview.summary': 'Examples: {powers} {powerUnit} → {bonuses}',
  'elemental.preview.row': '{power} {powerUnit} → +{bonus}%',
  'elemental.preview.disabled':
    'The elemental system is currently disabled; these bonuses are formula previews only.',

  'elemental.message.saved': 'Elemental config saved and hot-reloaded',
  'elemental.message.reloaded': 'Elemental config reloaded',
};
