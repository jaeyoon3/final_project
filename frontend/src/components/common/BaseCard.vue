<script setup>
defineProps({ as: { type: String, default: 'section' }, embedded: Boolean })
</script>

<template>
  <component :is="as" :class="{ panel: !embedded }"><slot/></component>
</template>
