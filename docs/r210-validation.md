# NIR-R210 本机快筛 · 验证记录

[返回使用说明](../README.md)　·　Android 0.10.0　·　模型 NIRQ-R210-1.0　·　2026-12-23

## 一条和两条光谱的差别

从研究项目的历史测试分区选出**同一模式下至少有两条有效光谱**的布样。按原采集顺序取首条、前两条，分别用 Android 应用的 Java 推理代码在桌面 JVM 自动识别。化学法实测值只在评分时使用。没有按结果挑选位置，也没有重新拟合模型或阈值。

每件布只计一次。通过某档需同时满足无复核项、纤维大类集合完全正确、所有组分的未修约含量误差均不超过该档阈值。复核、漏项或多报都计为未通过。各档的单位为质量百分含量的百分点。

| 扫描模式 | 输入 | 布样数 | 复核数 | ±1 | ±2 | ±3 | ±5 |
|---|---|---:|---:|---:|---:|---:|---:|
| Column | 首条 | 2,077 | 287 | 41.98% | 56.19% | 64.85% | 73.13% |
| Column | 前两条 | 2,077 | 265 | 46.41% | 62.25% | 70.82% | **78.19%** |
| Hadamard | 首条 | 182 | 40 | 42.86% | 53.85% | 61.54% | 69.78% |
| Hadamard | 前两条 | 182 | 39 | 48.35% | 57.14% | 62.64% | **69.78%** |

- **Column** 的 ±5 档由 1,519 件增至 1,624 件。154 件由未通过变为通过，49 件由通过变为未通过。净增 5.06 个百分点，按 2,071 个来源组进行 2,000 次配对自助重采样，95% 区间为 +3.71 至 +6.39 个百分点。
- **Hadamard** 的 ±5 档均为 127 件。6 件改善，6 件下降。净差的 95% 区间为 −3.85 至 +3.85 个百分点，共 182 个来源组。
- **采集建议**　常规未知布优先试 Column 双测点。两种模式的样品构成、数量均不同，表格支持比较同一模式下的测点数，不能据此判定两种光学模式对所有布样的优劣。历史记录只保证按样品分组，无法认定每对光谱都恰好来自正反面。

## 数据与模型结构

```mermaid
flowchart TD
    A["ISC SDK 采集与当前参比"] --> C["R210Scan 校验与重采样"]
    B["系统选择器导入原始 CSV"] --> C
    C --> D["每条光谱 224 点 · 902–1700 nm"]
    D --> E["原始值、SNV、去趋势、SG 导数"]
    E --> F["每个测点分别做神经网络编码与核特征投影"]
    F --> G["单点专家预测与校准"]
    F --> H["同一模式的各测点特征等权平均"]
    H --> I["整布专家预测与多点校准"]
    G --> J["测点差异、适用域、模型分歧与风险"]
    I --> J
    J --> K["自动识别或指定完整清单"]
    K --> L["整布和逐点报告 · 含量、分级、置信度"]
    L --> M["按需保存到本机、复制或导出 ZIP"]
```

- [R210Scan](../app/src/main/java/com/gttcgf/nanoscan/r210/R210Scan.java) 将单区间 228 点的输入校验并插值到训练网格。设备输入由选定的参比和样品强度计算吸光度，CSV 读入后会核对吸光度与信号的一致性。光谱与波长网格分别计算摘要。
- [Experts](../app/src/main/java/com/gttcgf/nanoscan/r210/Experts.java) 复现快速档的 9 个模型组，包括多层感知机、残差网络、核模型和局部估计。各组特征在测点间等权平均后重新预测，单点的四舍五入百分数不参与融合。
- [FastScreening](../app/src/main/java/com/gttcgf/nanoscan/r210/FastScreening.java) 与 [Fusion](../app/src/main/java/com/gttcgf/nanoscan/r210/Fusion.java) 区分 Column、Hadamard、单点、多点。按证据识别纤维，支持指定清单条件定量。测点最大差异取各纤维在单点神经网络估计中的最大极差，可能与界面上修正、舍入后的含量直接相减不同。
- [Report](../app/src/main/java/com/gttcgf/nanoscan/r210/Report.java) 保留差异大的整布参考量和逐点结果。若自动模式缺少足够证据，保留有证据的候选并提示复核，未识别到可报告组分时提示补测。指定清单成立时才按给定纤维做条件定量。
- [ScreeningViewModel](../app/src/main/java/com/gttcgf/nanoscan/screening/ScreeningViewModel.java) 在工作线程首次加载并校验两份模型文件，进程存活期间复用模型。草稿属于当前页面，只有成功完成的操作才替换上一份结果。[RecordStore](../app/src/main/java/com/gttcgf/nanoscan/screening/RecordStore.java) 负责本机归档和导出。

### 内置资产

[model.properties](../app/src/main/assets/r210/model.properties) 固定模型来源、组分顺序、模式网格与参数文件校验值。两份参数共 56,095,687 字节，约 53.5 MiB。手机使用 Java 在 CPU 上推理，无需安装 Python、连接工作站或建立 TabICLv2 缓存。

| 资产 | 字节数 | 作用 |
|---|---:|---|
| `neural.nirq` | 22,891,729 | 神经网络参数、预处理、校准、融合和风险阈值 |
| `reference.nirq` | 33,203,958 | 核与局部回归的投影、参考特征、纤维存在掩码及适用域模型 |
| `examples/` | 4 份 CSV | 两种模式各一对已去标识光谱，用于不接仪器的操作演示 |

模型含参考特征与纤维存在掩码。分发 APK 等同于分发这些模型资产。训练原始 CSV、样品编号、完整化学含量表和精度优先模型不嵌入 APK。

## 与研究版快速模型核对

