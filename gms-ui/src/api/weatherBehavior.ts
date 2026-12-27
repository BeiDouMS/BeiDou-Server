import axios from 'axios';

/** 天气系统 3.0 行为、物理互动与全职业战斗倍率规则（对齐 WeatherBehaviorRuleDO）。 */
export interface WeatherBehaviorRule {
  id?: number;
  skyId: number;
  physMeleeMul: number;
  physRangedMul: number;
  windRangedDelta: number;
  mobSpeedMul: number;
  mobAggroMul: number;
  playerDmgTakenMul: number;
  expMul: number;
  dropMul: number;
  statusCode: number;
  slipScale: number;
  windScale: number;
  enabled: number;
  remark?: string;
}

export function listWeatherBehaviorRules() {
  return axios.get<WeatherBehaviorRule[]>('/weatherBehavior/v1/list');
}

export function saveWeatherBehaviorRule(data: WeatherBehaviorRule) {
  return axios.post<WeatherBehaviorRule>('/weatherBehavior/v1/save', data);
}

export function reloadWeatherBehaviorRules() {
  return axios.post('/weatherBehavior/v1/reload');
}
