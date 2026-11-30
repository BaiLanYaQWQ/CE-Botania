## 合并与发行

每次把一批更新合并到 `main`，都从上一个正式版递增一个补丁号（如 `1.0.1 → 1.0.2`），同步插件、CE 包、中英文 README 和更新日志，并将该提交构建的分发 ZIP 上传到 GitHub Releases，设为最新正式版。构建使用 `plugin/gradlew -p plugin releaseZip`，运行[隔离测试服验收](tools/acceptance/README.md)，发布后比对下载包与本地包的 SHA-256。本地交接文档位于 `docs/重构交接文档.md`，仓库的 `docs/` 仅跟踪按日期归档的中英文更新日志。