这项检查衡量移植的一致性。化学法误差见本页首表。研究项目的代码和发布包保持原样。

1. 将 23,443 条符合纳入规则的原始导出逐份交给 Java 解析。扫描模式、内部重复次数、已知网格和重采样后浮点数组的 SHA-256 全部通过核对。
2. 在相同的冻结输入上运行 Java 和 Python 快速档。测试与校准集均比较自动和指定组分、整布及各测点，库外压力集仅做自动识别。样品按模式计，报告数包含同一件布的不同分析方式。
3. 桌面版原本会在测点差异超过 72 个百分点时暂缓给出含量。Android 按现场需求保留估计。为能逐值对照，[比较脚本](../tools/r210/compare.py) 只在参考计算中解除该限制，保留原来的分级和风险。没有更改桌面应用。

| 分区 | 样品与模式组合数 | 光谱条数 | 比较报告数 | 其中差异超过 72 个百分点 | 判定不同 | 一位小数含量显示不同 |
|---|---:|---:|---:|---:|---:|---:|
| 历史测试 | 2,264 | 4,668 | 13,854 | 4 | 0 | 2 |
| 库外压力 | 60 | 128 | 188 | 0 | 0 | 0 |
| 校准 | 1,139 | 2,348 | 6,972 | 2 | 0 | 2 |
| **合计** | **3,463** | **7,144** | **21,014** | **6** | **0** | **4** |

判定包括显示哪些纤维、哪些为确定组分、风险标记和是否按 100% 闭合。所有比较中最大未修约含量差为 **0.000755 个百分点**，存在置信度最大差为 **0.04324 个百分点**。4 份报告位于一位小数取舍边界。两条差异达 78.3 个百分点的实测谱也经模拟器文件选择器导入，分别核对了[自动识别](images/uneven-auto.png)和[指定组分](images/uneven-given.png)。

## 构建与设备测试

| 范围 | 实际验证 |
|---|---|
| Gradle | JDK 17、Gradle 8.4、SDK 34。Debug、Android 测试 APK、未签名 Release 构建成功。交付工程 Debug lint 为 0 个错误，仍有 133 个警告 |
| JVM | 开发分支共 11 项测试通过，覆盖双模式、单点与多点、指定组分、测点高差异、损坏输入、模型文件与存档等 |
| 安卓虚拟机 | ARM64、API 36.1、飞行模式。交付 APK 的 6 项仪器化测试均通过。另用去掉开发者模式的临时源树构建，同样通过 6 项 |
| 模拟采集 | 通过真实扫描 Activity 和 ISC 本地广播，使用测试传输替身发送数据和设备状态。覆盖首测、显式追加、单点回看、移除再测、重复或混合模式拒绝、状态回传超时、迟到回传与重试 |
| 手动界面 | 竖屏、小屏、横屏切换、内置示例、系统文件多选、三测点、差异告警、指定清单、保存后重启、导出 ZIP 并回读光谱 |
| 真机 | Xiaomi 15 Pro，Android 17，原包名从 0.9.1 覆盖升级至 0.10.0，已安装文件 SHA-256 与交付包一致，冷启动进入登录页 |

交付 APK 在该模拟器上单次加载模型约 300 ms，加载后首次双测点约 80 ms，随后各运行 9 次的中位数约为单条 23 ms、双测点 65 ms。时间只含模型加载或推理，不含光谱采集与页面绘制。真机目前验证到安装和冷启动，尚未实测手机推理耗时和真实蓝牙仪器通信。

### 真实手持仪验收建议

- 用一件有化学实测值、可重复定位的面料，记录设备型号、模式、参比和内部重复次数。
- 测正面，在同一草稿追加反面。核对测点编号、采集时间、曲线、整布及单点切换。分别重复 Column 和 Hadamard，保持两组独立。
- 导出 ZIP，解压后重新导入 CSV。与同一快速模型、同一测点和组分口径的桌面输出比较，注意前述大差异规则。
- 加测一件分布不均的面料，核对参考含量和复核提示能否同时保留。故意重复选择同一文件时，已完成的测量应保持原样。

## 复现检查

从 NanoScan 工程根目录运行。`JAVA_HOME` 指向 JDK 17。`RESEARCH` 指向已有的研究工程，使用其 Python 环境。常规 Android 构建和单元测试无需这些私有数据。

```sh
bash gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest
RESEARCH=/path/to/nir-quantification-research
PYTHON="$RESEARCH/.venv/bin/python"
OUT="$(mktemp -d)"
"$PYTHON" tools/r210/export_fast.py --research "$RESEARCH" --out "$OUT"
diff -r app/src/main/assets/r210 "$OUT"
"$PYTHON" tools/r210/compare.py --research "$RESEARCH" --raw --pairs --sets test novel cal
```

[导出工具](../tools/r210/export_fast.py) 使用 NumPy、SciPy 和 PyTorch，先核验 `artifacts/NIRQ-R210-1.0/manifest.json` 和被引用文件，再写入独立目录。参考清单的 SHA-256 为 `cbfbecebedaf098c58e3b048b425a3fdb853690b7222fda7cfdae8b530eb170b`。比较工具需要 `work/r210` 下的分区矩阵，`--raw` 还需要原始数据索引和本机源文件，`--pairs` 会对完整测试分区进行首条与前两条的配对评分。

在独立模拟器上可用以下命令运行仪器化测试。请将示例序列号替换为 `adb devices -l` 所示测试目标。

```sh
SERIAL=emulator-5554
adb -s "$SERIAL" install -r app/build/outputs/apk/debug/app-debug.apk
adb -s "$SERIAL" install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s "$SERIAL" shell am instrument -w com.gttcgf.nanoscan.test/androidx.test.runner.AndroidJUnitRunner
```
