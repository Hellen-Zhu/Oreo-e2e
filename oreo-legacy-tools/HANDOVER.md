<!--
Hand-over for the team, in Chinese on the user's decision (oreo-e2e's CLAUDE.md, section 7): how a Sample Trade ID
becomes a SIT seed case or an E2E product's cases, step by step, and the state at the hand-over. Procedure only: the
rules live in README.md and RULES of legacy_trade_payload.py (this folder), and in oreo-e2e's docs/sit-seed.md,
docs/test-data.md and skill onboarding-e2e-product. HANDOVER.html is the same as a page to send: a change to one
changes the other. Never a real trade ID, portfolio, address or token here.
-->

# 交接：一个 Sample Trade ID 怎么变成我们的 case

这份文档只讲**步骤**。规则（字段怎么映射、文件格式、什么不能提交）在下面这些地方，这里只链接，不重复：

| 内容 | 在哪里 |
|---|---|
| legacy 工具（Cortex 导出、旧系统取数、payload）的用法和映射规则 | [README.md](README.md)；`python legacy_trade_payload.py --rules` 打印映射表 |
| SIT seed：catalog、case 文件、运行、报告 | [docs/sit-seed.md](../docs/sit-seed.md) |
| E2E 测试数据、录制响应、`TestDataTool` 命令 | [docs/test-data.md](../docs/test-data.md) |
| E2E 加一个产品的完整流程 | skill [onboarding-e2e-product](../.claude/skills/onboarding-e2e-product/SKILL.md) |
| 仓库规则：不能提交什么、怎么选 case 跑 | [CLAUDE.md](../CLAUDE.md) |

## 1. 先记住：Sample Trade 给的是数据，不是 scenario

我们不会为一笔 trade 写一个新的 scenario。Sample Trade 是旧系统里一笔真实的交易，它只提供两样东西：

- **dat 文件**：从 Cortex 导出的这笔 trade 的 instrument（`{Object ITradeable}`）；
- **请求的值**：portfolio、方向、premium、marketer、UDF 等，从旧系统的 trade 查询里取出来，映射成 OREO 订单的字段。

```
Sample Trade ID
  |-- Cortex -------------------> <trade ID>.dat --+--> A: seed/dat/<C>/...                 --> SeedTest
  |                                                +--> B: data/dat/<C>/<C>.dat             --> OreoTest
  |-- old system trade query ---> payload ---------+--> A: seed/cases/<case ID>.json
                                                   +--> B: data/setup/trade-creation/<c>.json
```

这两样东西放到哪里，取决于这笔 trade 给谁用：

| | A. SIT seed case | B. E2E 产品 |
|---|---|---|
| 从哪来 | seed Excel 的一行：case ID、composition、product ID、taxonomy、Sample Trade | 为一个产品（composition）选定的一笔 Sample Trade |
| 仓库里的 case | `seed/features/*.feature` 里的一行（`SEED-TRADE-0xx`） | 不加 scenario：`ProductDatFiles` 里一个常量，`sync-examples` 把 `<C>` 写进它支持的每个 `@capability#` Outline 的 `Examples`，`TC-...-<C>-API-001` 这些 case 就有了 |
| trades 文件的一行 | `<case ID>,<trade ID>`（`trades.txt`） | `E2E-<C>,<trade ID>`（`single.txt`） |
| dat 放到 | `src/test/resources/seed/dat/<C>/`（具体文件名看 `seed-dats`） | `src/test/resources/data/dat/<C>/<C>.dat` |
| 值放到 | `src/test/resources/seed/cases/<case ID>.json`（git-ignored） | `src/test/resources/data/setup/trade-creation/<c>.json`（只在公司副本提交） |
| 怎么跑 | `SeedTest`：在 SIT 订真实交易给 UAT 用，不是测试 | `OreoTest`：回归测试；新 case 第一次跑会录制 expected 并失败一次 |

seed 和 E2E 的数据互不读取：改一边不会影响另一边。

