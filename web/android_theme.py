"""Translate the design tokens used by Jetpack Compose into scoped CSS properties."""
import re


def declaration(selector, properties):
    lines = [f'  --{key}: {value};' for key, value in properties.items()]
    return selector + ' {\n' + '\n'.join(lines) + '\n}'


def android_css(directory):
    colors = (directory / 'ZeroColors.kt').read_text()
    typography = (directory / 'ZeroTypography.kt').read_text()
    dimensions = (directory / 'ZeroModifiers.kt').read_text()
    color_literals = dict(re.findall(r'val (\w+) = Color\(0xFF([0-9A-Fa-f]{6})\)', colors))
    sizes = dict(re.findall(r'val (\w+): Dp = ([\d.]+)\.dp\b', dimensions))
    tokens = {name: sizes[key] + 'px' for name, key in {
        'hairline':'HairlineWidth', 'card-radius':'CardRadius', 'small-radius':'SmallRadius',
        'pane-gutter':'PaneGutter', 'toolbar-control':'ToolbarControl', 'toolbar-inset':'ToolbarInset', 'row-height':'RowHeight',
        'capsule-radius':'CapsuleRadius', 'complete-target':'CompleteHitboxWidth', 'tree-indent':'TreeIndentPerLevel',
    }.items()}
    weights = {'Normal': 400, 'Medium': 500, 'SemiBold': 600, 'Bold': 700}
    for name in ['headlineMedium','headlineSmall','titleLarge','titleMedium','bodyLarge','bodyMedium','bodySmall','labelLarge','labelMedium','labelSmall','timerMedium','counter','dateCompact']:
        block = re.search(r'\b'+name+r'(?:\s*:\s*TextStyle)?\s*=\s*TextStyle\((.*?)\n\s*\)', typography, re.S)[1]
        size = float(re.search(r'fontSize = ([\d.]+)\.sp',block)[1])
        height = float(re.search(r'lineHeight = ([\d.]+)\.sp',block)[1])
        weight = weights[re.search(r'fontWeight = FontWeight\.(\w+)',block)[1]]
        family = 'mono' if 'ZeroMonoFontFamily' in block else 'sans'
        tokens['type-'+name] = f'{weight} {size/16:g}rem/{height/size:.4g} var(--font-{family})'
    css = [declaration(':root', tokens)]
    accents = {'slate':'SlateBlue','mono':'Monochrome','sage':'Sage','clay':'WarmClay'}
    alpha = re.search(r'alpha = if \(isDark\) ([\d.]+)f else ([\d.]+)f', colors)
    for mode, name in [('light','Light'), ('dark','Dark')]:
        surface = {role: '#'+color_literals[name+token] for role, token in {
            'bg':'Background','surface':'Surface','elevated':'SurfaceElevated','line':'HairlineBorder',
            'fg':'TextPrimary','secondary':'TextSecondary','muted':'TextMuted',
        }.items()}
        for priority in ['Urgent','High','Medium']:
            surface['priority-'+priority.lower()] = '#'+color_literals['Priority'+priority+name]
        surface['wash-alpha'] = f'{float(alpha[1 if mode=="dark" else 2])*100:g}%'
        for key, enum_name in accents.items():
            block = re.search(r'\b'+enum_name+r'\(\s*darkColor(.*?)labelRes', colors,re.S)[0]
            for prop, field in [(key, mode+'Color'),('on-'+key, 'on'+name+'Accent')]:
                surface[prop] = '#'+re.search(r'\b'+field+r' = Color\(0xFF([A-F0-9]{6})\)',block)[1]
        selector = f'[data-palette="{mode}"], :root[data-theme="{mode}"]'
        if mode == 'dark':
            selector += ', :root:not([data-theme])'
        css.append(declaration(selector,surface))
    for key in accents:
        css.append(declaration(f'[data-accent="{key}"]', {
            'accent':f'var(--{key})', 'on-accent':f'var(--on-{key})',
            'wash':'color-mix(in srgb, var(--accent) var(--wash-alpha), transparent)',
        }))
    return '\n'.join(css)+'\n'
