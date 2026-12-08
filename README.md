# LotusGit 手机版（Lotus-Git-Mobile-Manager）

电脑版 LotusGit 的手机版：在外面用手机也能克隆、改文件、提交、推送、打 Tag、跟踪构建、回滚。
界面沿用原来的 Compose / Material 3 风格，功能整体重写（旧的插件系统已移除）。

## 功能
| 功能 | 说明 |
|---|---|
| 多账号 | 添加多个 GitHub 账号（Personal Access Token，Android Keystore 加密保存）。每个仓库用它所属账号的 Token，不会串号 |
| 在线仓库 | 列出账号下全部仓库，标注“本地存在/已登记”“本地存在”“已登记/本地缺失”“仅在线”，可克隆、登记 |
| 任意路径 | 默认放应用私有目录；也可选应用外部目录或自定义路径（授权“所有文件访问”）。克隆、登记、改路径、设置默认位置都有“选择文件夹”按钮（支持内部存储和 SD 卡） |
| 发布 | 先选版本号（回车=最新+1）→ 检查文件变化 → 提交信息 → 提交、同步、推送、打 Tag。自动构建的仓库不选版本号 |
| 分支 | 切换/新建分支；所有分支共用同一个文件夹，发布时会提醒当前分支和影响 |
| 构建状态 | 最近 8 次构建，推送后自动跟踪构建结果（可随时停止等待） |
| 下载页面 | 一键打开 Releases / Actions / 仓库主页 |
| 回滚 | 回退分支并清理所有更高版本的 Release 和 Tag（输入 ROLLBACK 版本号确认） |
| 删除 | 只删记录，或连本地文件夹一起清除（先提示未提交/未推送的内容，输入仓库名确认） |
| 文件 | 浏览、编辑文本、新建、导入文件、导入 ZIP（自动去掉外层文件夹，防 zip-slip）、查看变化和 Diff |
| 应用更新 | 沿用 GitHub Releases + SHA-256 校验，更新源 lotusVienna/Lotus-Git-Mobile-Manager |

## 两种发布方式（每个仓库单独设置）
- **自动构建**：推送即构建，不打 Tag，不选版本号（版本由工作流自己处理）。
- **打 Tag**：发布时先选版本号，推送后打 Tag 触发构建。
克隆/登记时会读取工作流自动判断，也可以在“项目设置”里改。

## 创建 Token
GitHub → Settings → Developer settings → Personal access tokens。
- Classic：勾选 `repo`、`workflow`（最省事）。
- Fine-grained：给所需仓库 Contents 读写、Actions 只读、Metadata 只读。

## 构建与发布
推送到 `main` 后由 GitHub Actions 自动构建并发布签名 APK（版本号 `2.0.<构建序号>`）。
所需的 Secrets 和签名流程与旧版相同，见 `docs/RELEASE_AND_UPDATE.md`。
签名没变，可以直接覆盖安装旧版；旧版里的“检查应用更新”也能更新到这一版。

## 已知限制
- 推送、克隆在应用里运行，不是后台服务：操作过程中不要切走应用或锁屏太久。
- 手机上的“推送冲突”只会自动做 `pull --rebase`，遇到冲突会放弃并提示到电脑上处理。
- 回滚需要 Token 有 Contents 写权限；分支受保护时会被 GitHub 拒绝（此时不会删除任何 Release 或 Tag）。