## 2. 准备（公司机器，一次性）

- Python 3。导出 dat 要在装了 Cortex 的 Windows 机器上，并且 `pip install pywinauto`。
- `oreo-legacy-tools/` 就在 oreo-e2e 的 checkout 里；拷到别处用时，加 `--e2e <checkout>` 指回去。
- `legacy-fetch.local.properties`：第一次跑 `legacy_trade_fetch.py` 会从 `.example` 复制出来。填旧系统 blotter 一次查询的 URL、`accesstoken`、`x-csrf-token`（浏览器 DevTools → Network 里看）。token 过期了只改这个文件。
- `tradesQuery.json`：同一次查询的 `tradesQuery` 表单字段的 JSON（DevTools → Network → Payload），放在脚本旁边。
- seed Excel：要有 `Oreo port` 列的那个 sheet，用来把旧系统的 portfolio 映射成 OREO 的（`--portfolios`）。

上面这些文件，以及工具写出来的所有东西（response、payload、report、case 文件、dat），都是真实数据。`.gitignore` 已经挡住了它们：**永远不要提交**，也不要贴到聊天、文档或 ticket 里。

## 3. 共同步骤：trade ID → dat + 值

都在 `oreo-legacy-tools/` 目录里运行。

### 3.1 写 trades 文件

一行一笔 trade，前面写 case ID，`#` 开头是注释：

```
SEED-TRADE-0xx,<trade ID>     # seed case, in trades.txt
E2E-FX_TRF,<trade ID>         # E2E product, in single.txt (copied from single.txt.example)
```

- 几个 case 共用一笔 Sample Trade：每个 case 写一行。
- 单腿 trade 和 back-to-back trade 分开放：单腿的（E2E 产品基本都是）放 `single.txt`，取数时加 `--single`；back-to-back 的放 `trades.txt` 或 `btb.txt`。
- 要 book hold 的 seed case 单独放一个 `hold.txt`（见 3.4）。

### 3.2 从旧系统取 trade

```
python legacy_trade_fetch.py --template tradesQuery.json --file trades.txt
python legacy_trade_fetch.py --template tradesQuery.json --single --file single.txt
```

结果写在 `seed-response/`。back-to-back 的 trade 会再按 `packageId` 查一次整个 package，并把 package ID 写回 trades 文件里那一行的后面。所以先取数、再导出 dat：导出时 package 的 dat 也会一起导出。

### 3.3 从 Cortex 导出 dat

```
python cortex_dat_export.py --file trades.txt
```

每笔 trade 导出成 `~/Downloads/seed-dats/<trade ID>.dat`（`--out` 可以换目录），日志在 `export-log.csv`。第一次用，或者 Cortex 界面变了：先用 `--inspect` 和 `--where` 校准脚本顶部的 `LOCATORS`（README，"Dat files from Cortex"）。

如果手上已经有一个文件夹的**整笔 trade** 的 dat（双击打开显示 "Viewer - xxx.dat"），要转成 instrument 的 dat：

```
python cortex_dat_export.py --dir <that folder> --out <another folder>
```

### 3.4 先检查，再生成 payload

```
python legacy_trade_payload.py --check --file trades.txt
python legacy_trade_payload.py --portfolios <seed Excel> --file trades.txt
python legacy_trade_payload.py --portfolios <seed Excel> --file single.txt
python legacy_trade_payload.py --portfolios <seed Excel> --file hold.txt --book-hold
```

- `--check` 打印旧系统 trade 里新出现的缺口（`legacy_known_gaps.json` 以外的）。缺口要问 MO 或业务。只有他们说"这是预期的"，才加进 `legacy_known_gaps.json`，不能为了不报错而加。
- 生成后会得到三类文件：`seed-payloads/`（每个 case 的 payload，和给 MO 的 `report.csv`）；`seed-cases/<case ID>.json`（seed case 文件）；`e2e-products/trade-creation/<c>.json`（E2E 产品文件）。
- `--book-hold` 只给 hold case 用：这次写出的每个 case 文件都带 `basic.bookHold: true`。同一批 case 不带这个参数再跑一次，会把它去掉。

