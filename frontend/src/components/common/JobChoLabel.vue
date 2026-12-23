<template>
  <span class="jobcho">JOB초(草)<svg class="blades" viewBox="0 0 36 25" fill="currentColor" aria-hidden="true" focusable="false">
    <path class="back" d="M12 23Q10 13 3 9Q12 10 16 21Q14 11 17 5Q16 13 19 23Z"/>
    <path class="right" d="M18 23Q24 8 34 7Q26 12 23 23ZM24 23Q28 16 35 16Q30 18 28 23Z"/>
    <path class="near" d="M15 23C15 14 12 6 8 2C16 6 19 14 19 19C20 10 24 5 29 2C24 8 22 14 21 23Z"/>
    <path class="short" d="M8 23Q6 18 1 15Q9 16 12 23Z"/>
  </svg></span>
</template>
<style scoped>
.jobcho{white-space:nowrap}
.blades{display:inline-block;vertical-align:-.14em;margin-inline-start:.22em;width:1.56em;height:1.12em;color:var(--accent);overflow:visible;pointer-events:none}
.back{opacity:.55}
.right{opacity:.78}
.short{opacity:.7}
@media(prefers-reduced-motion:no-preference){
  .blades path{transform-origin:50% 100%;transform-box:fill-box;animation:breeze 4.8s ease-in-out infinite}
  .blades .back{animation-delay:-.75s;animation-duration:5.2s}
  .blades .right{animation-delay:-.32s}
  .blades .short{animation-delay:-1s;animation-duration:5.6s}
  @keyframes breeze{
    0%,100%{transform:skewX(4deg)}
    34%{transform:skewX(-9deg)}
    52%{transform:skewX(-3deg)}
    69%{transform:skewX(-6deg)}
  }
}
</style>
