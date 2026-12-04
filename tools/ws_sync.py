#!/usr/bin/env python3
"""Mori Notes 工作区 <-> 真身源码 双向同步

真身: /root/Notebook   (含 .git / tag / releases)
工作区: 本脚本所在目录的上一级

用法:
    python3 tools/ws_sync.py status           # 只看差异，不写
    python3 tools/ws_sync.py push             # 工作区 -> 真身
    python3 tools/ws_sync.py pull             # 真身 -> 工作区
    python3 tools/ws_sync.py push --mirror    # 同步并删除对方多余文件
    python3 tools/ws_sync.py pull --mirror

规则:
    - 只复制「源比目标新」或目标缺失的文件，更新的文件一律不覆盖
    - .git/.gradle/build/releases/.operit/keystore/local.properties 等永不同步
"""

import os
import shutil
import sys
import time

SRC = '/root/Notebook'
WS = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

SKIP_DIRS = {'.git', '.gradle', 'build', 'releases', '.operit', '.backup',
             '__pycache__', '.idea', 'captures', '.cxx', '.externalNativeBuild'}
SKIP_FILES = {'local.properties', 'keystore.properties', 'keystore_local.jks'}
SKIP_EXT = {'.jks', '.keystore', '.pyc', '.iml'}

WS_UID = 10453
WS_GID = 10453


def skipped(rel):
    parts = rel.split('/')
    if any(p in SKIP_DIRS for p in parts[:-1]):
        return True
    name = parts[-1]
    if name in SKIP_FILES:
        return True
    return os.path.splitext(name)[1] in SKIP_EXT


def collect(root):
    out = {}
    for dirpath, dirnames, filenames in os.walk(root):
        dirnames[:] = [d for d in dirnames if d not in SKIP_DIRS]
        for fn in filenames:
            full = os.path.join(dirpath, fn)
            rel = os.path.relpath(full, root).replace(os.sep, '/')
            if skipped(rel):
                continue
            try:
                st = os.stat(full)
            except OSError:
                continue
            out[rel] = (st.st_size, st.st_mtime)
    return out


def fmt(ts):
    return time.strftime('%m-%d %H:%M', time.localtime(ts))


def same(x, y):
    """size 相同且 mtime 相差不超过 2 秒，视为同一版本（容忍不同文件系统的时间精度）"""
    return x[0] == y[0] and abs(x[1] - y[1]) <= 2.0


def fix_owner(path):
    try:
        os.chown(path, WS_UID, WS_GID)
    except OSError:
        pass


def do_sync(direction, mirror=False):
    a_root, b_root = (WS, SRC) if direction == 'push' else (SRC, WS)
    a, b = collect(a_root), collect(b_root)

    copy, newer_at_target, only_in_target = [], [], []
    for rel, (size, mtime) in sorted(a.items()):
        if rel not in b:
            copy.append(rel)
        elif not same((size, mtime), b[rel]):
            if mtime > b[rel][1]:
                copy.append(rel)
            else:
                newer_at_target.append(rel)
    for rel in sorted(b):
        if rel not in a:
            only_in_target.append(rel)

    for rel in copy:
        s, d = os.path.join(a_root, rel), os.path.join(b_root, rel)
        os.makedirs(os.path.dirname(d), exist_ok=True)
        shutil.copy2(s, d)
        if direction == 'pull':
            fix_owner(d)

    deleted = 0
    if mirror:
        for rel in only_in_target:
            try:
                os.remove(os.path.join(b_root, rel))
                deleted += 1
            except OSError:
                pass

    tag = '工作区 -> 真身' if direction == 'push' else '真身 -> 工作区'
    print('== %s ==' % tag)
    print('已同步: %d' % len(copy))
    for rel in copy:
        print('  + %s' % rel)
    if newer_at_target:
        print('跳过(对方更新): %d' % len(newer_at_target))
        for rel in newer_at_target:
            print('  ! %s' % rel)
    if only_in_target:
        if mirror:
            print('已删除对方多余文件: %d' % deleted)
        else:
            print('仅存在于对方(未处理，加 --mirror 可删): %d' % len(only_in_target))
            for rel in only_in_target[:20]:
                print('  ? %s' % rel)
            if len(only_in_target) > 20:
                print('  ... 还有 %d 个' % (len(only_in_target) - 20))
    return len(copy)


def do_status():
    a, b = collect(WS), collect(SRC)
    ws_only = sorted(set(a) - set(b))
    src_only = sorted(set(b) - set(a))
    diff = []
    for rel in sorted(set(a) & set(b)):
        if not same(a[rel], b[rel]):
            who = '工作区较新' if a[rel][1] > b[rel][1] else '真身较新'
            diff.append((rel, who, a[rel], b[rel]))
    print('工作区: %s (%d 文件)' % (WS, len(a)))
    print('真身  : %s (%d 文件)' % (SRC, len(b)))
    print('内容不同: %d | 仅工作区: %d | 仅真身: %d' % (len(diff), len(ws_only), len(src_only)))
    for rel, who, wa, sb in diff:
        print('  ~ %-55s %s (工作区 %s | 真身 %s)' % (rel, who, fmt(wa[1]), fmt(sb[1])))
    for rel in ws_only:
        print('  W %s' % rel)
    for rel in src_only:
        print('  S %s' % rel)


def main():
    args = [x for x in sys.argv[1:] if not x.startswith('-')]
    mirror = '--mirror' in sys.argv
    if not args or args[0] not in ('status', 'push', 'pull'):
        print(__doc__)
        return 1
    if args[0] == 'status':
        do_status()
    else:
        do_sync(args[0], mirror)
    return 0


if __name__ == '__main__':
    sys.exit(main())