### 3.5 读 `seed-payloads/report.csv`

按这个顺序看（skill `generating-seed-legacy-payloads`，第 3 节）：

1. `error`：整笔 trade 被跳过了，一般是要重新取数。
2. `invalid` 和 `missing`，特别是 portfolio：Excel 里映射不到的 portfolio，在 case 文件里是 `null`，seed 会拒绝订这个 case。在 Excel 里补上映射，或者直接改 `seed-cases/<case ID>.json`，再重跑。
3. `productId` 那一行：旧 trade 的 `productId` / `tradeType` 和 case 的 product ID / composition 对不上，说明 Excel 里的 Sample Trade 或者 case 本身有问题。停下来问，不要继续。
4. `warning`：发的是默认值，但旧 trade 里有一个类似的字段，需要人来判断是不是同一个。
5. `to confirm` 和 `open`：整理给 MO。不要凭猜测把它们改成规则。

终端里打印的 `moved`（2026-09-01 之后的交易日期被挪到 2026-08-30）和日期相关的 `warning` 也要看。手工改的值写在 `seed-cases/` 的文件里，下次重跑会保留。

## 4A. 变成 SIT seed case

在 oreo-e2e 根目录，公司副本上：

1. **新 case 先加一行。** Excel 里新的一行，在 `seed/features/seed_new_trades.feature` 加一行，case ID 接着最后一个编号往下排，**永远不要重新编号**（UAT 按 ID 认 case）。composition 是新的，先在 `seed/catalog.json` 的 `itradeableTypes` 加上它的 Itradeable Type。dat 文件名不是默认的，或者某个 case 要用自己的 dat，按 `docs/sit-seed.md` 的 "Bookings and catalog" 加 `trades` 或 `cases` 条目。事件 case（`SEED-EVENT-0xx`）的行在 `seed_lifecycle_events.feature`，可以没有自己的 case 文件。
2. **放 dat。** 先查每个 case 订哪个 dat 文件：
   ```
   mvn -Ptest-data process-test-classes -DskipTests "-Dexec.args=seed-dats"
   ```
   把 `<trade ID>.dat` 复制到 `target/seed/seed-dats.csv` 里这个 case 的 `datFile` 路径，再跑一次，状态应该是 `ok`。注意：两个 case 的 composition 和 product ID 都一样时，默认共用一个 dat（状态 `shared`）。
3. **放 case 文件。** 把 `seed-cases/<case ID>.json` 复制到 `src/test/resources/seed/cases/`（payload 脚本最后一行会打印这个目录）。trade 和 step-in case 没有这个文件，或者文件里没有 portfolio 和 risk portfolio，就不会订。
4. **离线看一下会发什么：**
   ```
   mvn -Ptest-data process-test-classes -DskipTests "-Dexec.args=seed-payload SEED-TRADE-0xx"
   ```
5. **订单。会订真实交易，范围越小越好：**
   ```
   mvn -B test -Dtest=SeedTest "-Dcucumber.options=--name ^\[SEED-TRADE-0xx\].*$"
   ```
6. **出报告：** `mvn -Ptest-data process-test-classes "-Dexec.args=seed-report"` 生成 `target/seed/seed-report-<run>.csv` 和 `.html`，给 UAT；`report.csv` 给 MO。失败的 case 用 `--name` 重跑，再用 `seed-report <第一次的 run ID>..` 合并报告。

## 4B. 变成 E2E 产品的 case

