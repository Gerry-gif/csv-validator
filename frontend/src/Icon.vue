<script setup lang="ts">
const paths = {
  download: 'M12 3v12m-5-5 5 5 5-5M4 15v5h16v-5',
  back: 'M20 12H4l7-7m-7 7 7 7',
  brand: 'M20 10V5a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v13a2 2 0 0 0 2 2h5M3 9h17M9 9v11M3 14.5h6M14 17l3 3 5-6',
  shield: 'M12 2 4 5v6c0 5 4 9 8 11 4-2 8-6 8-11V5zM8.5 12l2.5 2.5 4.5-5',
  arrow: 'M4 12h16m-7-7 7 7-7 7',
  file: 'M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8zM14 2v6h6M8 12h8M8 16h8M12 12v6',
  replace: 'M4 8h16l-4-4m4 12H4l4 4',
  records: 'M8 5h12M8 12h12M8 19h12M3 5h.5M3 12h.5M3 19h.5',
  success: 'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0M7.5 12l3 3 6-6',
  error: 'M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0M12 7v6M12 16.5v.1',
  spinner: 'M22 12A10 10 0 0 0 12 2',
}

defineProps<{ name: keyof typeof paths }>()
</script>

<template>
  <svg aria-hidden="true" viewBox="0 0 24 24" width="1em" height="1em" fill="none"
    stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
    <path :d="paths[name]" />
  </svg>
</template>
