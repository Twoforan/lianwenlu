# 项目文档

按用途维护文档，避免旧方案、使用说明与当前实现混在一起。

| 要了解的内容 | 入口 |
| --- | --- |
| 应用功能、使用场景与安装 | [项目 README](../README.md) |
| Windows 写作、Android 配对、冲突处理和恢复 | [桌面与局域网同步](DESKTOP_LAN.md) |
| 已实现功能、代码入口、数据与测试对应 | [实现索引](IMPLEMENTATION.md) |
| 目录职责、开发环境、验证命令、文件存放约定 | [开发工作区说明](WORKSPACE.md) |
| 每次实际执行的验证结果及未验证范围 | [验证记录](VALIDATION.md) |
| App 内置使用说明书的维护源 | [assets/manual.txt](../app/src/main/assets/manual.txt) |
| 版本改动 | [更新日志](../CHANGELOG.md) |
| Android v5.1.6 用户更新说明 | [磨砂壁纸跟手切换、全屏阅读、系统字典与文风蒸馏](releases/v5.1.6.md) |
| v5.1.5 与 Windows 1.0.2 用户更新说明 | [大纲版本、正文写入、离线字典与书库位置](releases/v5.1.5.md) |
| v5.1.4 与 Windows 1.0.1 用户更新说明 | [平板多栏、文风重试与双端修复](releases/v5.1.4.md) |
| v5.0.0 用户更新说明 | [阅读加载、人格分批与 Agent 用量](releases/v5.0.0.md) |
| v4.9.9 用户更新说明 | [创作人格、阅读书签与生成恢复](releases/v4.9.9.md) |
| v4.9.8 用户更新说明 | [备份恢复、阶段文风与 Agent 拆书规则](releases/v4.9.8.md) |
| v4.9.7 用户更新说明 | [梗概标签标注模型与待确认弹窗](releases/v4.9.7.md) |
| v4.9.6 用户更新说明 | [下载弹窗与正文尾部参考](releases/v4.9.6.md) |
| v4.9.5 用户更新说明 | [临时文件与旧安装包清理](releases/v4.9.5.md) |
| v4.9.4 用户更新说明 | [存储管理、Agent 草稿与导出](releases/v4.9.4.md) |
| 最初需求与旧说明书 | [历史资料](archive/README.md) |
| 创作人格 V3 当前实现、调用表与手工验收路径 | [V3 实现与验收](CREATIVE_PERSONA_V3_IMPLEMENTATION.md) |
| 创作人格 V3 原始产品规格 | [V3 实施任务书](CREATIVE_PERSONA_V3_AGENT.md) |
| 原生工具调用导入的历史设计 | [AI 导入工具方案](plans/ai-import-tools.md) |

## 维护约定

- 当前行为以源码为准；功能变更时同步相关使用说明与实现索引。
- 版本号以 `app/build.gradle.kts` 为准；数据库版本与迁移以 `AppDatabase.kt` 为准，二者分别维护。
- 使用说明书只维护 `app/src/main/assets/manual.txt`。`ManualSeeder` 会读取并按章节导入它，不再维护根目录的第二份说明书。
- `plans/` 保存设计方案，并在文首标明状态；设计提案不代表已经实现。
- `archive/` 保留原始历史资料，内容不追随当前版本更新，不作为当前功能依据。
- 验证记录区分发布版本与未发布工作区；旧版本通过的测试不能直接作为当前工作区的验证结论。
