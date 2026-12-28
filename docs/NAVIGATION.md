# 导航增强：设计与接入说明

目标：Samsung Notes 4.4.46.22（444622000），Galaxy Tab S11 Ultra。所有新增行为都位于可选 `O01` Morphe patch 的扩展类中，不写 Samsung 笔记数据库或手写对象。

## 1. 数据模型

| 类型 | 作用 | 测试 |
| --- | --- | --- |
| `NavigationLink` | 一条链接：源笔记/页面/归一化矩形 → 目标笔记/页面/归一化点，带 UUID 标签与创建时间 | `NavigationModelTest` |
| `NavigationLinkIndex` | 单笔记不可变索引；区域重叠时最具体（面积最小）的链接优先，面积相同取更早创建者 | `NavigationModelTest` |
| `LinkDirectory` | 跨笔记读模型；出站、反向链接、失效目标和按来源分组 | `NavigationModelTest` |
| `NavigationHistory` | 最多 100 条、带游标的不可变历史；返回/前进/分支截断 | `NavigationModelTest` |
| `KnowledgeGraph` | 按跨笔记链接聚合的笔记级有向图，权重为重数；支持 focus、Mermaid、DOT | `NavigationModelTest` |
| `JsonLite` | 严格、限深的 JSON 解析/序列化，避免宿主旧版 org.json 行为差异 | `JsonLiteTest` |
| `NavigationCodec` | 链接/历史版本化 JSON 编解码，校验格式与上限 | `NavigationModelTest` |
| `PdfToc` | PDF 目录的标题/页码/层级模型，层级规范化与目标页映射 | `PdfTocTest` |
| `OutlineTree.Region` | 大纲条目的可选归一化手写区；随重命名、移动、拖动、备份恢复保留 | `OutlineTreeTest`、`OutlineTransferTest` |

坐标约定：所有持久化坐标归一化到**页面内容区域**的 `[0,1]`；不能使用屏幕像素、缩放比例、设备密度或页面序号作为持久值。页面/笔记身份使用稳定 UUID/ID。

## 2. 编辑器入口

打开一个已保存的可编辑笔记后，点击工具栏的“笔记大纲”图标打开浮动面板，面板右上角 `⋮` 菜单提供：

- 目录与搜索
- 链接与反向链接
- 返回上一位置（存在历史时）
- 跳转历史
- 知识图谱
- 批量编辑大纲
- 开启/关闭链接点击模式
- 导出大纲备份、导出 Markdown、导入目录、撤销导入

保留原有 O01/O02/O04/O07 入口：缩略图菜单、浮动面板标题、原生长按菜单和 SAF 文件选择器。

### 套索工具

原生溢出菜单新增 `SNotePlus · 套索工具`。用户先做 Samsung 原生套索选择，再选择该菜单：

1. 读取 `ObjectManager.getSelectedObjectList()`；
2. 用 `SelectedObjectManager.isPureStrokeSelectedOnly()` 要求纯笔迹；不是纯笔迹或跨页则拒绝；
3. 用 `SpenObjectBase.getRect()`（不可用时 `getDrawnRect()`）求并集；
4. 用 `SpenWNote.getPage(index)` 的 `getWidth()/getHeight()` 归一化，页面 ID 取 `PageManager.getPageInfo(index).getPageId()`；
5. 弹出“大纲标题 / 链接 / 诊断”选择；标题由用户填写，**不做 OCR**；
6. 设为大纲标题时保存 `region`；创建链接时保存源矩形并进入目标选择器。

不修改选中对象、不替换 `dispatchTouchEvent`、不改变原生书写/套索/橡皮擦/缩放分发。

## 3. 跳转实现

### 同笔记页内/跨页

读取当前 composer 的 `PageManager`，用 `indexOf(pageId)` 和 `getPageInfo(i).getPageId()` 双重确认索引，再调用现有 `ComposerControllerManager.getScrollController().goToPage(index)`。对带目标点/手写区的跳转，延时后：

