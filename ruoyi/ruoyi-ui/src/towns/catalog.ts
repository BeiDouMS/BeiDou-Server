import village from '@maple/assets/village.webp'
import harbor from '@/assets/towns/harbor.webp'
import grove from '@/assets/towns/grove.webp'
import title from '@/assets/towns/title.mp3'
import morning from '@/assets/towns/meadow.mp3'
import tide from '@/assets/towns/harbor.mp3'
import moonlight from '@/assets/towns/grove.mp3'

// 仅登记本地资源。图片和音轨由浏览器按需获取，不从持久化数据解析 URL。
export const towns = [
  { id: 'meadow', name: '射手村', image: village, track: 'Floral Life', music: morning },
  { id: 'harbor', name: '明珠港', image: harbor, track: 'Above the Treetops', music: tide },
  { id: 'grove', name: '魔法密林', image: grove, track: 'When the Morning Comes', music: moonlight }
] as const

export const tracks = [...towns, { id: 'title', name: '登录界面', track: 'MapleStory Title', music: title }] as const
export const findTrack = (id: unknown) => tracks.find(item => item.id === id) ?? tracks[0]

export type Town = typeof towns[number]
export const findTown = (id: unknown): Town => towns.find(town => town.id === id) ?? towns[0]
