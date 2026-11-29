// Place a whole subtree at the row edge, inside a row, or at the section root.
export function moveGroup(rows,id,target,zone) {
  const byId=new Map(rows.filter(r=>!r.isDeleted).map(r=>[r.id,r]));
  const source=byId.get(id),dest=byId.get(target);
  if(!source || source===dest || (zone!=='root'&&!dest))return false;
  const parent=zone==='root'?null:zone==='inside'?dest.id:dest.parentId??null;
  for(let p=byId.get(parent);p;p=byId.get(p.parentId))if(p===source)return false;
  const siblings=[...byId.values()].filter(r=>r!==source && (r.parentId??null)===parent).sort((a,b)=>(a.sortOrder??0)-(b.sortOrder??0));
  const index=zone==='root'?0:zone==='inside'?siblings.length:siblings.indexOf(dest)+(zone==='after'?1:0);
  siblings.splice(index,0,source);source.parentId=parent;
  if(parent)byId.get(parent).isExpanded=true;
  for(const [index,row] of siblings.entries()){row.sortOrder=index;row.updatedAt=Date.now();}
  return true;
}
export function installTreeDrag(onMove) {
  let drag;
  const reset=()=>{if(drag?.target) delete drag.target.dataset.drop;drag=null;};
  document.addEventListener('pointerdown',e=>{
    const handle=e.target.closest('[data-grab]');
    if(!handle || e.button!==0)return;
    handle.setPointerCapture(e.pointerId);
    drag={type:handle.dataset.kind,id:handle.dataset.grab,x:e.clientX,y:e.clientY,active:false};
  });
  document.addEventListener('pointermove',e=>{
    if(!drag)return;
    if(!drag.active && Math.hypot(e.clientX-drag.x,e.clientY-drag.y)<5)return;
    drag.active=true;
    const target=document.elementFromPoint(e.clientX,e.clientY)?.closest('[data-droptype]');
    if(drag.target)delete drag.target.dataset.drop;
    drag.target=null;
    if(!target||target.dataset.droptype!==drag.type||target.dataset.group===drag.id)return;
    const rect=target.getBoundingClientRect(),position=(e.clientY-rect.top)/rect.height;
    const zone=target.dataset.group ? position<.25?'before':position>.75?'after':'inside' : 'root';
    drag.target=target;target.dataset.drop=zone;
    const panel=target.closest('.sidenav'),box=panel?.getBoundingClientRect();
    if(box && e.clientY<box.top+32)panel.scrollTop-=10;
    if(box && e.clientY>box.bottom-32)panel.scrollTop+=10;
  });
  document.addEventListener('pointerup',()=>{
    const target=drag?.target;
    if(target && drag.active)onMove(drag.type,drag.id,target.dataset.group,target.dataset.drop);
    reset();
  });
  document.addEventListener('pointercancel',reset);
}