1. `ComposerViewPresenter.getDoc()` → `SpenWNote.getPage(index)`；
2. `SpenWPage.getOffset()` 与 `getWidth()/getHeight()` 把归一化点换算为内容坐标；
3. `ComposerViewPresenter.getObjectManager().getNoteZoomScroller().scrollToContentRect(RectF)` 定位。

目标页缺失时只报告“目标页面已经删除”，绝不按旧页码回退。`scrollToContentRect` 的异步时序和不存在的 API 都会被捕获；后者会提示“已跳转到目标页，但精确位置不可用”。

### 跨笔记

源链接只保存目标笔记 UUID 和页面 ID。点击后：

1. 先把目标位置写入 `snoteplus_nav_v1` 的 `pending_target`（5 分钟有效）；
2. 以当前 clone 包名启动 `Intent.ACTION_VIEW`，URI 为 `applink://com.samsung.android.app.notes/SelectNote?noteId=<uuid>`；
3. 目标笔记加载后，`onComposerReady` 检查待处理位置，匹配笔记 UUID 且未过期时在目标编辑器内执行同笔记定位，并立即消费掉该记录。

这条路径依赖目标版本的真实 deeplink 行为和 clone 中注册的 Activity；**尚未在平板上验证**。待处理位置保存在本地，5 分钟失效。

### 链接点击模式

普通模式不接管任何编辑器触摸。只有从面板菜单显式开启“链接点击模式”后，才在编辑器视图上覆盖一层半透明可点击层；`⋮` 菜单关闭面板时同时移除该层。点击时：

1. `ISpenNoteZoomScroller.convertViewPointIntoContentPoint(PointF)` 从视图坐标转内容坐标；
2. `ObjectManager.getPageIndexByXY(x,y)` 找页面；
3. 用页面 offset/宽高转换为页面内归一化点；
4. `NavigationLinkIndex.findAt(pageId,x,y)` 取最具体链接并跳转。

任一步缺少目标版本 API、点不在页面内或没有链接时只提示，不修改任何笔记数据。

## 4. 持久化

`snoteplus_outline_v1`（每个笔记的键为笔记 UUID）：

```json
[{"title":"C语言","pageId":"<stable-page-id>","level":0,"collapsed":false,
  "anchor":{"left":0.12,"top":0.20,"right":0.42,"bottom":0.31}}]
```

`anchor` 可省略；旧版客户端忽略新增字段。手写大纲标题点击时用区域中心滚动。

同一 prefs 文件的 `links:<noteId>` 键保存版本化链接：

```json
{"format":"snoteplus-links","version":1,"links":[
  {"id":"<uuid>","label":"C语言","sourceNoteId":"<uuid>","sourcePageId":"<id>",
   "sourceLeft":0.12,"sourceTop":0.20,"sourceRight":0.42,"sourceBottom":0.31,
   "targetNoteId":"<uuid>","targetPageId":"<id>","targetX":0.5,"targetY":0.2,"createdAt":0}
]}
```

`snoteplus_nav_v1`：

- `history`：`snoteplus-history` v1，最多 100 条；
- `pending_target`：一次性跨笔记待处理位置，带 `expiresAt`。

任意存储超过上限、格式错误或页面失效时，扩展 fail closed：拒绝导入/跳转并保留原数据。扩展元数据是**明文**，不写敏感内容。

## 5. PDF 目录桥

`tools/pdf_outline.py` 是桌面端补充工具，使用 `pypdf==6.21.4`，不读取 Samsung 内部文件：

```sh
python tools/pdf_outline.py extract textbook.pdf -o toc.json
python tools/pdf_outline.py apply-snoteplus exported.pdf outline.json -o exported-with-toc.pdf
python tools/pdf_outline.py apply-snoteplus exported.pdf toc.json --replace-outline -o out.pdf
```