1. **放 dat：** Sample Trade 的 dat 复制成 `src/test/resources/data/dat/<C>/<C>.dat`。只在公司副本上放，公开副本里是一行占位符。
2. **放值：** 把 `e2e-products/trade-creation/<c>.json` 复制到 `src/test/resources/data/setup/trade-creation/`，只在公司副本提交。这个文件的 `traderComments` 是 `Sample Trade <trade ID>`，没有 `productId`（由 step 设置）。
3. **产品已经注册**（`ProductDatFiles` 里已有这个 composition）：值变了，它录制好的响应也会变（响应里回显的 trade 字段在 `data/api/expected/_shared/basic/<C>.json`）。按 `docs/test-data.md` 的 "Maintenance" 表里 "A field of one product's trade body" 那一行，用 `OREO_EXPECTED=update` 重录这个产品的 API case（"Updating a recorded response"，共享部分变了看 "Updating a shared part"），然后 `check`、看 `git diff`，最后不带 update 再跑一次，必须通过。重录范围和 compact 的方式容易选错，最好让 agent 用 skill `maintaining-e2e-test-data` 带着做。
4. **新产品**：按 skill `onboarding-e2e-product` 做：
   - `ProductDatFiles` 加一个常量（默认支持所有 capability），`setup/trade-create.json` 加一行 entry；
   - `sync-examples` 写 `Examples`；
   - **和 QA 逐个 capability 确认支持还是不支持**；
   - 第一次跑会录制，每个新 case 失败一次；`suggest <event> --write` 加动态字段规则；然后 `compact`、`check`；
   - 连续跑两次都通过，才提交。
5. **注意：** `OreoTest` 固定带 tag `not @wip` 和 `@ADO#trade_creation`，命令行的 `--name` 会和它们叠加，所以默认只跑得到 trade creation 的 case。跑出 0 个 case 不等于通过。要跑别的 feature，需要改 `OreoTest` 的 tags（`docs/standards/bdd-feature-implementation-standards.md`）。

```
mvn -Ptest-data process-test-classes "-Dexec.args=case TC-TRADE-CREATION-<C>-API-001"
mvn -B test -Dtest=OreoTest "-Dcucumber.options=--name ^\[TC-TRADE-CREATION-<C>-API-\d+\].*$"
mvn -Ptest-data process-test-classes
```

## 5. 让 Claude Code 带着做

这些流程仓库里都写成了 skill，用自然语言说就行：

| 想做的事 | 在哪个目录开 Claude Code | 可以这样说 |
|---|---|---|
| 从 response 生成 payload，读 report | `oreo-legacy-tools/` | "根据 trades.txt 生成 payload，帮我看 report" |
| 加一个 E2E 产品 | oreo-e2e 根目录 | "add product FX_XXX to the E2E project, here is its dat file" |
| 重录、compact、检查数据 | oreo-e2e 根目录 | "the trade-creation file of FX_TRF changed, re-record its cases" |

agent 在公开副本上跑不了 Maven 和 Cortex，也连不到旧系统：它会给出命令，由你在公司机器上执行。

## 6. 交接时的状态（2026-12-15）

- 所有改动在分支 `codex/sit-seed` 上，已经推送，**还没合进 `main`**。
- `cortex_dat_export.py --dir` 还没在真实 Cortex 上跑过。文件 Viewer 的列清单里，INSTRUMENT 的位置 `file_column_instrument = (211, 392)` 还要验证。如果没勾上：用 `--where` 对准勾选框重新量（x 大概和 TDS 的 22 一样），并且用第一行 `in '<列清单>'` 的数字。
- 公开副本只有 allocation-full、termination 和 amendment 三个事件的 request。下面 7 个要在公司副本上写成 `seed/setup/seed-<event>-request.json`：withdrawal、remaining-party-full、remaining-party-partial、step-out-full、step-out-partial、partial-termination、portfolio-reassignment。可以像 allocation 和 termination 那样从 E2E 的事件数据复制，也可以在页面上操作一次，从 DevTools 里拿 request。
- 其他未决项都在原文档的 "Open" 里：seed 的（Excel 第 39–41 行、从订单页面订的 `TODO` test ID、几个待确认的事件对应关系）看 [docs/sit-seed.md](../docs/sit-seed.md)；要 MO 确认的字段映射看 [README.md](README.md)。
