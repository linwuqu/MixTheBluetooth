# MixTheBluetooth

Android 蓝牙血糖仪项目。当前开发主线是 `migratedev`（Kotlin + Compose）；`app` 是旧的 Java 版实现，保留作参考。

## 1. 模块

| 模块 | 类型 | 作用 |
|---|---|---|
| `migratedev` | Android Application | 当前 App：注册登录、设备连接、CGM 缓存读取、贴片绑定、数据上传 |
| `app` | Android Application（Java） | 旧版 App `com.hc.mixthebluetooth`，作为行为和协议参考，不再加新功能 |
| `bluetoothlibrary` | Android Library | HC 蓝牙 SDK：扫描、连接、收发、MTU；`AllBluetoothManage` / `DeviceModule` |
| `scannerlibrary` | Android Library | Data Matrix 扫码：zxing-cpp + CameraX，输出原始字节 |
| `scanner-demo` | Android Application | 扫码库的独立演示 App |
| `basiclibrary` / `guide` | Android Library | 旧版公共库与引导页，仅 `app` 使用 |

`migratedev` 依赖 `bluetoothlibrary` 与 `scannerlibrary`，不依赖旧 `app`。

## 2. 依赖与构建

| 项 | 版本 |
|---|---|
| Android Gradle Plugin | 8.13.2 |
| Kotlin | 2.3.20 |
| compileSdk / minSdk / targetSdk | 35 / 24 / 34 |
| JVM target | 17 |
| Compose BOM | 2024.06.00 |
| Navigation Compose / Lifecycle | 2.9.8 / 2.9.0 |
| SQLDelight | 2.3.2 |
| Tink / Okio | 1.23.0 / 3.17.0 |
| Retrofit / OkHttp | 2.11.0 / 4.12.0 |
| Timber | 5.0.1 |
| zxing-cpp / CameraX | 3.1.1 / 1.5.3 |

```bash
# 构建当前 App
./gradlew :migratedev:assembleDebug

# 单元测试
./gradlew :migratedev:testDebugUnitTest

# 扫码演示
./gradlew :scanner-demo:assembleDebug
```

后端地址默认 `http://100.102.150.19:8080/`，构建时可覆盖：

```bash
./gradlew :migratedev:assembleDebug -PMIGRATEDEV_API_BASE_URL=http://<host>:<port>/
```

旧 `app` 的 API 配置在 `app/config/env.*.properties`，与 `migratedev` 不共用。

## 3. 分层：扩展 MVVM

`migratedev` 在 MVVM 上拆成四段，状态机不碰 IO，UI 不碰业务：

```text
UI（Compose Route / Screen）
  │ Intent                    ▲ UiState
  ▼                           │
Translation（ViewModel）───────┘
  │ dispatch                  ▲ report
  ▼                           │
Orchestrator（effect 循环）◄──► DecisionCore（纯 reduce）
  │ effect
  ▼
Port（业务契约）→ PortAdapter（Auth / Connection / Cgm / Upload / Patch）
  │
  ▼
能力：AndroidLocalPort（KV/SQL/文件）、AndroidBluetoothPort、OkHttpRemote、scannerlibrary
```

- **DecisionCore**：`reduce(state, event) -> Transition(state, effects)`，纯函数，不读时钟、不碰数据库。
- **Orchestrator**：执行 effect、把结果转回 event；`WorkflowOrchestrator` 是通用循环，`RootWorkflow` 是根编排器。
- **Translation**：把 UI Intent 翻译成事件，把状态翻译成 `UiState`；每个业务域一个 ViewModel。
- **Port / PortAdapter**：Port 只表达业务语义；Adapter 组合底层能力，底层错误在 Adapter 边界转成领域事件。
- **AppGraph**：手工 DI。能力挂载区每类能力只挂一次；业务组装区创建五个薄适配器，注入 `RootWorkflow`。

入口链路：

```text
MigrateDevApplication
  └─ AppGraph
       └─ MainActivity
            └─ AppMain(graph)
                 └─ RootWorkflow
```

## 4. 业务分支

| 域 | 职责 | 关键位置 |
|---|---|---|
| `auth` | 注册、登录、本地会话恢复、退出 | `decisioncore/auth`、`translation/auth`、`port/auth` |
| `connection` | 扫描、选设备、手动连接、重连、断开 | `decisioncore/connection`、`translation/connection`、`port/connection` |
| `cgm` | 读缓存、解析、校验、落盘、短命令 | `decisioncore/cgm`、`translation/cgm`、`port/cgm` |
| `patch` | 扫码绑定、贴片使用周期、按片归档 | `decisioncore/patch`、`translation/patch`、`port/patch` |
| `upload` | 推文件、查任务、拉结果 | `port/upload`、`CgmTranslation` 内调用 |
| `root` | 父子编排、页面切换、退出清理 | `decisioncore/root`、`orchestrator/root` |

父子关系：

- `RootWorkflow` 持有 `AuthTranslation`、`ConnectionTranslation`、`CgmTranslation`、`PatchTranslation`，各自独立 `ViewModelStore`。
- 进入 CGM 时先建 `PatchTranslation`，再建 `CgmTranslation`；Cgm 构造时拿到 `PatchGate`，两者同生共死。
- 子域通过构造时注入的 `report` 回调向 Root 上报；Root 通过 `submit(intent)` 向子域下命令。
- `upload` 不是独立 Translation，由 `CgmTranslation` 在读取完成后调用 `UploadPort`。

## 5. Root 状态与页面

```mermaid
stateDiagram-v2
    [*] --> Starting
    Starting --> StartingAuth: AppStarted
    StartingAuth --> Authenticating: AuthStarted
    Authenticating --> PreparingConnection: Authenticated
    PreparingConnection --> RunningConnection: ConnectionStarted
    RunningConnection --> RunningCgm: CgmConnected
    RunningConnection --> EndingConnection: LogoutRequested
    EndingConnection --> ClearingSession: ConnectionStopped
    ClearingSession --> ReleasingConnection: AuthSessionCleared
    ReleasingConnection --> Authenticating: ConnectionReleased
```

| 状态 | 页面 |
|---|---|
| `Starting` / `StartingAuth` / `Authenticating` / `PreparingConnection` | Auth |
| `RunningConnection` / `EndingConnection` / `ClearingSession` / `ReleasingConnection` | Connection |
| `RunningCgm` | Cgm |

导航行为：

- 登录成功进入 Connection 时，Auth 从后退栈移除。
- 连接成功进入 Cgm 时，Connection 从后退栈移除；Cgm 页返回键直接退出 App。
- 退出登录走 `EndingConnection → ClearingSession → ReleasingConnection → Authenticating`，清本地会话并释放连接。

## 6. 文档

| 入口 | 内容 |
|---|---|
| [docs/README.md](docs/README.md) | 全局文档地图与每篇状态 |
| [docs/01-需求/](docs/01-需求/) | 需求清单与需求稿 |
| [docs/02-支持信息/](docs/02-支持信息/) | 数据样例、贴片码、协议样例、调研 |
| [docs/03-实现/](docs/03-实现/) | 当前实现、架构决策、设计稿 |
| [docs/04-审计与记忆/](docs/04-审计与记忆/) | 提交账本、记忆条目、演进史、归档 |

实现文档与代码不一致时，以代码为准；需求口径以 `docs/01-需求/` 为准。
