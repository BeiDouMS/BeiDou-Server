import axios from 'axios';

/**
 * 元素属性伤害系统热配置 API — 对接 org.gms.controller.ElementalConfigController（/elemental/v1/**）。
 *
 * 信封说明（见 src/api/interceptor.ts）：
 * - POST body 会被拦截器自动包成 { requestId, data }，正好命中后端 SubmitBody<T>。
 * - 值与键均为字符串，与后端 ResultBody<Map<String, String>> 一致。
 */

/** GET /elemental/v1/config 与 POST /elemental/v1/config 的配置映射（键为 config_code）。 */
export type ElementalConfigMap = Record<string, string>;

/** 读取元素系统热配置（game_config 中 type='elemental'、subType='system'）。 */
export function getElementalConfig() {
  return axios.get<ElementalConfigMap>('/elemental/v1/config');
}

/** 热更新元素系统配置（写 game_config 并即时重载）。 */
export function updateElementalConfig(data: ElementalConfigMap) {
  return axios.post<ElementalConfigMap>('/elemental/v1/config', data);
}
