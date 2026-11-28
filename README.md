# 简记 (Jot)

一个很轻的本地 Android 笔记应用，Material 3 风格，单 Activity + Jetpack Compose。

设计目标只有一句话：**打开就能写，写完全身而退，数据永远是你的。**

- 无网络权限：不联网、不上传、不统计，也不参与系统云备份
- 无账号、无引导页、无模板选择：点「新建」直接进编辑器并弹出键盘
- 全程自动保存，没有保存按钮

## 功能清单

| 需求 | 实现 |
| --- | --- |
| 极速新建 | 列表页 Extended FAB，一键进入空白编辑器并自动聚焦正文、弹出键盘 |
| 从别处捕捉 | 系统分享菜单（文本）直接变成一条新笔记 |
| 自动保存 | 输入停止 450ms 后落盘，退出页面时强制保存一次；空白新笔记离场自动丢弃 |
| 撤销 / 重做 | 编辑器工具栏，800ms 合并一次快照，最多 60 步 |
| Markdown 编辑 | 纯文本 + 轻量工具栏（标题/加粗/斜体/列表/待办/引用/行内代码/图片/标签） |
| 预览 | 自带的轻量 Markdown 渲染器；**待办可以直接在预览里勾选** |
| 图片 | 系统相册选择器插入，图片复制到应用私有目录，预览里异步解码渲染 |
| 全文搜索 | 标题 + 正文 + 标签，忽略大小写，命中高亮，输入防抖 150ms |
| 待办汇总 | 跨笔记聚合所有未完成的 `- [ ]`，可在汇总页直接勾掉 |
| 标签 | 每篇笔记多标签，编辑页可增删，列表页可点标签筛选 |
| 多选批量 | 长按进入选择模式，可批量删除 / 归档 / 加标签 |
| 归档 | 收起来但不删除，列表筛选项里可查看 |
| 置顶 / 收藏 | 两者独立开关；置顶在列表中单独分组 |
| 删除可撤销 | 删除不再弹确认框，直接进回收站并给出「撤销」Snackbar |
| 回收站 | 软删除，30 天后自动清理，可恢复或彻底删除 |
| 历史版本 | 内容变化时自动快照（最多 15 份，5 分钟节流），可预览并恢复 |
| 导出 | 单篇导出为 `.md`（系统文件选择器）、分享、一键复制文本 |
| 全量导出 | 全部笔记打包成 ZIP（每篇一个文件夹，含 Markdown 与图片） |
| 离线 | 全部数据在本地，无任何网络依赖 |
| 动态取色 | Android 12+ 跟随壁纸；可关闭 |
| 深浅色 | 跟随系统 / 浅色 / 深色 |

按需求去掉了「应用锁」。

## 技术栈

- Kotlin 2.0.21、AGP 8.5.2、Gradle 8.9
- Jetpack Compose（BOM 2024.09.03）+ Material 3
- `minSdk 26` / `targetSdk 34` / `compileSdk 34`
- 存储：**不用数据库**，一篇笔记一个 JSON 文件（原子写入：先写 `.tmp` 再 rename）
- 状态：`StateFlow` + 原子 `update {}`，磁盘写入串行化到一把 `Mutex`
- 版本：`files/jot/versions/<noteId>/<时间戳>.json`，按时间保留最近 15 份
- 图片：`files/jot/images/<noteId>/`，未被引用的图片会在 24 小时后清理
- 设置：SharedPreferences（只有外观两项）

## 目录结构

```
app/src/main/java/com/jotnotes/app/
├── MainActivity.kt              # 入口、edge-to-edge、分享意图
├── data/
│   ├── Note.kt                  # 数据模型 + JSON 序列化（snippet 懒计算）
│   ├── NoteRepository.kt        # 文件存储、回收站、归档、版本、图片、导出 ZIP
│   └── SettingsStore.kt         # 外观设置
├── ui/
│   ├── AppViewModel.kt          # 单一状态源、页面栈、带动作的消息
│   ├── JotApp.kt                # 主题、返回键、Snackbar、页面分发
│   ├── theme/Theme.kt           # M3 配色（含动态取色）与字体
│   ├── list/NotesScreen.kt      # 列表、筛选、多选模式
│   ├── editor/EditorScreen.kt   # 编辑器、撤销重做、工具栏、预览
│   ├── search/SearchScreen.kt   # 全文搜索 + 高亮
│   ├── todos/TodosScreen.kt     # 跨笔记待办汇总
│   ├── trash/TrashScreen.kt     # 回收站
│   ├── history/HistoryScreen.kt # 历史版本
│   ├── settings/SettingsScreen.kt
│   └── components/              # 卡片、对话框、Markdown 渲染
└── util/
    ├── Markdown.kt              # 极简 Markdown 解析、行内样式、待办翻转
    ├── Format.kt                # 时间格式化
    └── Export.kt                # 导出 / 分享 / 剪贴板
```

## 构建

用 Android Studio（Koala 及以上）打开根目录 `JotNote`，等待 Gradle 同步后直接运行。

命令行：

```bash
# 需要 JDK 17 + Android SDK 34
./gradlew assembleDebug      # 产物：app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease    # 已开启 R8 混淆与资源压缩（需自行配置签名）
```

仓库自带 GitHub Actions：推送到 GitHub 后会在 Actions 里自动构建 `app-debug.apk` 并作为 artifact 上传，不需要本地环境。

## 数据格式

`notes/<uuid>.json`：

```json
{
  "id": "…",
  "title": "可选，留空则用正文第一行",
  "content": "Markdown 正文",
  "createdAt": 1710000000000,
  "updatedAt": 1710000000000,
  "pinned": false,
  "favorite": false,
  "archived": false,
  "trashed": false,
  "trashedAt": 0,
  "tags": ["想法"]
}
```

因为是「一篇笔记一个文件」，即使某个文件损坏也只影响那一条；所有内容都可以直接复制出来用任何编辑器打开。

## 发版

1. 改完代码推到 `main`，[build.yml](.github/workflows/build.yml) 会跑一次构建做验证。
2. 发版任选其一：
   - **手机友好**：Actions → **Release** → Run workflow → 输入版本号（如 `1.2`）
   - 或者本地打标签：`git tag v1.2 && git push origin v1.2`
3. 几分钟后到 [Releases](../../releases) 下载 `jot-x.y-debug.apk`。

`versionName` 会随版本号注入（`-PappVersionName=`），不需要手改 `app/build.gradle.kts`。

## 已知取舍

- 没有云同步、没有协作、没有 AI：先把「写 → 找 → 不丢」做扎实
- 没有文件夹树：标签 + 置顶 + 收藏 + 归档足够，且更少决策
- 没有提醒、桌面小组件、图片 OCR、表格：这些是下一步，需要新的系统权限或依赖
- 没有从 ZIP 导入：目前只导出，换机前请保留导出的 ZIP
- Markdown 渲染器只覆盖常用语法，不做完整 CommonMark
- 单机应用，卸载即删除数据（可用「导出全部」备份）
