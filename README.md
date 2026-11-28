# Farce

本地优先的 Android 笔记应用。像 OneNote 一样按笔记本组织、选中文字就能加粗，但不联网、不登录、数据全在这台设备上。

## 功能

- **宫格首页**：顶部是「Farce + 搜索 + 设置」，下面是「最近访问」横向卡片和「笔记本」宫格
- **笔记本**：新建 / 重命名 / 删除；进入后是两列笔记宫格
- **富文本编辑**：选中文字后点 **B / I / U** 直接改样式，正文里不出现 `**` 之类的符号
- **快捷栏**：上一步 / 下一步（撤销重做）、加粗、斜体、下划线、分点、编号、附件
- **附件聚合**：一个「附件」按钮同时收图片和任意文件，显示为胶囊，点开即用系统应用打开
- **PDF 导出**：保留粗体/斜体/下划线与分页，导出后直接分享
- **背景颜色**：每篇笔记 6 种柔和底色（纸白 / 雾蓝 / 苔绿 / 米黄 / 暮粉 / 灰紫）
- **回收站**：删除进回收站，30 天清理，可恢复
- 动态取色（Android 12+）、跟随系统/浅色/深色

按需求去掉了：画笔、待办、归档、收藏、置顶、Markdown 符号。

## 技术栈

- Kotlin 2.0.21、AGP 8.5.2、Gradle 8.9
- Jetpack Compose（BOM 2024.09.03）+ Material 3
- `minSdk 26` / `targetSdk 34` / `compileSdk 34`
- 存储：不用数据库。`notes/<id>.json`、`notebooks/<id>.json`、`files/<noteId>/` 放附件

## 富文本是怎么存的

笔记正文是纯文本 + 一组样式区间：

```json
{
  "text": "今天开会记了三件事",
  "spans": [{ "s": 0, "e": 2, "b": true, "i": false, "u": false }]
}
```

编辑时用「旧文本 → 新文本」的最小差异推算编辑位置，把区间整体平移或伸缩；加样式时先按选区边界切分区间，再合并相邻同样式的段。这样既没有 Markdown 标记，也不会把格式弄丢。

## 目录

```
app/src/main/java/com/jotnotes/app/
├── MainActivity.kt            # 入口、edge-to-edge、接收分享
├── data/
│   ├── Models.kt              # Note / Notebook / TextSpan / Attachment
│   ├── Store.kt               # 文件存储、附件、回收站
│   └── SettingsStore.kt       # 外观设置
├── ui/
│   ├── App.kt                 # 主题、页面分发、Snackbar
│   ├── AppViewModel.kt        # 状态与导航
│   ├── home/HomeScreen.kt     # 宫格首页
│   ├── notebook/NotebookScreen.kt
│   ├── editor/EditorScreen.kt # 富文本编辑器与快捷栏
│   ├── search/SearchScreen.kt
│   ├── trash/TrashScreen.kt
│   ├── settings/SettingsScreen.kt
│   ├── components/Components.kt
│   └── theme/                 # 配色、字体、笔记底色
└── util/
    ├── RichText.kt            # 样式区间：切换、重映射、列表标记
    ├── PdfExport.kt           # PDF 导出、附件分享
    └── Format.kt              # 时间格式化
```

## 构建

```bash
./gradlew assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
```

也可以直接推到 GitHub：`build.yml` 每次推送自动构建，`release.yml` 用来发版（Actions → Release → Run workflow 输入版本号，或 `git tag v2.1 && git push origin v2.1`）。

## 已知取舍

- 没有画笔、待办、归档、收藏、置顶
- 1.x 的 Markdown 笔记会被读成纯文本，`**` 等符号会保留为字面字符
- 存储目录从 `jot/` 换成了 `farce/`，旧数据不会自动迁移
- 没有从 PDF/ZIP 导入
