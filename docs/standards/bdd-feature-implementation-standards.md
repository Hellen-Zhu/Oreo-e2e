# BDD Feature Implementation Standard

How a generated feature is made executable in oreo-e2e: test data, snippets, element repository, Java glue and
verification. What the scenarios say is decided by the [generation standard](bdd-feature-generation-standards.md);
the test data format in full is in [docs/test-data.md](../test-data.md). Where this document and the code disagree, the
code wins and this document is fixed.

## 1. How a Scenario Runs

```text
Scenario: [TC-TRADE-CREATION-FX_TRF-API-002] ...
   │ case ID → channel api, event trade_creation, product FX_TRF
   ▼
ScenarioLifecycleHooks (@Before)  ── TestData.forCase(id) merges data/api/trade_creation.json:
   │                                  defaults → byProduct[FX_TRF] → the case's row → the row's byProduct[FX_TRF]
   │ puts _tc.key, _tc.request, _tc.request.<field>, flat leaves (basic.entity_CounterpartyLongName), _tc.datFile,
   │ _tc.productId into ctx
   ▼
feature step → snippet (business step) → snippets / Genie built-ins / focused Java glue
   ▼
API: the '<subject>' is retrieved successfully, the '<subject>' request is rejected with ...
     → status code + strict comparison with data/api/expected/trade_creation/<case ID>.json
```

Three consequences shape everything below:

- The **case ID** is the only link between a scenario and its data. The feature file name must equal the event (the
  data file name); `TestDataTool check` enforces it.
- **Steps never carry data.** Request bodies, dat files, dates and expected responses live in JSON; steps read them
  from ctx.
- **Snippets bind by step text**, not by file name: a feature may use any snippet file.

## 2. Where a New Step Goes

