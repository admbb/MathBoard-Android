# ADR 001 · 同轴滚动所有权
状态为采纳。宽屏侧栏与窄屏弹窗复用内容时，重复纵向滚动可导致无限高度测量失败。

- WorkspaceSheetContainer 指定外壳滚动或内容滚动，二者互斥。
- 静态表单由外壳负责，内容只提供 ColumnScope 子项。
- LazyColumn 或网格要求有界高度，由内容持有滚动状态，外壳不再 verticalScroll。
- DropdownMenu 自带滚动，内部不得嵌 verticalScroll 或无界惰性列表。
- 测试窄屏、横屏、软键盘弹出、OCR 长回复和下拉菜单，检查末项可达且无测量异常。
