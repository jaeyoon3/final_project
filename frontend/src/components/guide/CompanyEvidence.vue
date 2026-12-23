<script setup>
import {computed} from 'vue'
import {ArrowUpRight,BookOpenText,ScrollText} from 'lucide-vue-next'
import {parseCompanyEvidence,splitChangeDescription} from '../../domain/guide/companyEvidence.js'

const props=defineProps({quote:String})
const blocks=computed(()=>parseCompanyEvidence(props.quote).map(item=>{
  if(item.type!=='change') return item
  return {
    ...splitChangeDescription(item.description),kind:item.kind,type:item.type,
    excerpts:[
      {label:'이전',id:item.previousId,text:item.previous},
      {label:'현재',id:item.currentId,text:item.current},
    ],
  }
}))
const labels={ADDED:'같은 절에 언급 추가',CHANGED:'내용 변경',REMOVED:'같은 절에서 언급 누락',NUMBER:'수치 비교'}
const dart=id=>'https://dart.fss.or.kr/dsaf001/main.do?rcpNo='+id
</script>

<template>
  <div class="evidence">
    <template v-for="(item,i) in blocks" :key="i">
      <blockquote v-if="item.type==='text'" class="plain">{{item.text}}</blockquote>
      <article v-else-if="item.type==='sources'" class="source-card" aria-label="기업 자료 출처">
        <section v-if="item.filings.length">
          <h5><ScrollText :size="18" aria-hidden="true"/>공시 접수 <span>{{item.filings.length}}건</span></h5>
          <ul class="filings">
            <li v-for="(filing,index) in item.filings" :key="index">
              <a :href="dart(filing.id)" target="_blank" rel="noopener noreferrer"
                :aria-label="filing.date+' '+filing.title+' '+filing.id+' DART 원문 새 창'">
                <time :datetime="filing.date">{{filing.date}}</time>
                <strong>{{filing.title}}</strong>
                <span class="receipt-id">{{filing.id}}<ArrowUpRight :size="14" aria-hidden="true"/></span>
              </a>
            </li>
          </ul>
        </section>
        <section v-if="item.excerpts.length">
          <h5><BookOpenText :size="18" aria-hidden="true"/>보고서 발췌 <span>{{item.excerpts.length}}건</span></h5>
          <ul class="passages">
            <li v-for="(passage,index) in item.excerpts" :key="index">
              <div class="topic">
                <strong>{{passage.topic}}</strong>
                <a class="receipt-id" :href="dart(passage.id)" target="_blank" rel="noopener noreferrer"
                  :aria-label="passage.topic+' '+passage.id+' DART 원문 새 창'">
                  {{passage.id}}<ArrowUpRight :size="14" aria-hidden="true"/>
                </a>
              </div>
              <p v-if="passage.section" class="locator">{{passage.section}}</p>
              <blockquote>{{passage.text}}</blockquote>
            </li>
          </ul>
        </section>
      </article>
      <article v-else class="change-card">
        <div class="change-head">
          <h5>{{item.topic}}</h5>
          <span class="kind" :class="item.kind" :title="labels[item.kind]">{{item.kind}}</span>
        </div>
        <p v-if="item.summary" class="description">{{item.summary}}</p>
        <div class="excerpts">
          <div v-for="side in item.excerpts" :key="side.id">
            <div class="excerpt-head">
              <strong>{{side.label}} 발췌</strong>
              <a class="receipt-id" :href="dart(side.id)" target="_blank" rel="noopener noreferrer"
                :aria-label="side.label+' 공시 '+side.id+' DART 원문 새 창'">
                {{side.id}}<ArrowUpRight :size="13" aria-hidden="true"/>
              </a>
            </div>
            <blockquote>{{side.text}}</blockquote>
          </div>
        </div>
        <p v-if="item.section" class="locator"><BookOpenText :size="14" aria-hidden="true"/>{{item.section}}</p>
      </article>
    </template>
  </div>
</template>

