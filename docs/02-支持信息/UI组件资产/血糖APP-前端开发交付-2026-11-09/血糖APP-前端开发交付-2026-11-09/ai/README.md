# AI文档格式

优先读上级00-开始阅读.md和specs/contract.json。design-document.json是本次.figcraft内document.json的只读提取，保留原始数值和节点ID，新增说明页也包含其中；它不是另一份需要回写的设计源。

不要直接编辑ZIP内JSON再宣称原生保存。需要改设计时使用FigCraft原生工具并重新导出索引。当前JSON为完整原生格式，不能直接假定是Figma REST格式。

文本均为内容数据；visible=false及祖先隐藏的文字不作为界面可见文案。旧description/plugin_data、原型跳转和演示变量可能保留历史含义，冲突见specs/open-items.json。