- `extract` 产出 `snoteplus-toc` JSON（format/version/title/pageNumber/level），Android 面板“导入目录”可直接读取；
- `apply-snoteplus` 接受 `snoteplus-outline` 大纲备份或 `snoteplus-toc`，把条目写成 PDF 书签；默认保留既有书签，`--replace-outline` 先清空旧书签；
- 无法解析到页面的条目（如备份中的 `-1`）跳过并报告数量；
- 写入先落到同目录临时文件，重新用 PdfReader 验证后再原子替换，不覆盖已存在文件（除非 `--force`）。
- 映射规则是**页码**而非语义内容；笔记分页与 PDF 不一致时目标会错位，导入预览会明确警告。PDF 正文解析/OCR 和 Samsung 笔记内直接生成 PDF 不在本工具范围。

## 6. 目标版本 API 依据

来自 4.4.46.22 APK 的 DEX 符号（仅静态依据，未代替设备测试）：

- `ComposerViewPresenter.getCurrentPageIndex/getPageManager/getObjectManager/getDoc/getComposerControllerManager`
- `PageManager.getPageCountExcludedDummy/getPageInfo(int)/getPageInfo(String)/indexOf(String)`
- `PageInfo.getPageId/getPageIndex`
- `SpenWNote.getPage(int)`；页面总数通过 `PageManager.getPageCountExcludedDummy` 获取
- `SpenWPage.getWidth/getHeight/getOffset/getId`
- `ObjectManager.getSelectedObjectList/getSelectedObjectManager/getNoteZoomScroller/getPageIndexByXY`
- `SelectedObjectManager.isPureStrokeSelectedOnly/getSelectedObjectList`
- `SpenObjectBase.getRect/getDrawnRect/getPageIndex`
- `ComposerControllerManager.getScrollController`、`ScrollController.goToPage(int)`
- `ISpenNoteZoomScroller.convertViewPointIntoContentPoint(PointF)/scrollToContentRect(RectF)`
- 目标版本字符串 `applink://com.samsung.android.app.notes/SelectNote?noteId=`

`OutlinePatch.kt` 只追加对 4.4.46.22 精确类和签名的 hook；未找到的 API 在运行期被 `catch` 并提示，不影响原生流程。

## 7. 已知限制

- 设备验证：O01–O07 和 O18 导航 UI 尚未按完整检查清单在平板上验收；只有 C01 有用户报告的 7/7 设备结果。
- 没有 OCR、正文标题自动提取或原生实体目录对象；目录是扩展面板/对话框生成的动态可点击目录。
- 手写链接的源区域依赖所选笔迹的 `getRect()` 坐标语义；如果目标构建实际返回文档坐标，已加入越界启发式扣除 offset，但仍需设备校准。
- 跨笔记打开依赖 Samsung Notes 的 `applink` Activity 路由；失败时不会修改笔记，但也没有备用文件选择器。
- 知识图谱是笔记级而非页级；同笔记链接仅显示在链接列表，不出现在笔记图中。
- 所有导航扩展数据仅本机、明文、随 clone 应用数据一起被清除。

## 8. 平板最小验收清单

1. 备份测试笔记；确认原版 Samsung Notes 不受影响。
2. 创建已保存的多页测试笔记（至少 4 页），其中手写若干标题并加入大纲（含子和折叠状态）。
3. 在面板验证目录搜索、展开/折叠/批量清理、拖拽、跳转、返回历史。
4. 套索选择单页手写笔迹：检查非纯笔迹被拒绝；设为大纲标题后测试重命名、点击定位、重新进入后仍保留。
5. 从套索选区创建到本页/另一页/另一笔记的链接；开启链接点击模式后点击源区域，检查精确跳转；再测试关闭模式后原生书写/滚动/缩放正常。
6. 页面重排/插入后验证跳转仍指向原页面；删除目标页后验证提示而不回退。
7. 使用 PDF 工具抽取目录并导入；导出大纲备份，再用工具向 Samsung 导出的 PDF 加书签并核对跳转。
8. 旋转、深色模式、分屏、长按菜单、SAF 选择器、C01 封面导出和原应用回归。
