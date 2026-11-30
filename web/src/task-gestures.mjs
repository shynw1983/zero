import {treeRows} from './model.mjs';

// A drop slot describes the parent and the next sibling, as in TaskListHierarchy.kt.
export function moveTask(tasks,id,parentId,beforeId,acrossFolders=true) {
  const row=tasks.find(t=>t.id===id);
  const subtree=treeRows(tasks,id), inside=new Set(subtree.map(t=>t.id));
  const parent=parentId && tasks.find(t=>t.id===parentId&&!t.isDeleted);
  const before=beforeId && tasks.find(t=>t.id===beforeId&&!t.isDeleted);
  if(!row||row.isDeleted||(parentId&&!parent)||(beforeId&&!before)||inside.has(parentId)||inside.has(beforeId))return false;
  if(before && (before.parentTaskId??null)!==(parentId??null))return false;
  const nesting = parent && row.parentTaskId !== parent.id;
  const folder = (nesting ? parent.folderId : row.folderId) ?? null;
  const peers = tasks.filter(t => !t.isDeleted && !inside.has(t.id) &&
    (t.parentTaskId ?? null) === (parentId ?? null) &&
    (parent || acrossFolders || (t.folderId ?? null) === folder))
    .sort((a,b) => a.sortOrder-b.sortOrder || a.createdAt-b.createdAt);
  const index = before ? peers.indexOf(before) : peers.length;
  if (index < 0) return false;
  peers.splice(index,0,row);
  const now = Date.now();
  if (row.parentTaskId !== (parentId ?? null)) {
    row.parentTaskId = parentId ?? null;
    row.updatedAt = now;
  }
  if (nesting) {
    for (const task of subtree) {
      if (!task.isDeleted && task.folderId !== folder) {
        task.folderId = folder;
        task.updatedAt = now;
      }
    }
  }
  peers.forEach((t,i)=>{if(t.sortOrder!==i){t.sortOrder=i;t.updatedAt=now;}});
  return true;
}

export function installTaskGestures({getState,getUi,perform,move,haptic}) {
  let gesture,scrollTime=-Infinity,blockedClickUntil=-Infinity;
  const list=()=>[...document.querySelectorAll('.listpane .taskcards [data-row]')];
  const cancel=()=>{
    if(gesture){gesture.row.style.removeProperty('transform');delete gesture.row.dataset.dragging;delete gesture.row.dataset.swiping;gesture.target?.removeAttribute('data-drop');}
    gesture=null;
  };
  document.addEventListener('scroll',e=>{if(e.target.matches?.('.listcontent'))scrollTime=performance.now();},true);
  document.addEventListener('pointerdown',e=>{
    const row=e.target.closest('.listpane .taskrow');
    if(!row||getUi().batch||getUi().page==='trash'||e.button!==0||e.isPrimary===false||performance.now()-scrollTime<150)return;
    const grip=e.target.closest('[data-task-grip]');
    if(!grip && (getState().prefs.antiMisclick==='hold' || e.target.closest('[data-action=complete]')))return;
    if(grip && getUi().sort!=='manual')return;
    gesture={row,id:row.dataset.row,grip:!!grip,pointer:e.pointerId,x:e.clientX,y:e.clientY,width:row.offsetWidth,active:false};
  });
  document.addEventListener('pointermove',e=>{
    const g=gesture;if(!g||e.pointerId!==g.pointer)return;
    const dx=e.clientX-g.x,dy=e.clientY-g.y;
    if(!g.active){
      if(Math.max(Math.abs(dx),Math.abs(dy))<8)return;
      if(!g.grip && Math.abs(dx)<Math.abs(dy)*1.25){cancel();return;}
      g.active=true;g.row.setPointerCapture(e.pointerId);
      if(g.grip){g.row.dataset.dragging='';haptic();}
    }
    if(!g.grip){
      const max=g.width*.30;
      const offset=Math.min(Math.abs(dx),max)+Math.max(Math.abs(dx)-max,0)*.35;
      g.row.style.transform=`translateX(${Math.sign(dx)*offset}px)`;
      g.row.dataset.swiping=Math.abs(dx)>=max?'full':'partial';return;
    }
    const panel=g.row.closest('.listcontent'),box=panel.getBoundingClientRect();
    if(e.clientY<box.top+32)panel.scrollTop-=12;
    if(e.clientY>box.bottom-32)panel.scrollTop+=12;
    const blocked=new Set(treeRows(getState().backup.tasks,g.id).map(t=>t.id));
    const ordered=list().filter(el=>!blocked.has(el.dataset.row));
    const next=ordered.find(el=>{const r=el.getBoundingClientRect();return e.clientY<r.y+r.height/2;});
    const target=next??ordered.at(-1),zone=next?'before':'after';
    if(g.target!==target || g.zone!==zone){g.target?.removeAttribute('data-drop');if(target){target.dataset.drop=zone;haptic();}}
    Object.assign(g,{target,zone,before:next?.dataset.row??null});
  });
  document.addEventListener('pointerup',e=>{
    const g=gesture;if(!g||e.pointerId!==g.pointer)return;
    const dx=e.clientX-g.x,rows=getState().backup.tasks,ui=getUi(),prefs=getState().prefs;
    cancel();
    if(!g.active)return;
    blockedClickUntil=performance.now()+400;
    const task=rows.find(t=>t.id===g.id);
    if(!task)return;
    if(g.grip){
      if(g.target && g.row.closest('.listcontent')?.getBoundingClientRect().bottom>=e.clientY){
        const next=rows.find(t=>t.id===g.before);
        move(g.id,next?.parentTaskId??null,g.before);
      }
      return;
    }
    if(performance.now()-scrollTime<150)return;
    if(Math.abs(dx)>=g.width*.30){
      const command=(dx>0?prefs.swipeRight:prefs.swipeLeft)??'complete';
      if(command!=='none'){haptic();perform(command,g.id);}
    }else if(Math.abs(dx)>=g.width*.16 && ui.sort==='manual' && g.row.closest('.taskcards')){
      if(dx<0 && task.parentTaskId){
        const parent=rows.find(t=>t.id===task.parentTaskId);if(parent)move(g.id,parent.parentTaskId,null);
      }else if(dx>0){
        const ordered=list(),prev=ordered[ordered.indexOf(g.row)-1];
        const above=rows.find(t=>t.id===prev?.dataset.row);
        if(!above)return;
        const parent=above.parentTaskId && (!task.parentTaskId || Number(prev.style.getPropertyValue('--depth'))>Number(g.row.style.getPropertyValue('--depth')))?above.parentTaskId:above.id;
        if(parent!==task.parentTaskId)move(g.id,parent,null);
      }
    }
  });
  document.addEventListener('pointercancel',cancel);
  window.addEventListener('blur',cancel);
  document.addEventListener('click',e=>{if(e.detail && performance.now()<blockedClickUntil && e.target.closest('.listcontent')){e.preventDefault();e.stopImmediatePropagation();}},true);
  return ()=>performance.now()-scrollTime<150||!!gesture?.active;
}
