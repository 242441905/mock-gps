# 模拟定位 (MockGps)

跟「影梭 GoGoGo」同一思路的安卓模拟定位工具：**Shizuku 免 root 自动授权 + 系统级坐标注入**。

不只是给 App 喂 mock 数据，而是直接把 `gps` / `network` 两个 provider 注册成 test provider，
任何读定位的应用拿到的都是这里下发的坐标。

---

## 功能

| 功能 | 说明 |
|---|---|
| 地图选点 | 高德瓦片，国内直连，点击即选 |
| 长按移动 | 长按地图设为终点，按当前速度匀速走过去 |
| 速度控制 | 0–200 km/h，0 = 静止（瞬移） |
| Shizuku 授权 | 一键 `appops set <pkg> android:mock_location allow`，不用手动翻开发者选项 |
| 前台服务 | `foregroundServiceType=location`，锁屏后台持续注入 |
| 状态回显 | 当前坐标 / 目标坐标 / 剩余距离实时刷新 |

---

## 两条授权路线

### A. Shizuku（推荐，免 root）

1. 装 [Shizuku](https://shizuku.rikka.app/)，用无线调试或 root 启动服务
2. 打开本 App → 点「连接 Shizuku」→ 允许
3. 点「连接 Shizuku」第二次 → 自动执行 appops，放开模拟位置

### B. 开发者选项（手动，不需要 Shizuku）

1. 设置 → 关于手机 → 连点版本号 7 次，开启开发者选项
2. 开发者选项 → **选择模拟位置信息应用** → 选「模拟定位」
3. 回到 App 直接点「开始模拟」

---

## 构建

```bash
gradle assembleDebug
# 产物：app/build/outputs/apk/debug/app-debug.apk
```

或直接推送到 GitHub，Actions 会自动编译并上传 APK（见 `.github/workflows/build.yml`）。

---

## 技术要点

**为什么用 test provider 而不是 `Location` 的 mock 标志**

`Location.isMock` 会被很多应用直接判定为作弊。注册 test provider 后，系统层面就把这个
provider 当作真实数据源，`isMock` 不置位。

**Android 14+ 前台服务**

`FOREGROUND_SERVICE_LOCATION` 权限 + `android:foregroundServiceType="location"`，
两者缺一启动就崩。

**Android 15/16/17 适配**

- 强制 edge-to-edge：用 `WindowInsetsCompat` 手动让出状态栏/导航栏
- targetSdk 36 下所有 PendingIntent 必须显式 `FLAG_IMMUTABLE`
- 高版本禁止后台启动 Activity，故坐标下发走前台服务而非 Activity

---

## 权限说明

| 权限 | 用途 |
|---|---|
| INTERNET | 加载地图瓦片 |
| ACCESS_FINE/COARSE_LOCATION | 注入定位的必要条件 |
| FOREGROUND_SERVICE(_LOCATION) | 后台持续模拟 |
| POST_NOTIFICATIONS | 前台服务常驻通知 |

Shizuku 不做任何持久化，App 关闭即断开。
