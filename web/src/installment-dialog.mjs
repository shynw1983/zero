import {tr,esc,formLabel,select,input,fmtDate} from './ui.mjs';
import {form,submit} from './dialogs.mjs';
import {InstallmentTitle,findInstallment,installmentScope} from './installments.mjs';

export function installmentSettings(task,prefs) {
  const title=new InstallmentTitle(task.title);
  const saved=prefs.installmentRules?.[installmentScope(task)]??[];
  const rule=title.suggest(saved);
  return {title,rule,saved};
}

export function installmentDialog(task,title,rule) {
  const numbers=title.tokens.map((t,i)=>[i,t.label]);
  const choices=(name,label,empty,value)=>formLabel(tr(label),select(name,[[-1,tr(empty)],...numbers],value));
  const fields=choices('year','installment_year','installment_no_year',rule.year)
    +choices('period','installment_period','installment_choose',rule.period);
  return form('installment',
    '<p>'+esc(task.title)+'</p><details '+(rule.period<0?'open':'')+'><summary>'+esc(tr('installment_fields'))+'</summary>'+fields+'</details>'+
    formLabel(tr('installment_total'),input('total',rule.total||'','text','inputmode="numeric" maxlength="4"'))+
    '<p data-series-hint></p><strong data-series-preview aria-live="polite"></strong><p data-series-history></p>'+submit('installment_create'),task.id);
}

export function readInstallment(form,title) {
  const period=Number(form.elements.period.value);
  return {year:Number(form.elements.year.value),period,total:title.explicitTotal(period)??Number(form.elements.total.value.normalize('NFKC'))};
}

export function updateInstallmentDialog(form,title,task,tasks,saved = []) {
  const rule=readInstallment(form,title), preview=title.preview(rule);
  const total=title.explicitTotal(rule.period), field=form.elements.total;
  if (!field.readOnly) field.dataset.manual=field.value;
  field.value=total??field.dataset.manual??'';
  field.readOnly=total!=null;
  // Switching away from an explicit denominator restores the user's own total.
  const activeRule=total==null ? readInstallment(form,title) : rule;
  const current=total==null ? title.preview(activeRule) : preview;
  const existing=findInstallment(tasks,task,current?.next,activeRule);
  const history=findInstallment(tasks,task,current?.previousYear,activeRule);
  const savedList=Array.isArray(saved) ? saved : [saved].filter(Boolean);
  const tpl=title.template(activeRule);
  const isSaved=savedList.some(r=>r.template===tpl && r.year===activeRule.year && r.period===activeRule.period && r.total===activeRule.total);
  form.querySelector('[data-series-hint]').textContent=tr(total!=null && !title.labeledPeriod(activeRule.period) && !isSaved?'installment_fraction':'installment_hint');
  form.querySelector('[data-series-preview]').textContent=current?.next??(field.value?tr('installment_check'):'');
  form.querySelector('[data-series-history]').textContent=history?.dueDate!=null
    ? tr('installment_history',fmtDate(history.dueDate,{year:'numeric',month:'short',day:'numeric'})) : '';
  const button=form.querySelector('[type=submit]');
  button.disabled=!current;
  button.textContent=tr(existing?'installment_open':'installment_create');
}
