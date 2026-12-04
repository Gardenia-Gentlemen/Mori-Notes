#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""把平铺的 com.mori.notebook 拆成 data / util / widget / ui 子包。

机械迁移：
  1. 按类名映射改 package 声明并移动文件
  2. 自动补 import（含 com.mori.notebook.R）
  3. 同步 AndroidManifest 里的相对类名与布局里的自定义 View 全限定名
用法：python3 tools/refactor_packages.py [--dry]
"""
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, 'app/src/main/java/com/mori/notebook')
PKG = 'com.mori.notebook'

GROUPS = {
    'data': ['Note', 'NoteMeta', 'NoteStore', 'TimelineNote', 'TimelineNoteStore',
             'Todo', 'TodoStore', 'Countdown', 'CountdownStore', 'CountdownTime',
             'StoreFile', 'DraftStore', 'BackupSnapshot', 'MoriFile', 'MoriImporter',
             'FontImporter', 'Fonts', 'BuiltinFonts'],
    'util': ['MarkdownRenderer', 'ShareUtils', 'UndoStack', 'LunarUtil', 'ColorCodes',
             'UiPrefs', 'PrivacyPrefs', 'CountdownPrefs', 'BackgroundPrefs', 'Widgets',
             'TodoAlarm', 'ExportUtils', 'CardBg'],
    'widget': ['MindMapView', 'ColorWheelView', 'NoteWidgetProvider',
               'TodoWidgetProvider', 'TodoReceiver'],
    'ui': ['MainActivity', 'BaseActivity', 'HomeFragment', 'SettingsActivity',
           'SettingsFragment', 'NoteEditActivity', 'NoteAdapter', 'MindActivity',
           'MindAdapter', 'MindNode', 'PrivateNotesActivity', 'TrashActivity',
           'CountdownAdapter', 'CountdownEditActivity', 'CountdownFragment',
           'CountdownFullScreenActivity', 'CountdownTimelineActivity',
           'CountdownTrashActivity', 'FontsActivity', 'FontAdapter', 'FontChooser',
           'Gallery', 'CardBgPicker', 'TodoAdapter', 'TodoEditActivity', 'TodoFragment'],
}

MAP = {}
for sub, names in GROUPS.items():
    for n in names:
        MAP[n] = PKG + '.' + sub


def fqn(name):
    return MAP.get(name, PKG) + '.' + name


def migrate_java(dry):
    files = sorted(f for f in os.listdir(SRC) if f.endswith('.java'))
    cls = [f[:-5] for f in files]
    missing = [c for c in cls if c not in MAP]
    if missing:
        print('未分组（留在根包）:', ' '.join(missing))
    moved = 0
    for f in files:
        name = f[:-5]
        target = MAP.get(name, PKG)
        src_path = os.path.join(SRC, f)
        with open(src_path, encoding='utf-8') as fh:
            text = fh.read()
        if target != PKG:
            text = re.sub(r'^package [\w.]+;', 'package ' + target + ';', text, count=1, flags=re.M)
        text = re.sub(r'^import com\.mori\.notebook\.[\w.]+;\n', '', text, flags=re.M)
        body = re.sub(r'^package .*$', '', text, count=1, flags=re.M)
        need = []
        for other in cls:
            if other == name:
                continue
            if MAP.get(other, PKG) == target:
                continue
            if re.search(r'\b' + other + r'\b', body):
                need.append('import ' + fqn(other) + ';')
        if target != PKG and re.search(r'(?<![\w.])R\.', body):
            need.append('import ' + PKG + '.R;')
        if target != PKG and re.search(r'(?<![\w.])BuildConfig\.', body):
            need.append('import ' + PKG + '.BuildConfig;')
        if need:
            lines = text.split('\n')
            idx = next(i for i, l in enumerate(lines) if l.startswith('package '))
            lines[idx + 1:idx + 1] = [''] + sorted(set(need))
            text = '\n'.join(lines)
        if target != PKG:
            out_dir = os.path.normpath(os.path.join(SRC, '..', target[len(PKG) + 1:]))
            if not dry:
                os.makedirs(out_dir, exist_ok=True)
                with open(os.path.join(out_dir, f), 'w', encoding='utf-8') as fh:
                    fh.write(text)
                os.remove(src_path)
            moved += 1
            print('->', target, f)
        elif not dry:
            with open(src_path, 'w', encoding='utf-8') as fh:
                fh.write(text)
    return moved, cls


def migrate_refs(dry):
    """Manifest 相对类名 + 布局自定义 View 全限定名"""
    hits = 0
    man = os.path.join(ROOT, 'app/src/main/AndroidManifest.xml')
    with open(man, encoding='utf-8') as fh:
        text = fh.read()
    orig = text
    for name, target in MAP.items():
        text = text.replace('android:name=".' + name + '"', 'android:name="' + target + '.' + name + '"')
    if text != orig:
        hits += 1
        if not dry:
            with open(man, 'w', encoding='utf-8') as fh:
                fh.write(text)
        print('-> AndroidManifest.xml')
    res = os.path.join(ROOT, 'app/src/main/res')
    for base, _, fs in os.walk(res):
        for f in fs:
            if not f.endswith('.xml'):
                continue
            p = os.path.join(base, f)
            with open(p, encoding='utf-8') as fh:
                t = fh.read()
            o = t
            for name, target in MAP.items():
                t = t.replace('com.mori.notebook.' + name, target + '.' + name)
            if t != o:
                hits += 1
                if not dry:
                    with open(p, 'w', encoding='utf-8') as fh:
                        fh.write(t)
                print('->', os.path.relpath(p, ROOT))
    return hits


if __name__ == '__main__':
    dry = '--dry' in sys.argv
    m, cls = migrate_java(dry)
    r = migrate_refs(dry)
    print('java 迁移 %d 个，资源/清单 %d 处%s' % (m, r, '（dry）' if dry else ''))