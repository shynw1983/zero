const marker = /^([ \t]*[-*+][ \t]+\[)([ xX])(\](?:[ \t]+(.*))?)$/;

function noteLines(note) {
  const parts = note.split(/(\r\n|\n|\r)/);
  const lines = [];
  let fence = '';
  for (let i = 0; i < parts.length; i += 2) {
    const text = parts[i], delimiter = /^ {0,3}(\x60{3,}|~{3,})(.*)$/.exec(text);
    const opening = !fence && !!delimiter;
    if (opening) fence = delimiter[1];
    const code = !!fence;
    if (!opening && delimiter && delimiter[1].startsWith(fence) && !delimiter[2].trim()) fence = '';
    lines.push({text, end: parts[i + 1] ?? '', opening, inFence: !!fence, hit: code ? null : marker.exec(text)});
  }
  return lines;
}

export function checklist(note) {
  return noteLines(note ?? '').flatMap(({hit}, index) =>
    hit ? [{index, done: hit[2] !== ' ', label: hit[4] ?? ''}] : []);
}

export function checklistQuantity(input) {
  const hit = /^([0-9０-９]+(?:[.．][0-9０-９]+)?)[ \t　]*([\p{L}\p{M}ℓ%％]*)$/u.exec(input.trim());
  return hit ? [hit[1].normalize('NFKC'), hit[2]].filter(Boolean).join(' ') : null;
}

export function checklistLabel(text) {
  const literal = {name: text, quantity: null};
  const pos = Math.max(...['*', '＊', '×'].map(symbol => text.lastIndexOf(symbol)));
  if (pos < 1) return literal;
  const prefix = text.slice(0, pos), name = prefix.trimEnd(), word = name.split(/\s+/u).at(-1);
  if (!name || (prefix === name && (/[\p{Nd}*＊×]$/u.test(name) || word.includes('://')))) return literal;
  if (text[pos] === '×' && /^\p{Nd}+$/u.test(word)) return literal;
  const quantity = checklistQuantity(text.slice(pos + 1));
  return quantity ? {name, quantity} : literal;
}

export function uncheckedText(items) {
  return items.filter(item => !item.done).map(({label}) => {
    const {name, quantity} = checklistLabel(label);
    const separator = /\p{Nd}$/u.test(name) ? ' * ' : ' × ';
    return quantity ? name + separator + quantity : name;
  }).join('\n');
}

export function freshChecklist(items) {
  return items.map(({label}) => '- [ ] ' + label).join('\n');
}

export function appendChecklistRows(note, input) {
  const labels = input.split(/\r\n|\n|\r/).map(row => {
    const text = row.trim(), hit = marker.exec(text);
    return hit ? hit[4] : text;
  }).filter(Boolean);
  if (!labels.length) return note;
  const lines = noteLines(note), newline = lines[0].end || '\n';
  const added = labels.map(label => '- [ ] ' + label).join(newline);
  if (lines.at(-1).inFence) {
    const opening = lines.findLast(line => line.opening);
    opening.text = added + newline + opening.text;
    return lines.map(line => line.text + line.end).join('');
  }
  return note + (lines.at(-1).text ? newline : '') + added;
}

export function editChecklistRow(note, row, operation, value) {
  const lines = noteLines(note), line = lines[row.index], hit = line?.hit;
  if (!hit || (hit[4] ?? '') !== row.label || (hit[2] !== ' ') !== row.done) throw Error('web_conflict');
  switch (operation) {
    case 'toggle': line.text = hit[1] + (row.done ? ' ' : 'x') + hit[3]; break;
    case 'remove': lines.splice(row.index, 1); break;
    case 'rename': {
      const label = value.trim();
      if (!label || /[\n\r]/.test(label)) throw Error('web_conflict');
      const head = line.text.slice(0, line.text.length - (hit[4] ?? '').length);
      line.text = head + (head.endsWith(']') ? ' ' : '') + label;
      break;
    }
    case 'up':
    case 'down': {
      const rows = lines.filter(other => other.hit);
      const neighbor = rows[rows.indexOf(line) + (operation === 'up' ? -1 : 1)];
      if (neighbor) [line.text, neighbor.text] = [neighbor.text, line.text];
      break;
    }
    default: throw Error('web_conflict');
  }
  return lines.map(line => line.text + line.end).join('');
}