<style scoped>
.evidence{container:citations / inline-size;display:grid;grid-template-columns:minmax(0,1fr);gap:12px;margin-top:12px}
.change-card,.source-card{border:1px solid var(--line);border-radius:12px}
.change-card{padding:16px}
.source-card{--inset:16px;--indent:26px}
.source-card section+section{border-top:1px solid var(--line)}
.source-card section:first-child h5{border-radius:11px 11px 0 0}
.source-card h5{
  display:flex;align-items:center;gap:8px;margin:0;padding:11px var(--inset);
  font-size:16px;font-weight:750;line-height:1.5;
  background:color-mix(in srgb,var(--tint) 45%,var(--panel));border-bottom:1px solid var(--line)
}
.source-card h5 svg,.source-card h5 span{color:var(--accent)}
.source-card h5 span{font-size:12px;font-weight:650}
.source-card ul{margin:0;padding:0 var(--inset) 0 calc(var(--inset) + var(--indent));list-style:none}
.source-card li+li{border-top:1px solid var(--line)}
.source-card strong{font-size:14px;font-weight:600;overflow-wrap:anywhere}
.filings a{color:inherit;text-decoration:none}
.filings a{display:grid;grid-template-columns:max-content minmax(0,1fr) max-content;align-items:center;gap:4px 14px;padding:10px 0}
.source-card time,.receipt-id,.locator{font-size:12px;color:var(--muted);font-variant-numeric:tabular-nums}
.receipt-id{display:inline-flex;gap:4px;align-items:center;white-space:nowrap;text-decoration:none}
.evidence a:is(:hover,:focus-visible),.filings a:is(:hover,:focus-visible) .receipt-id{color:var(--accent)}
.filings a:is(:hover,:focus-visible) strong,a.receipt-id:is(:hover,:focus-visible){text-decoration:underline;text-underline-offset:3px}
.passages li{padding:14px 0}
.topic{display:flex;align-items:center;justify-content:space-between;flex-wrap:wrap;gap:3px 10px}
.locator{line-height:1.6;margin-top:3px}
.passages blockquote{padding-left:12px;margin-top:8px;border-left:2px solid var(--accent)}
.change-head{display:grid;grid-template-columns:minmax(0,1fr) max-content;align-items:start;gap:10px}
.change-head h5{margin:0;font-size:16px;font-weight:750;line-height:1.45;word-break:keep-all;overflow-wrap:anywhere}
.kind{font-size:11px;line-height:1.6;font-weight:720;padding:2px 8px;border-radius:6px;letter-spacing:.02em}
.ADDED{color:light-dark(#08663b,#81efb1);background:light-dark(#e1f7eb,#164531)}
.CHANGED{color:light-dark(#9b4208,#ffbc7a);background:light-dark(#fff0dc,#51331c)}
.REMOVED{color:light-dark(#a3213c,#ffacb7);background:light-dark(#ffeaf0,#542833)}
.NUMBER{color:light-dark(#2558a0,#a2caff);background:light-dark(#e6f0ff,#203a5b)}
.description{font-size:14px;font-weight:500;margin-top:5px;line-height:1.6;overflow-wrap:anywhere}
.excerpts{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:10px;margin-top:12px}
.excerpts>div,.plain{background:var(--page);border-radius:8px;padding:12px}
.excerpt-head{display:flex;align-items:center;justify-content:space-between;gap:3px 8px;flex-wrap:wrap;margin-bottom:7px}
.excerpt-head strong{font-size:13px;color:var(--muted)}
.excerpts>div:last-child strong{color:var(--accent)}
.change-card .locator{display:flex;align-items:baseline;gap:6px;margin-top:10px;overflow-wrap:anywhere}
.locator svg{flex:none;align-self:flex-start;margin-top:3px}
blockquote{margin:0;white-space:pre-wrap;overflow-wrap:anywhere;font-size:13px;line-height:1.7}
@container citations (max-width:460px){
  .change-card{padding:12px}
  .source-card{--inset:12px;--indent:10px}
  .filings a{grid-template-columns:minmax(0,1fr) max-content;gap:4px 8px}
  .filings strong{grid-column:1/-1;grid-row:2}
  .passages li{padding:12px 0}
  .passages blockquote{padding-left:10px}
  .change-head{column-gap:7px}
  .kind{font-size:10px;padding-inline:6px}
  .excerpts{grid-template-columns:minmax(0,1fr);gap:8px}
}
@container citations (max-width:330px){
  .source-card{--indent:0px}
}
</style>
