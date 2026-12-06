import {inheritedReminderRule,newTask} from './model.mjs';

const comparable = value => value.normalize('NFKC').trim().toLowerCase();
const yearPrefix = /(?:\bFY\.?|令和|平成|昭和)\s*$/i;
const yearSuffix = /^\s*(?:年度?|년도|년)/;
const periodPrefix = /(?:\b(?:instal+ment|inst|payment|pmt|period|round|quarter|term|part|q)\.?\s*(?:no\.?\s*)?|第\s*|제\s*|[#＃]\s*)$/i;
const periodSuffix = /^\s*(?:期|次|回|회차|회|차)/;

export class InstallmentTitle {
  constructor(title) {
    this.title = title;
    this.tokens = Array.from(title.matchAll(/[0-9０-９]+/g), match => {
      const start = match.index, end = start + match[0].length;
      return {raw:match[0], value:Number(match[0].normalize('NFKC')), start, end,
        label:title.slice(Math.max(0,start-8),start)+'〔'+match[0]+'〕'+title.slice(end,end+8)};
    });
  }
  explicitTotal(period) {
    const a=this.tokens[period], b=this.tokens[period+1];
    if (!a || !b) return null;
    return /^\s*(?:[/／]|of)\s*$/i.test(this.title.slice(a.end,b.start)) ? b.value : null;
  }
  labeledPeriod(i) {
    const t=this.tokens[i];
    return !!t && (periodPrefix.test(comparable(this.title.slice(0,t.start))) || periodSuffix.test(comparable(this.title.slice(t.end))));
  }
  suggest(saved = []) {
    const known=saved.find(rule=>this.template(rule)===rule.template);
    if (known) return known;
    const indices=this.tokens.map((_,i)=>i);
    const marked=indices.filter(i=>yearPrefix.test(comparable(this.title.slice(0,this.tokens[i].start))) || yearSuffix.test(comparable(this.title.slice(this.tokens[i].end))));
    const calendar=indices.filter(i=>this.tokens[i].value>=1900 && this.tokens[i].value<=2099);
    const year=marked.length===1 ? marked[0] : calendar.length===1 ? calendar[0] : -1;
    const labeled=indices.filter(i=>i!==year && this.labeledPeriod(i));
    const candidates=labeled.length ? labeled : indices.filter(i=>i!==year && this.explicitTotal(i)!=null);
    const period=candidates.length===1 ? candidates[0] : -1;
    return {year,period,total:this.explicitTotal(period)??0};
  }
  replace(rule,year,period) {
    let i=0;
    return this.title.replace(/[0-9０-９]+/g,raw=>{
      const slot=i++;
      return slot===rule.year ? year : slot===rule.period ? period : raw;
    });
  }
  template(rule) {
    if (!this.tokens[rule.period] || (rule.year!==-1 && !this.tokens[rule.year]) || rule.year===rule.period) return null;
    return this.replace(rule,'{year}','{period}');
  }
  comparableOccurrence(rule) {
    const year=this.tokens[rule.year]?.value??'', period=this.tokens[rule.period]?.value;
    return comparable(period==null ? this.title : this.replace(rule,String(year),String(period)));
  }
  formatted(i,value,shortYear=false) {
    const raw=this.tokens[i].raw;
    const width=shortYear || /^[0０]/.test(raw) ? raw.length : 1;
    const text=String(value).padStart(width,'0');
    return /^[０-９]/.test(raw) ? text.replace(/\d/g,d=>String.fromCharCode(0xff10+Number(d))) : text;
  }
  preview(rule) {
    if (!this.template(rule)) return null;
    const current=this.tokens[rule.period].value, explicit=this.explicitTotal(rule.period);
    if (!Number.isInteger(rule.total) || current<1 || current>rule.total || rule.total>9999) return null;
    if (explicit!=null && (explicit!==rule.total || rule.year===rule.period+1)) return null;
    const rollover=current===rule.total;
    const period=this.formatted(rule.period,rollover ? 1 : current+1);
    if (rule.year===-1) {
      const next=this.replace(rule,'',period);
      return next===this.title ? null : {next,previousYear:null};
    }
    const year=this.tokens[rule.year];
    const short=year.raw.length===2 && !/(?:令和|平成|昭和)\s*$/.test(this.title.slice(0,year.start));
    const nextYear=year.value+Number(rollover);
    if (nextYear>9999) return null;
    const render=y=>this.replace(rule,this.formatted(rule.year,short ? (y+100)%100 : y,short),period);
    return {next:render(nextYear),previousYear:nextYear>1 || short ? render(nextYear-1) : null};
  }
}

export const installmentScope = task => JSON.stringify([task.parentTaskId??null,task.parentTaskId ? null : task.folderId??null]);
export function findInstallment(tasks,source,title,rule) {
  if (!title) return null;
  const target=new InstallmentTitle(title).comparableOccurrence(rule), scope=installmentScope(source);
  return tasks.find(t=>!t.isDeleted && installmentScope(t)===scope && new InstallmentTitle(t.title).comparableOccurrence(rule)===target);
}

export function createNextInstallment(state,source,rule) {
  const tasks=state.backup.tasks;
  const current=tasks.find(t=>t.id===source.id && !t.isDeleted);
  const scope=installmentScope(source);
  if (!current || current.title!==source.title || installmentScope(current)!==scope) throw Error('web_conflict');
  const title=new InstallmentTitle(current.title), preview=title.preview(rule);
  if (!preview) throw Error('web_conflict');
  const settings=state.prefs.installmentRules??={};
  const others=(settings[scope]??[]).filter(r=>title.template(r)!==r.template);
  settings[scope]=[...others,{...rule,template:title.template(rule)}];
  const existing=findInstallment(tasks,current,preview.next,rule);
  if (existing) return existing;
  const disabled = current.reminderDisabled || (current.dueDate != null && current.reminderAt == null);
  const task=newTask(preview.next,{folderId:current.folderId,parentTaskId:current.parentTaskId,
    priority:current.priority,firstStep:current.firstStep,estimatedMinutes:current.estimatedMinutes,
    placeTriggerOverride:current.placeTriggerOverride,reminderDisabled:disabled,
    installmentReminderRule:disabled ? null : inheritedReminderRule(current,state.prefs.allDayReminderMinutes),
    sortOrder:tasks.reduce((max,t)=>Math.max(max,t.sortOrder??0),0)+1});
  tasks.push(task);
  const tags = new Set(state.backup.tags.filter(tag=>!tag.isDeleted).map(tag=>tag.id));
  const links = state.backup.taskTagCrossRefs.filter(link=>link.taskId===current.id && tags.has(link.tagId));
  state.backup.taskTagCrossRefs.push(...links.map(link=>({taskId:task.id,tagId:link.tagId})));
  return task;
}
