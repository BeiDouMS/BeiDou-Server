import { options } from './world'
export function skies(t: (zh: string, en: string) => string) {
  return options([t('晴','Clear'), t('雨','Rain'), t('雪','Snow'), t('阴','Overcast'), t('暴风雨','Storm'),
    t('暴风雪','Blizzard'), t('落叶','Leaves'), t('花瓣','Blossom'), t('沙尘暴','Sandstorm'), t('夜间','Night')])
}
