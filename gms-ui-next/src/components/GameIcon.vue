<template>
  <svg class="game-icon" aria-hidden="true" viewBox="0 0 24 24" width="28" stroke="#533c39" stroke-width="1.25"
    stroke-linejoin="round" stroke-linecap="round">
    <ellipse cx="12" cy="21.4" rx="9" ry="1.5" fill="#233654" opacity=".17" stroke="none"/>
    <g v-if="kind === 'bag'">
      <path fill="#ac6738" d="M4 12V8q0-3 3-3h10q3 0 3 4v11l-3 1H6l-2-2z"/>
      <path fill="#ffb243" d="M2 12h4v7H2zm16 0h4v7h-4zM7 13h10v6H7Z"/>
      <path fill="#eb7346" d="M5 5h14l1 1v5l-3 2H7l-3-2V6Z"/>
      <path fill="#ffd267" d="M9 5V2h6v3M10 10h4v5h-4z"/>
      <path d="M6 7h11M9 16h3" stroke="#fff4b2"/>
    </g>
    <g v-else-if="kind === 'helm'">
      <path fill="#6b8caf" d="m3 18 1-8c1-9 15-9 16 0l1 8-4 3-2-7H9l-2 7z"/>
      <path fill="#bce8ff" d="M4 11c0-10 16-10 16 0zM2 4l6 6-2 4-4-4zM22 4l-6 6 2 4 4-4z"/>
      <path fill="#ffd865" d="m12 1 3 3-2 8v5l-1 2-1-2V12L9 4Z"/>
      <path stroke="#fff" d="m6 9 2-3M11 4l1-1"/>
    </g>
    <g v-else-if="kind === 'sword'">
      <path fill="#addef9" d="m7 14 11-11 4-1-1 5-11 10Z"/>
      <path d="M10 14 20 4" stroke="#fff"/>
      <path fill="#aa6048" d="m2 19 6-6 3 3-6 6H2Z"/>
      <path fill="#ffbf2a" d="m4 9 4 1 6 6 1 4h-2l-9-9ZM1 19h4v4H1Z"/>
      <circle cx="9.5" cy="14.5" r="2.2" fill="#69dbde"/>
    </g>
    <g v-else-if="kind === 'coin'">
      <circle cx="12" cy="12" r="10" fill="#d68217"/>
      <circle cx="11" cy="11" r="9" fill="#ffe854"/>
      <circle cx="11" cy="11" r="6.2" fill="#ffbb20" stroke="#be6912"/>
      <path d="M5 8Q7 4 12 4" stroke="white"/>
      <path d="M8 14V9l3 3 3-3v5" stroke="#94491a" stroke-width="1.6"/>
      <path d="m19 1 1 3 3 1-3 1-1 3-1-3-3-1 3-1z" fill="#fff" stroke="#ffbd12" stroke-width=".75"/>
    </g>
    <g v-else-if="kind === 'gift'">
      <path fill="#dd4646" d="M4 9h16v12H4z"/>
      <path fill="#ff7370" d="M2 7h20v5H2z"/>
      <path fill="#ffde44" d="M10 7h4v14h-4zm2 0C0 9 4-4 12 7c7-11 12 2 0 0Z"/>
      <path stroke="white" d="M4 9h4M6 14v3M12 9v3"/>
    </g>
    <g v-else-if="kind === 'chest'">
      <path fill="#9b4e2d" d="M2 11V7l3-3h14l3 3v4l-1 9H3Z"/>
      <path d="M2 11h20M5 16h14"/>
      <path fill="#ffc743" d="M5 5h3v15H5zM16 5h3v15h-3zM2 10h20v3H2z"/>
      <path d="M10 10h4v5h-4Z" fill="#ffdc66"/>
      <path stroke="#fff7b1" d="M9 6h5M4 11h3"/>
    </g>
    <g v-else-if="kind === 'map'">
      <path fill="#fff4bf" d="m2 5 7-2 6 3 7-2v15l-7 2-6-3-7 2Z"/>
      <path fill="#83cd74" stroke="#599c69" d="m4 7 4-2v5l-4 1zm12 8 4-3v5l-4 2Z"/>
      <path stroke="#dfb977" d="M9 4v13M15 7v13"/>
      <path stroke="#c82d32" stroke-width="1.8" d="m15 8 3 3m-3 0 3-3M5 16l1-1m3-1h1m2-1 1-1"/>
    </g>
    <g v-else-if="kind === 'book'">
      <path fill="#356cbb" d="M4 5 8 2h12v17l-4 3H4Z"/>
      <path fill="#fff0bf" d="M5 5 8 2h12l-4 3Z"/>
      <path fill="#61b4ea" d="M4 5h12v17H4Z"/>
      <path d="M7 6v15M16 5v17"/>
      <path fill="#ffd34c" d="m11.5 8 3 4-3 4-3-4Z"/>
      <path stroke="white" d="M9 7h4"/>
    </g>
    <g v-else-if="kind === 'scroll'">
      <path fill="#ffe4a1" d="M4 3h15l2 2v3h-3v11l-2 2H4l-2-2v-2h3V6Z"/>
      <path fill="#efac61" d="M5 6H3q-1-4 3-4h13q-2 1-1 4ZM2 17h13l1 4H5l-3-2Z"/>
      <path d="M8 9h7m-7 3h5m-5 2h3" stroke="#ab6239"/>
      <path fill="#db4536" d="m16 17-1 5 3-2 3 2-1-5Z"/>
      <circle cx="18" cy="15" r="3.5" fill="#ff6452"/>
    </g>
    <g v-else-if="kind === 'potion'">
      <path fill="#dfffff" d="M8 5h8v5c9 6 5 12-4 12S-1 16 8 10Z"/>
      <path d="M6 13h12q5 7-6 7t-6-7Z" fill="#ff6080" stroke="#c63b65"/>
      <path fill="#e79645" d="M8 2h8v4H8Z"/><path stroke="#fff" d="m8 14-1 2m2 1h1"/>
    </g>
    <g v-else>
      <path d="m12 1 3 7 8 1-6 5 2 8-7-4-7 4 2-8-6-5 8-1Z" fill="#ffc42b"/>
      <path fill="#ffef77" stroke="none" d="m12 4 2 5 5 1-7 3-5 6 2-6-5-3 6-1Z"/>
      <path d="M10 10 12 6" stroke="white" stroke-width="2"/>
    </g>
  </svg>
</template>
<script setup lang="ts">
defineProps<{ kind: string }>()
</script>
<style scoped>
.game-icon { flex: 0 0 auto; aspect-ratio: 1; vertical-align: middle; filter: drop-shadow(0 1px 0 #fff8); }
</style>
