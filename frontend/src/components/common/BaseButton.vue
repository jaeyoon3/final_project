<script setup>
defineProps({ type: { type: String, default: 'button' }, primary: Boolean })
</script>

<template>
  <button :type="type" class="btn" :class="{ primary }"><slot/></button>
</template>
