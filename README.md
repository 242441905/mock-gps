# 模拟定位 · MockGps

> **本项目由 AI 编写。**
> 全部代码（Kotlin 业务逻辑、Compose 界面、构建脚本、CI 配置、文档）由
> **DeepSeek Harness (DSH) 智能体**在一次连续会话中生成并调试完成，人类仅提出需求与验收。
> 项目采用 MIT 许可，欢迎自由使用、修改、分发。

一个 Android 模拟定位工具，思路对齐开源项目 [影梭 GoGoGo](https://github.com/ZCShou/GoGoGo)：
**通过 Shizuku 或开发者选项获得模拟位置权限，向系统 LocationManager 注册 test provider，直接把坐标下发给整个系统。**

不是给单个 App 喂数据，而是在系统层面替换 `gps` / `network` / `fused` / `passive`
四个 provider 的数据源，因此任何读定位的应用拿到的都是这里下发的坐标。

---

## 界面

- **原创启动动画**：脉冲波纹 + 定位针 + 字标，1.5 秒后自然过渡到主界面
- **原创深色 UI**：深空底 `#07080C` + 电光蓝 `#5B8CFF`，全屏地图 + 浮动元素，无分页、无抽屉
- **自绘图标**：定位针、图层、星标、准星等全部用 Canvas 路径绘制，不依赖图标库
- **一体化布局**：地图、搜索、控制面板、悬浮按钮同屏共存，互不遮挡

## 功能

| 功能 | 说明 |
|---|---|
| 三图层切换 | 全球街道（Esri）/ 全球卫星（Esri）/ 高德（国内详细，GCJ-02） |
| 全球地点搜索 | Photon 地理编码（OSM 数据），免费无需 API Key，支持中文 |
| 地图选点 | 单击设当前位置，长按设移动终点 |
| 速度模拟 | 0–200 km/h 连续可调，0 = 静止瞬移，按 Haversine 距离匀速推进 |
| 位置收藏 | 保存常用坐标，一键跳转 |
| 10Hz 注入 | 覆盖 gps / network / fused / passive，四个 provider 同时下发 |
| 前台服务 | `foregroundServiceType=location`，锁屏后持续模拟 |
| 自检面板 | 查看每个 provider 的最新坐标、`isMock` 标记、授权状态、注入结果 |
| 坐标转换 | GCJ-02 ↔ WGS84 双向迭代转换，修正国内 300–600 米偏移 |

---

## 安装

### 方式一：下载 APK

前往 [Releases](https://github.com/242441905/mock-gps/releases) 下载最新 `MockGps-vX.X.apk`，直接安装。

> APK 使用 debug 签名，首次安装可能需要在系统设置里允许「安装未知来源应用」。

### 方式二：自己编译

```bash
git clone https://github.com/242441905/mock-gps.git
cd mock-gps
gradle assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

或直接推送到 GitHub，仓库内置的 Actions 会自动编译并上传 APK（见 `.github/workflows/build.yml`）。

---

## 使用说明

### 第一步：授予模拟位置权限

有两条路，选一条即可。

#### 路线 A：Shizuku（推荐，免 root）

1. 安装 [Shizuku](https://shizuku.rikka.app/)（Google Play / F-Droid / APKPure）
2. 按 Shizuku 提示启动服务（无线调试配对，或 root）
3. 打开本 App，点底部准星按钮 → 弹出 Shizuku 授权请求 → **允许**
4. 再次点击准星按钮 → App 自动执行：
   ```
   appops set com.dsh.mockgps android:mock_location allow
   ```
5. 顶部状态胶囊变为「就绪」即成功

#### 路线 B：开发者选项（手动，无需 Shizuku）

1. 设置 → 关于手机 → 连点「版本号」7 次，开启开发者选项
2. 设置 → 系统 → 开发者选项
3. 找到 **「选择模拟位置信息应用」** → 选择「模拟定位」
4. 回到 App，顶部状态胶囊变为「就绪」

### 第二步：选点

- **单击地图**：设置当前模拟位置（立即生效）
- **长按地图**：设置移动终点，从当前位置按当前速度走过去
- **搜索**：点顶部「搜索全球地点」，输入地名（中英文均可），点结果直接跳转
- **收藏**：点底部星标按钮保存当前点，之后从右侧星标列表一键跳回

### 第三步：开始模拟

1. 拖动速度条设置移动速度（0 = 静止，30 ≈ 骑车，60 ≈ 驾车）
2. 点 **「开始模拟」**
3. 打开任意需要定位的 App 验证（地图、外卖、打卡类应用）

停止：再点一次按钮（变成红色「停止」）。

### 第四步：自检（可选）

点右侧滑块图标，可查看：

- 模拟位置权限状态
- Shizuku 连接状态
- 当前注入成功的 provider 列表
- 系统里每个 provider 的最新坐标、`isMock` 标记、精度
- 目标坐标

如果某个 App 不生效，先看这里确认注入是否成功。

---

## 常见问题

### 某个 App 不认模拟位置

按顺序排查：

1. **确认注入成功**：自检面板里 `gps` 是否显示模拟坐标、`mock=是`
2. **关闭 WiFi / 蓝牙扫描**：设置 → 位置信息 → 关闭「WiFi 扫描」「蓝牙扫描」。
   这两个功能即使关了 WiFi 也会持续扫描热点反查位置，会完全绕过 mock provider
3. **给目标 App「始终允许」定位权限**，而不是「仅使用时允许」
4. **强行停止目标 App 再打开**，很多应用会缓存第一次拿到的位置
5. **等高版本应用可能校验 `Location.isMock`**：这是系统级标记，客户端无法清除

### 地图不显示 / 很卡

- 默认使用 **Esri 全球街道图**，国内可直连；如果某个图层加载慢，点右侧图层按钮换一个
- 地图瓦片有本地磁盘缓存（上限 120MB），第一次浏览会慢，之后走缓存
- 高德图层在国内更详细，但坐标系是 GCJ-02，App 已自动做转换
- 如果长时间白屏，检查手机是否开启了全局代理，某些代理会拦截瓦片请求

### 坐标有偏移

App 内部统一用 **WGS84** 存储和注入。高德图层显示的是 GCJ-02，选点时会自动反算成 WGS84，
误差小于 1 米。如果你在海外使用，坐标不经过转换，直接使用。

### Shizuku 授权失败

- 确认 Shizuku 服务正在运行（Shizuku App 里显示「已启动」）
- 确认已经给本 App 授权（Shizuku → 授权应用列表）
- 如果仍失败，直接用开发者选项路线，效果完全一样

---

## 权限说明

| 权限 | 用途 |
|---|---|
| `INTERNET` | 加载地图瓦片、地点搜索 |
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | 注入定位的必要条件 |
| `ACCESS_BACKGROUND_LOCATION` | 后台持续模拟 |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_LOCATION` | Android 14+ 前台服务类型要求 |
| `POST_NOTIFICATIONS` | 前台服务常驻通知 |
| `WAKE_LOCK` | 防止模拟过程中休眠断流 |

App 不收集任何个人数据，不上传任何信息。地图与搜索请求直接发往 Esri / Photon 公共接口。

---

## 技术架构

```
MainActivity (Compose)
├── SplashScreen            启动动画（脉冲 + 定位针）
├── MapView (AndroidView)   osmdroid 地图引擎
├── ControlPanel            底部控制面板
├── SearchOverlay           全屏搜索层
└── 状态轮询                LaunchedEffect + 300ms

MockService (前台服务)
├── setupProviders()        注册 gps / network / fused / passive
├── ticker (10Hz)           推进坐标 + 下发
├── advance()               Haversine 匀速插值
└── pushLocation()          构造 Location 并 setTestProviderLocation

ShizukuHelper / ShizukuShell
└── 反射调用 private newProcess 执行 appops

CoordTransform              GCJ-02 ↔ WGS84 迭代转换
```

### 关键实现点

**为什么用 test provider 而不是 `Location.setMock`**

注册 test provider 后，系统层面把这个 provider 当作数据源，
`Location.isMock` 不置位（部分系统版本除外），比单点 mock 更彻底。

**为什么 `Shizuku.newProcess` 需要反射**

Shizuku API 13 里它是 `private static`：

```java
private static ShizukuRemoteProcess newProcess(String[] cmd, String[] env, String dir)
```

普通 `getMethod` 找不到，必须 `getDeclaredMethod` + `setAccessible(true)`。
官方注释说明它计划在 API 14 移除，届时需改用 `transactRemote` / `bindUserService`。

**Android 14 / 15 / 16 / 17 适配**

- `foregroundServiceType="location"` + `FOREGROUND_SERVICE_LOCATION` 权限，缺一启动即崩
- 强制 edge-to-edge：用 `WindowInsets.systemBars` 手动让出状态栏与导航栏
- 所有 `PendingIntent` 显式 `FLAG_IMMUTABLE`
- 后台禁止启动 Activity，坐标下发全部走前台服务
- 编译目标 `compileSdk = 36` / `targetSdk = 36`（AGP 8.9 支持上限），可在 Android 17 上正常运行

---

## 构建环境

| 组件 | 版本 |
|---|---|
| Android Gradle Plugin | 8.9.2 |
| Gradle | 8.11.1 |
| Kotlin | 2.0.21 |
| Compose BOM | 2024.10.01 |
| compileSdk / targetSdk | 36 |
| minSdk | 26 (Android 8.0) |
| JDK | 17 |

---

## 已知限制

1. **不是所有应用都能骗过**：部分应用会检测 `Location.isMock`、比对 WiFi/基站信息，
   或使用自有融合定位 SDK，此类情况需要 Xposed/LSPosed 级 hook，本 App 不涉及。
2. **IP 属地与定位无关**：抖音、微博等平台的 IP 属地由出口 IP 决定，与 GPS 无关，
   需要代理更换出口流量才能改变。
3. **模拟位置不持久**：App 服务停止后系统恢复真实定位。
4. **首次加载地图较慢**：瓦片需要联网下载并缓存。

---

## 免责声明

本项目仅供技术学习、应用测试、隐私保护等合法用途。
请勿用于游戏作弊、考勤造假、位置欺诈或其他违反服务条款与法律法规的场景。
使用本工具产生的一切后果由使用者自行承担。

---

## 许可

MIT License

---

*本项目由 AI 生成。*
