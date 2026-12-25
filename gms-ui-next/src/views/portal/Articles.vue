<script setup lang="ts">
import { ref, watch } from 'vue'
import { articles, failure, type Article, type PlayerError } from './api'
import { usePlayerText } from './liveText'
import GameIcon from '@maple/components/GameIcon.vue'

const { t, locale } = usePlayerText()
const tabs = ['news', 'play', 'guide'] as const
const active = ref<typeof tabs[number]>('news')
const revision = ref(0)
const posts = ref<Article[]>([])
const error = ref<PlayerError>()
const busy = ref(false)
watch([active, locale, revision], async ([section, lang], _, clean) => {
  const controller = new AbortController()
  clean(() => controller.abort())
  busy.value = true
  error.value = undefined
  posts.value = []
  try {
    const result = await articles(section === 'news' ? 'notice' : section, lang, controller.signal)
    if (!Array.isArray(result)) throw new Error()
    if (!controller.signal.aborted) posts.value = result
  } catch (e) {
    if (!controller.signal.aborted) error.value = failure(e)
  } finally {
    if (!controller.signal.aborted) busy.value = false
  }
}, { immediate: true })
</script>

<template>
  <section class="articles">
    <el-tabs v-model="active">
      <el-tab-pane v-for="tab in tabs" :name="tab" :key="tab" :label="t(tab)" />
    </el-tabs>
    <div class="posts">
      <p v-if="busy">{{ t('loading') }}</p>
      <p v-else-if="error" role="alert">{{ t(error.key) }} <el-button link type="primary" @click="revision++">{{ t('retry') }}</el-button></p>
      <p v-else-if="!posts.length">{{ t('noArticles') }}</p>
      <details v-for="(post, index) in posts" :key="post.id" :open="index === 0">
        <summary><GameIcon :kind="active === 'news' ? 'scroll' : active === 'play' ? 'map' : 'book'" width="23" />
          {{ post.title }} <small>{{ post.updatedAt?.slice(0, 10) }}</small>
        </summary>
        <p>{{ post.body }}</p>
      </details>
    </div>
  </section>
</template>
<style scoped>
.articles { min-width: 0; text-align: left; font-size: 13px; }
.articles :deep(.el-tabs__header) { margin-bottom: 6px; }
.posts { min-height: 62px; max-height: min(30vh, 300px); overflow: auto; overflow-wrap: anywhere; }
details + details { border-top: 1px solid var(--line); }
summary { cursor: pointer; font-weight: 600; padding: 5px 2px; }
summary .game-icon { width: 19px; vertical-align: middle; }
summary small { display: inline-block; margin-left: 4px; font-weight: normal; font-size: 12px; color: var(--muted); }
p { margin: 1px 2px 7px; color: var(--muted); line-height: 1.6; white-space: pre-wrap; }
</style>
