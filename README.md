# Mori Notes

一个AI生成的 Android 笔记应用。纯 Java + Material Design 3，无第三方服务，不联网，数据完全在本地；安装包约 4.9 MB。

## 功能
- **笔记**：Markdown 编辑与查看合并为单一视图 —— 正文编辑框直接显示标题字号与加粗、粗斜体、删除线、行内代码底色、代码块等宽、列表 / 待办 / 引用符号、链接与表格竖线，标记符号淡化；标题留空自动取正文首句，支持插图、撤销与重做。
- **顶栏预览页**：撤销 / 重做右侧的眼睛图标进入整页只读预览，滚动查看渲染后的 Markdown（标题、粗斜体、删除线、行内代码、代码块、列表与待办、引用、分割线、链接、表格），可长按复制。
- **编辑工具栏**：正文下方 14 个图标按钮 —— 粗体、斜体、删除线、行内代码、代码块、标题循环、无序列表、有序列表、引用、分割线、链接、图片、当前时间、当前日期；可横向滑动，弹出键盘时整排上移到键盘上方。
- **新建模板**：空白笔记、日记、周记、会议记录、读书笔记、思维笔记，自动生成日期标题与 Markdown 骨架。
- **思维笔记**：在大纲与脑图间切换，脑图可缩放拖拽。
- **待办**：按「进行中 / 已完成」分组，勾选完成、左滑删除、一键清除已完成，返回自动保存。
- **倒数日**：卡片显示剩余或累计天数；支持公历 / 农历、按年 / 月 / 周 / 日重复、纪念日累计；到点通知提醒（多档提前天数、可重复），长按拖动排序、多选批量删除与分享，删除项可在回收站找回。
- **倒数日检索**：可按标题或备注搜索，并筛选「全部 / 今天 / 未来 7 天 / 未来 30 天」，边输边筛，无需确认；标题栏同步显示当前条件，无结果时提示换关键词。
- **时间轴**：点开卡片进入时间轴，按里程碑（365 / 180 / 100 / 30 / 14 / 7 / 3 / 1 天）与手记节点排布；手记可记录内容与地点，支持关键词筛选。
- **外观与字体**：Material Design 3、跟随系统深浅色；卡片背景可选纯色、相册图片或与应用背景一致；字体自带不占体积，可导入 ttf / otf / ttc 预览与删除，字体库支持加密 zip 导入导出。
- **隐私笔记**：不出现在列表、搜索与回收站，仅在主页下拉进入；支持数字密码或手机锁屏密码，密码以 PBKDF2 加盐哈希保存，连续输错 5 次锁定 30 秒，锁定期提示剩余秒数。
- **安全存储**：笔记、待办、倒数日与手记均以 AES-256-GCM 密文落盘，密钥由 AndroidKeyStore 生成并保管；写入采用「先写临时文件再改名」的原子方式。
- **备份与还原**：整机数据导出为单个加密 `.mori` 文件，导入时可逐项勾选要还原的内容；还原分两步提交，解包先进临时目录并预解析校验，通过后才替换现有数据，中断不会留下半套数据。
- **分享与导出**：笔记可渲染成图片（长图 / 全屏截图）保存或分享，可导出为 PDF（系统打印）；Markdown / 纯文本导出会带上标签、收藏、置顶与时间；文件统一存到 `Download/mori_notes/`。
- **接收分享**：任意应用「分享 → Mori Notes」把文字直接存成笔记；`.mori` 文件仍按备份导入处理。
- **组织与检索**：标签（可筛选、重命名、删除）、收藏、置顶；搜索支持正文与标签（`#` 开头只搜标签）；列表可按最近修改 / 创建时间 / 标题排序。
- **存储与入口**：数据默认存内部存储，可用 SAF 选择任意目录；底部导航「主页 | 待办」，左右滑动与点击双向联动。
## 兼容性说明

- 不支持导入 [TimeTrace（KIPPU_Trace）](https://github.com/KIPPUDESU/KIPPU_Trace) 导出的 `.zip` 文件。
- 本应用导出的文件也不支持导入到 [TimeTrace（KIPPU_Trace）](https://github.com/KIPPUDESU/KIPPU_Trace) 中。

> 倒数日页虽参考了 TimeTrace 的设计与交互，但数据格式与备份包结构相互独立，无法互通。

## 环境

**运行环境**

| 项目 | 值 |
| --- | --- |
| 最低系统 | Android 7.0（API 24） |
| 目标系统 | Android 17（API 37） |
| 支持范围 | Android 7.0 ~ 17 |

**构建环境**

| 项目 | 值 |
| --- | --- |
| compileSdk | 37 |
| minSdk | 24 |
| targetSdk | 37 |
| Java | 17 |
| Gradle | 9.8.2 |
| AGP | 9.5.0 |
| Build Tools | 37.0.0 |

**依赖**：appcompat 1.7.0 / recyclerview 1.3.2 / material 1.12.0 / viewpager2 1.1.0-beta02 / fragment 1.5.4 / zip4j 2.11.5

**构建命令**

```bash
gradle assembleRelease
```

输出：`app/build/outputs/apk/release/app-release.apk`

见 [CHANGELOG.md](CHANGELOG.md)。

## 鸣谢
- 倒数日页最初的设计与交互参考 [TimeTrace（KIPPU_Trace）](https://github.com/KIPPUDESU/KIPPU_Trace)，作者切符；依据 MIT License 使用，许可全文见 [LICENSE-KIPPU_Trace](LICENSE-KIPPU_Trace)。

## 许可

本项目基于 [MIT License](LICENSE) 开源，Copyright © 2026 Gardenia-Gentlemen。

倒数日页参考的 TimeTrace 部分另依其 MIT License 使用，许可全文见 [LICENSE-KIPPU_Trace](LICENSE-KIPPU_Trace)。

## 说明

不发布到应用商店，可以在 Issues 提交新增功能或者bug，不建议在2.0版本前下载。

每个版本目录包含：`*.apk`（该版正式包）与 `src/`（该版源码）

详见各目录 `SOURCE.md`。

## Releases

每个版本都在 [Releases](https://github.com/Gardenia-Gentlemen/Mori-Notes/releases) 有对应标签，附件：成品包 `mori_notes-vX.apk`、源代码 `mori_notes-vX-src.zip`，说明为该版本更新日志。