The reuse order (existing snippet → Genie built-in → existing glue (§4.4) → new snippet → new Java) and where each
kind of step goes are in [CLAUDE.md §3](../../CLAUDE.md#3-where-a-change-goes). Built-ins:
[REST catalog](../genie_rest_glue_catalog.md), [Playwright catalog](../genie_playwright_glue_catalog.md).

## 3. Snippets

### 3.1 UI layering (hard rules)

```text
.feature ──► Flow ──► Flow / Page / Component ──► Component / built-ins / focused glue
    └──────► UI provisioning (Java, PlaywrightTradeProvisioningSteps) ──► TradeApiClient
```

The layers keep UI mechanics out of the feature: what a scenario calls reads as business and hides every element key,
UI primitive and HTTP detail.

- A scenario calls business steps only: **flow** steps, and the **UI provisioning** steps
  (`a Live / Draft Pending Approval / Dead / saved Draft '<product_type>' trade exists in the blotter`,
  `a '<product_type>' trade in Pending Approval status with an Amendment / a Withdrawal task exists in the blotter`,
  `a '<product_type>' trade with a rejected Creation / Amendment / Withdrawal exists in the blotter`, §3.3).
  Never a page or component step, a built-in, other Java glue, or `snippet/api/`.
- A provisioning step has no UI: it sets state through the API and neither logs in, navigates nor touches a page.
  It is Java worded as business, called by the feature directly; no flow only renames it. Blotter and product
  provisioning (`BlotterSteps`, `ComposeProductSteps`, `... is provisioned via playwright api`) is other Java: flows
  call it, with the names they generate.
- A precondition that also uses the UI (provision, then open a page) is a flow: it calls the provisioning step and the
  pages.
- The only Java a scenario calls directly is such a provisioning step, in `PlaywrightTradeProvisioningSteps`. Any other
  Java step is reached through a snippet.
- Flows orchestrate business actions and never contain element keys or UI primitives (`click`, `type`, `fill`,
  `select`, visible/hidden checks).
- Page and component snippets own element keys and UI mechanics; they never call a flow.
- A trade is looked for with the portal's search, by its exact ID, and read and acted on in the Search Results blotter it
  opens (`page trade portal searches ...`), whatever the trade's status: which blotter lists the trade is not part of an
  event's or an approval's outcome. The outcome after an action searches again, so no blotter is refreshed or awaited.
  Search Results shows the status and no event status: the UI cases check the status only. The event status is part of
  the API responses and needs no case or step of its own. One case covers the blotters,
  `TC-TRADE-CREATION-APPROVAL-UI-008`: an approved trade leaves Pending Approval and enters Validation, found in each by
  its Trade ID column's filter (`filter blotter '<blotter>' by trade stored as '<key>'`).
- A step about a blotter itself (its columns, a bulk action) names it: Pending Approval lists `PARV`, Draft lists `DRFT`,
  Validation every other status. Names, IDs and row elements (each blotter has its own row test ID): `TradePortalSteps`.
  The default preferences of maker and checker (setup `user-preference-defaults`, the same for every scenario, so
  parallel features never race on them) open Pending Approval only.

### 3.2 API snippets

- HTTP stays behind business steps: `post/get/delete to path ...` never appears in a feature. Endpoints come from
  configuration, bodies from JSON.
- An assertion never changes state. It may read evidence (an API read, a database query) when that evidence is what
  the requirement asks for.
- Every request starts with `start a new api request as user '<user>'` (`api/common_api.snippet`), never with the
  built-in `start building a new request` alone: it sets the headers every OREO API requires (`X-User-Id`, and
  `X-Request-Id`, a new UUID per request, stored as `requestId`). A header all requests need goes there; Java requests
  get the same headers from `RestApiUtil`.
- `<user>` is a role: `maker`, `checker`, `admin` or `user` (`config/TestUser`), never an account. Java names the
  role too: the API clients take a `TestUser` (`TestUser.MAKER`), never an account string. The accounts (PSIDs) are
  `oreo.user.<role>.id` (`OreoModuleConfiguration`, like `oreo.risk.engine.mode`): a default in `genie.properties`,
  overridden in an environment file; only the `X-User-Id` header and the UI login read them (`TestUser.id()`). The UI
  signs in with `<role> is logged in to the trade portal`; its password is `oreo.user.<role>.password` in
  `genie.properties` (the same in every environment), overridden by `-Doreo.user.<role>.password`.
  The first time a feature signs in as a role it fills in the login page; the role's later sign-ins in that feature,
  also the checker's after the maker's logout, reuse that login's session (`LoginSteps`).

### 3.3 Reuse provisioning and outcomes

Where each shared step lives and what it checks; how a feature words them is the
[generation standard §6](bdd-feature-generation-standards.md#6-step-language).

| Need | Use | Notes |
|---|---|---|
| UI precondition | `a Live / Draft Pending Approval / Dead / saved Draft '<product_type>' trade exists in the blotter`, `a Draft Pending Approval '<product_type>' trade with the case's own data exists in the blotter` (the request of the case's row is the trade), `a '<product_type>' trade in Pending Approval status with an Amendment / a Withdrawal task exists in the blotter`, `a '<product_type>' trade with a rejected Creation / Amendment / Withdrawal exists in the blotter`, `multiple '<product_type>' trades in Pending Approval status with Withdrawal tasks exist in the blotter` (`PlaywrightTradeProvisioningSteps`, Java steps with this wording, no snippet in between) | Provisions through the API; does not log in or navigate; stores `createdTradeId` / `createdTaskId` |
| API precondition | `a live / dead '<product_type>' trade is created via api`, `a '<product_type>' trade is submitted to pending approval via api`, and their `... stored as '<key>'` variants, `a live '<product_type>' trade with a pending Withdrawal / Amendment is created via api`, `a '<product_type>' trade with a rejected Creation / Amendment / Withdrawal is created via api`, an allocated trade (`ApiTradeProvisioningSteps`) | Never inline create + approve: headers, task IDs and ctx keys are part of the contract |
| API lifecycle event | `(maker\|checker) has valid / invalid / malformed / duplicate data [with '<what>'] for the '<event>' event [on the trade stored as '<key>']`, `... has data for the '<event>' event on a trade that does not exist`, `performs the '<event>' event via api` (`api/trade_lifecycle_event.snippet`), `the '<event>' event is submitted for checker approval` (`ApiResponseAssertionSteps`), `the '<event>' event is rejected with a validation error / permission denied / ...` (the API outcomes) | A success checks the event's response lightly (200, `SUCCESS`, a checker task, stored as `createdTaskId`), then the checker decides (next row); the trade it ran on, read once approved, is compared with the recording: its row uses `live-trade-parts` and `retrieved-trade`. A rejection compares the event's response. The trades an event creates are not checked: no response names them. A new event adds case data, recordings and the feature. A new variant (another status, another trade source) is added there, for every event |
| API checker task | `(maker\|checker) has valid data for trade creation / amendment / withdrawal approval / rejection / self-approval`, `performs the approval / rejection / bulk approval for the request`, `the '<kind> approval / rejection' request is processed successfully`, `the '<kind> self-approval' request is rejected with permission denied` (the API outcomes); `checker approves / rejects the pending task` (a lifecycle event's decision, or a precondition), `checker approves the pending task and the trade becomes '<status>'` (an earlier event of the case) (`api/trade_approval_rejection.snippet`) | A new kind of task adds its name to the alternations, not a step |
| Event amounts from the trade's notional | API: the case data gives `"50%"` or `"[60%, 30%, 10%]"`; `build json request from current scenario with trade id from stored variable '<var>' as user '<role>'` (`api/common_api.snippet`) sends the amounts. UI, in a flow before the form is filled: `the share '<key>' of the notional of trade '<trade var>' is stored as '<amount var>'[ if it is set]`, `the novated notional of trade '<trade var>' is computed from the remaining notional '<key>'` (`TradeLifecycleEventSteps`) | Never an amount per product in `byProduct`. The UI step stores the amount to type and `<amount var>.display` to compare with the page; `if it is set` for a value only some products give, typed with a component step that ends in `if it is set` too. Rules: [docs/test-data.md](../test-data.md), "Where a value goes" |
| API outcome | `the '<subject>' [request] is / are retrieved / created / updated / approved / processed / executed successfully` (200); `... is / are saved / published / re-published / imported successfully` (201); `the '<subject>' request / event is rejected with a validation error` (400), `with permission denied` (403), `as not found` (404), `with a conflict` (409) (`api/common_api.snippet`) | Status + strict comparison with the recorded response. One vocabulary: a domain `Then` exists only when it checks more than this; never a wrapper that renames an outcome. Another status (422, ...) is an outcome added here, with its own words |

Use a domain-specific `Then` when the requirement needs evidence beyond the response (state, audit, persistence).

An approval is processed asynchronously (a submit and a rejection are synchronous): a live or dead precondition, and a
seed booking, approve through `TradeApiClient.approveUntilStatus`, which reads the trade until it is Live or Dead, a 404
meanwhile counting as not yet, 60 s at most (`APPROVAL_TIMEOUT_SECONDS`, a workaround). It logs the approval's answer
and every read with the time since the approval, and fails with the statuses it read. A submission that is not Pending
Approval Draft with a checker task fails the precondition before any approval. A case whose subject is the approval
asserts the same wait as its outcome, `the trade is booked downstream and becomes '<status>' with all its details`
(`api/trade_approval_rejection.snippet`): the approval's 200, then the trade once it has the status, compared with
the case's recording; never `maker retrieves the trade` right after an approval. A lifecycle event's approval is asserted
the same way.

In the UI an approval, from the search results or the trade detail page, is done once the page says what became of it in
Stella, never once the checker task is answered. The wait (`component stella acknowledgement is awaited`) follows the
page, never a time of its own: the progress dialog (`Submitting approval`, then `Waiting for Stella`) shows, then within
the Playwright timeout comes one of

- the toast `Stella ACK`;
- the dialog `Stella status unconfirmed`: no ACK or NACK within the page's own time (10 s). It is not an outcome to
  check: the wait refreshes the trade once by the dialog's link and says so in the report. Once the trade's status
  changed, the page closes the dialog and shows the trade's details, from the portal too; a dialog that stays open fails
  the case;
- neither (a NACK, say): the case fails, with the toasts shown.

`the trade is approved successfully` checks the ACK when it came and nothing after a refresh, so an approving case
always asserts the trade's status or details after it. A trade is Live before Stella acknowledges it: a case that passes
after a refresh proves the approval, not Stella's booking. Two cases prove that the ACK arrives,
`TC-TRADE-CREATION-APPROVAL-UI-007` for a new trade and `TC-TRADE-WITHDRAWAL-APPROVAL-UI-004` for an event: their
outcome, `the trade booking is acknowledged by Stella`, accepts only the toast, so they fail when no ACK ever comes, and
also when Stella takes longer than the page's 10 s: run them again to tell the two apart, a missing ACK fails every
time. The API has no such progress, so its waits keep their own limit. The detail page shows the new status by itself,
after an acknowledgement and after a refresh: an outcome asserts the status first, then the fields, or it could read the
page before the update. A rejection is synchronous: done once the checker task is answered.

### 3.4 Shape of a snippet file

- Sections: flow `PRECONDITIONS / BUSINESS ACTIONS / BUSINESS ASSERTIONS`; page and component `ACTIONS / ASSERTIONS`.
- Keep actions and assertions apart; a `Then` never performs the business action. Read-only steps an assertion needs
  (refresh, search) are fine inside it.
- Three or more `Then` lines on the same business object become one aggregated `@Then` built from built-in assertions.
- Step names state business intent (`approves the pending trade`), not mechanics; for new UI wording, role names only in
  login steps.
- A free-text parameter without quotes is `([^']+)` (`in the ([^']+) Blotter`), not `([A-Za-z ]+)`: a snippet that
  passes it on writes `$2` there, which the IDE compares as written and would mark undefined. A run fills it in first.

## 4. Java Glue

### 4.1 Element repository (hard rule)

Every element is registered in JSON and reached through it:

```json
{"name": "allocation_dialog.allocate_btn", "lookupDetails": {"findBy": "testId", "value": "allocation-allocate-btn"}}
```

- `elements/pages/<page>.json` for a surface with its own URL; `elements/components/<component>.json` for dialogs,
  overlays and panels. Name: `<page_or_component>.<element>`, snake_case, with the prefix the file already uses
  (`dynamic_action.` in `dynamic_action_dialog.json`), not the file name. Add to the existing file of that page or
  component.
- Selector priority: `testId` → role (only when unique) → label → CSS as a last resort; never XPath. For a button by
  its text use `findBy: "locator"` with `button:has-text('Confirm')` (a role with a name filter is not supported).
- In Java: `ctx.service().getLocator("<name>")`, or a scoped chain from a registered parent. `getPage()` only for
  page-level calls (`waitForResponse`). Never build a test ID from runtime values; use the parameterized locators.

### 4.2 Step classes

- Plain POJOs: no `@Component`, no base class. Resolve the context in `@Before`:
  `PlaywrightServiceResolver.from(scenario)` (UI) or `RestServiceResolver.from(scenario)` (API).
- Names: `<Domain>Steps` (UI), `<Domain>ApiSteps` (API).
- One step, one concern. A Java step that only clicks, fills, reads text or checks visibility is a built-in in a
  snippet, not Java. No `if/else` on business variants: split scenarios or preconditions instead.
- A step class holds no endpoint, payload assembly or response path. A Java step that calls an endpoint, or waits for
  its response, takes the path and the request from the domain's API client (`utils/TradeApiClient`,
  `utils/ProductApiClient`).

### 4.3 Waiting and ctx

- No `Thread.sleep()`. Wait with Playwright auto-wait, the eventual assertions of `CommonE2EAssertion`
  (`assert that '<element>' is eventually visible`, `... eventually has value '...'`; its timeout comes from the
  service configuration, default 50 s), or the response helpers (`ctx.clickAndWaitForResponse(...)`).
- A page is ready when what the user sees is there: wait on its elements (`page trade portal is displayed`), not on
  one of the requests it sends. The response helpers wait for the first matching request the action sends and that
  request's whole response (a request already in flight is not taken for it), so a retried or reordered request
  fails the wait on a page that loaded; keep them for a response that is the result of the action (a save, a
  refresh). When the page answers the action with another request of its own that the next step needs (the blotter
  reload after a bulk approval), wait for both in order (`ctx.clickAndWaitForResponses(...)`) and assert where the
  user is, instead of reloading or searching again. A response is not a redrawn page: after a refresh, also wait for
  the view's loading state to go. The login waits for the trade portal, not for `blotter/trades`.
- An action that makes the page call the risk engine (save, book, an event's confirm, opening the trade detail page,
  which loads `/trades/{id}/risk-metrics`) goes through `ctx.clickUsingRiskEngineMode`,
  `ctx.doubleClickUsingRiskEngineMode` or `ctx.navigateUsingRiskEngineMode` with a `List<RiskCall>`, awaited in order:
  a call in `MOCK` mode is answered from `data/setup/<name>.json`, one in `REAL` mode or with a `null` mock by the
  backend. Paths come from `TradeApiClient` (`calculateRiskPath`, `riskMetricsPath`), never a literal.
- Each risk call has its own mode, named by the last part of its path (`calculate-risk`). The first one set counts:
  `risk.engine.mode.<call>`, then `risk.engine.mode` in the case's `request` (`data/ui/<event>.json`), then
  `oreo.risk.engine.mode.<call>`, then `oreo.risk.engine.mode` in the properties files. A new risk call gets its
  setting in `OreoModuleConfiguration.RISK_CALLS` and its line in `genie.properties`.
- Open the detail page with `TradePortalSteps.navigateToTradeDetail` (View Details),
  `TradePortalSteps.doubleClickToViewTradeDetail` or `TradeDetailSteps.navigateToTradeDetails` (URL); a new way to
  open it waits for `TradeDetailSteps.openingCalls(tradeId)`.
- A flaky step (passes on retry) lacks a wait condition: find it; never add a sleep or a retry.
- Form values are asserted with `eventually has value` (Playwright `hasValue`), not text content.
- Glue waits and asserts through `PlaywrightServiceResolver.Context` (`ctx.assertEventuallyContains(...)`,
  `ctx.waitForVisible(...)`, ...), never with `PlaywrightAssertions` or `Locator.waitFor` options itself. Playwright
  calls and their timeout live in the `playwright` package; a missing one is added there (`EventualAssertions`,
  `ElementActions`) and exposed on the Context, then used by the step.
- ctx keys are camelCase (`createdTradeId`). New reusable glue takes the key as a step parameter. Write useful values to
  the report with `ctx.write()`; never credentials, tokens or full sensitive payloads.

### 4.4 Existing capabilities to reuse

| Capability | Where |
|---|---|
| REST service and context | `RestServiceResolver` |
| Current-case / setup JSON as request, path parameters, task IDs, response extraction, request ID header | `ApiRequestSteps` |
| Request from Java (provisioning, hooks, cleanup) with the required headers | `RestApiUtil` |
| Endpoint paths and provisioning requests of a domain, for Java steps and response waits; the IDs a provisioning response returns (`CreatedTrade`, `CreatedProduct`) | `TradeApiClient`, `ProductApiClient` |
| Product provisioning and event configuration (by composition ID), schema files to upload | `ProductApiClient` |
| Product, multipart and dat file requests | `TradeApiSteps` |
| Recorded-response comparison, stored-variable and field assertions | `ApiResponseAssertionSteps` |
| UI trade provisioning | `PlaywrightTradeProvisioningSteps` |
| UI lifecycle event forms (confirm and wait), event amounts from the trade's notional | `TradeLifecycleEventSteps` |
| API trade provisioning | `ApiTradeProvisioningSteps` |
| Provisioning calls shared by both (no scenario state) | `TradeApiClient` `provision...` methods |
| Lifecycle event request and results (the checker task) | `TradeApiClient.triggerEvent` |
| Dynamic elements, inputs, eventual assertions | `CommonE2EInteraction`, `CommonE2EAssertion` |
| Response wait / capture, eventual assertions (visible, text, count, ...), mocked routes, parameterized locators | `PlaywrightServiceResolver.Context` |
| Risk calls in MOCK mode, awaited after a click, double click or navigation (`clickUsingRiskEngineMode`, `doubleClickUsingRiskEngineMode`, `navigateUsingRiskEngineMode`; opening the trade detail page mocks its risk metrics) | `PlaywrightServiceResolver.Context`, `data/setup/*-mock.json` |

A new domain starts from these. When no existing snippet, glue or data contract fits, report the gap before
designing a new one.

## 5. Test Data

The format and every rule of the test data are in [docs/test-data.md](../test-data.md):

| Need | Section |
|---|---|
| Which file and layer a value goes into | "Where a value goes" |
| Case data: layers, `use`, merge rules, dates and times (`${date:T+N}`, `${datetime:T+1 09:00}`), `datFile`, `productId` | "Case data" |
| An amount that depends on the trade's notional (a share, API and UI) | "Where a value goes" |
| Setup data, `extends` | "Setup data" |
| Products and capabilities, `sync-examples` | "Products and capabilities"; a new product: skill `onboarding-e2e-product` |
| Recordings, `dynamicFields` (`var:` for a scenario variable, `request:` for a value the request sent, such as a `${date:...}` date), `@expected#none`, re-recording | "Recorded responses", "Updating a recorded response" |

## 6. Verification

### 6.1 Offline — before every commit that touches data, features, the registry or setup names

`mvn -Ptest-data process-test-classes` (the unit tests of the data code, then `TestDataTool check`). What it checks
and the other commands: [docs/test-data.md, "Commands"](../test-data.md#commands).

### 6.2 Against an environment

The runner, `OreoTest`, is a Genie JUnit 4 runner (`@RunWith(Genie.class)`):

| Setting | Value | Consequence |
|---|---|---|
| `@CucumberOptions` features / glue | `classpath:features`; `com.example.module.oreo.glue` and `classpath:snippet` | Java glue and snippets are one step vocabulary |
| `@CucumberOptions` tags | `not @wip` and `@ADO#trade_creation` (all must match) | A plain `mvn test` runs trade creation only, **not the whole suite**; the default scope is changed in `OreoTest` |
| `@GenieOptions` properties | `src/test/resources/qa.properties` | The environment (addresses, accounts, browser) comes from that file |
| `@GenieOptions` forks | `forkMode = FEATURE`, `forkCount = 3`, `DISCRETE` working directories | Up to 3 features run at once in separate JVMs; scenarios of one feature run in order in one JVM |

Select scenarios with the legacy Cucumber option property `-Dcucumber.options`:

```shell
mvn -B test -Dtest=OreoTest "-Dcucumber.options=--tags @api"
mvn -B test -Dtest=OreoTest "-Dcucumber.options=--tags @api --tags @ADO#smoke"
mvn -B test -Dtest=OreoTest "-Dcucumber.options=--tags @capability#earlyTermination"
mvn -B test -Dtest=OreoTest "-Dcucumber.options=--name ^\[TC-TRADE-CREATION-FX_TRF-API-001\].*$"
mvn -B test -Dtest=OreoTest "-Dcucumber.options=--name ^\[TC-TRADE-CREATION-FX_TRF-API-\d+\].*$"
```

- `--tags` selects by layer, business, capability or suite tag (repeated `--tags` must all match); `--name` takes a
  regular expression on the scenario name, which starts with the case ID. Quote each `-D` argument whole (PowerShell
  included).
- Not `-Dcucumber.filter.tags` / `-Dcucumber.filter.name`: this project does not support them, and they may be
  ignored silently, running everything.
- A case selected by `--name` can still be excluded by the fixed tags of the runner: check `OreoTest` before reading
  an empty run as a pass.
- An API run books real trades in the target environment, and a first run writes expected files into `src`. Know what
  a filter selects before running it.
- Re-recording on purpose: add `-Doreo.expected=update` (or `OREO_EXPECTED=update`), then compact and review the diff.

### 6.3 Definition of done

- [ ] The offline check passes with no new warning.
- [ ] The new scenarios pass twice in a row against the environment (a pass that does not repeat is a flaky test).
- [ ] Each recorded response was read against the requirement; dynamic fields are masked by rules, nothing by hand.
- [ ] The diff contains no credentials, tokens, real trade data or environment addresses.
- [ ] No legacy pattern from §7 was copied into new code.

## 7. Hard Stops

The hard stops are in [CLAUDE.md §4](../../CLAUDE.md#4-hard-stops), with the note on legacy code: existing wrappers,
sleeps, direct JsonPath / RestAssured and Playwright assertions in glue are exceptions, not templates.
