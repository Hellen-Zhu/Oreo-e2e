# BDD Feature Generation Standard

How approved test points become executable Gherkin: which scenarios to write, where they go, what they are called and
how they read. Upstream, [test layering](test-layering-standards.md) decides the test points and their layer;
downstream, [implementation](bdd-feature-implementation-standards.md) makes the steps run.

**Output**: one `.feature` file per layer that has approved test points, plus a short *Generation Context* (below).

## 1. Inputs and Authority

| Question | Decided by | Never from |
|---|---|---|
| Which behaviors get a scenario, on which layer, with which evidence | The confirmed Phase 1 test points (TP) | Re-reading the story; "it would be nice to also test" |
| API paths, UI wording, extra assertions, test data intent | Approved `solutionDesign` (`technicalNotes` only when it is missing) | Guessing; `technicalNotes` that contradict `solutionDesign` |
| What a response must contain | The requirement | A recorded response (a recording is evidence of what the system *did*, not of what it *should* do) |

- No approved TP, no scenario. A gap (unclear rule, missing domain, unsupported product) is reported, not filled in.
- A conflict between `technicalNotes` and `solutionDesign` is resolved in favour of `solutionDesign` and named in the
  Generation Context.

## 2. Test Design Rules

These decide *how many* scenarios there are and *what each one proves*.

1. **One scenario, one behavior.** A scenario proves one business rule: action → outcome → resulting state. Never mix
   positive and negative behavior in one Scenario or Outline.
   The one exception is a **user journey** ([layering standard §3](test-layering-standards.md#3-choosing-the-layer): the
   risk is in the wiring between screen and backend): one `@playwright` smoke scenario per capability follows the
   business object through each actor's action, each with its outcome (`When` ... `Then`, the next actor's login
   starting the next `When`), to the state the business relies on, in 8 steps at most, 9 when it starts from a
   provisioned trade. They are the UI-001 of `trade_creation` (the maker books, the checker approves, the trade is
   Live), `trade_amendment` (... is Live with the amended value), `trade_withdrawal` (... is Dead) and every other
   lifecycle event (... is Dead, or Live with what the event changed). Where a journey covers an action for every
   product, the action's own UI feature checks it with one representative product; a variant of the action (another
   split, another page to start from) ends once the trade is pending checker approval.
2. **Group test points that share a flow.** Two or more TPs with the same `Given`, the same `When` and the same polarity
   become one scenario with several `Then`, unless they need different data, the result would exceed 8 steps, or their
   evidence types cannot be observed together. Every TP lands in exactly one scenario.
3. **Products are rows, not scenarios.** The TP's `Product Scope` decides the shape: `all supporting products` is one
   Outline, anything else one product (or none). A behavior every supporting product shares is one Scenario Outline over
   `<product_type>` with one `@capability#<name>` tag; the products come from the registry (`ProductDatFiles`), never
   typed by hand. Product differences in data go into the case data's `byProduct`, not into steps or extra columns.
4. **Negative and permission cases use one representative product.** A validation or permission rule does not change
   per product; repeating it per product multiplies run time without adding coverage. The same holds for a checker's
   rejection of a new trade: nothing is sent downstream, so every product takes the same path.
5. **Data variation that changes no step is data.** A field only some products have is case data (`byProduct`), not an
   `Examples` column. An Outline numbered by `<case>` (`| case | dataset |`) is for datasets that are each a distinct
   business case.
6. **Every scenario stands alone.** Its `Given` provisions the state it needs; no scenario depends on another having run
   or on data a previous run left behind. Features run in parallel (three at a time), so scenarios must not compete for
   shared state either: no fixed trade, portfolio or user setting that another feature changes.
7. **Assert only what is verified.** A `Then` may not claim more than the implementation checks: a successful response
   is not proof of persistence, an audit record or a downstream event unless that evidence is actually collected.
8. **Smoke is the critical path.** `@ADO#smoke`: the minimal set that proves the capability works end to end (usually
   the main positive case). Everything else is `@ADO#regression`.
9. **Stable end state, never transient UI.** Assert the business state the user relies on, not spinners, loading
   indicators or toasts that may vanish before they are read.

## 3. Identity and Placement

### 3.1 Feature name

`featureName` = `{object}_{action}` in snake_case; it is the file name, the business tag (`@ADO#{featureName}`) and,
upper-cased with `_` → `-`, the case-ID prefix (`trade_creation` → `TRADE-CREATION`).

- **Object**: the stable domain entity, singular (`trade`, `portfolio`, `reason`). Every trade lifecycle event uses `trade`.
- **Action**: the canonical business noun (`creation`, `withdrawal`, `allocation`, `early_termination`,
  `partial_novation_remaining`, `portfolio_reassignment`). Keep meaningful qualifiers (`partial`, `early`, `remaining`);
  drop product names and generic verbs (`manage`, `handle`, `process`, `validate`, `execute`).
- **Established stems win.** Reuse the existing name when one exists, even if it breaks the rule above:
  `trade_step_out_full`, `trade_step_out_partial`, `reason_management`, `product_ids_management`,
  `refdata_sync_management`. The checker's decision on a new trade, an amendment and a withdrawal has its own
  feature, in both layers: `trade_creation_approval`, `trade_amendment_approval`, `trade_withdrawal_approval`. On any
  other lifecycle event it stays in the event's own feature: every event is approved and rejected the same way.
- Never derive the name from a story ID, module, Java class, endpoint or TP number. If the business identity is still
  unclear, report it.

A broad suite tag (`@ADO#trade_lifecycle`) may sit next to the feature tag; it selects, it does not name.

### 3.2 Path

```text
src/test/resources/features/{api|ui}/{domain}/{featureName}.feature
```

| Domain | `api/` | `ui/` |
|---|---|---|
| `trading` (creation, approval/rejection, lifecycle events, audit, query) | ✔ | ✔ |
| `blotter` | ✔ | ✔ |
| `reference_data` (currencies, marketers, portfolios, product IDs, reasons) | ✔ | |
| `refdata` (legacy: `refdata_sync_management` only; new reference data goes to `reference_data`) | ✔ | |
| `risk_management`, `product_management` | ✔ | |
| `compose`, `notification`, `user_management` | | ✔ |

- API and UI are always separate files; the same `featureName` may exist under both. No `_api` / `_ui` / `_e2e` suffix,
  no IDs in file names.
- Check the actual tree before choosing; a new domain needs a reason (no existing domain fits) and is reported.
- **Existing file → append mode**: add Scenario blocks only (no Feature header, tags or `Background:`), and continue
  case numbering from the highest existing number of the same prefix, unless the new cases take the file over its
  limit (§3.3).

### 3.3 Feature size

A feature file is one fork's unit of work: one JVM runs all its cases serially (`OreoTest`, `forkMode FEATURE`;
`docs/genie-parallel-execution.md`), so the longest feature sets the tail of a run.

- **Count the cases it runs**: a Scenario is 1, an Outline is one per `Examples` row, `@wip` counts 0. A product
  Outline grows by one with every product `sync-examples` adds, without a change to the file.
- **Limit per layer**, in `src/test/resources/test-data.properties`: `check.maxCasesPerFeature.ui` (12) and
  `check.maxCasesPerFeature.api` (30). A UI case takes minutes, an API case seconds. `TestDataTool check` warns about
  every feature above its limit; a warning does not fail it.
- **Before appending**, count the file with the new cases. Over the limit: create a new feature instead and report it.
- **Split by business behavior**: one event or sub-flow per file (`trade_creation_approval`,
  `trade_amendment_approval`, `trade_withdrawal_approval`). Never by product (products are `Examples` rows), by
  polarity, or into `_part1` / `_part2`. The new name follows §3.1.
- **Split early.** The file name is the case-ID prefix and the `@ADO#` feature tag, so a split renames every case it
  moves. Splitting a file that already ran is the user's decision; report the warning and propose the split.

## 4. Feature Header

```gherkin
@api @ADO#trade_early_termination @ADO#trade_lifecycle
Feature: Trade Early Termination API
  As a maker
  I want to terminate a live trade before its maturity
  So that the trade stops accruing exposure once the client exits the position
```

- Layer tag: `@api` or `@playwright`. Title: `{Business Capability} API` or `{Business Capability} E2E`, as in every
  existing feature.
- `@expected#none` on the Feature line when its API cases verify other evidence (database, audit) instead of the
  response ([test data, "Recorded responses"](../test-data.md#recorded-responses)).
- API features have no `Background:`. A UI feature may move an identical leading `Given` (typically the login) shared
  by 2+ scenarios into `Background:`; assertions and data preparation stay in the scenarios.
- Suite and polarity tags are never feature-level (they would select the whole file).

## 5. Scenarios

### 5.1 Case ID and title

```gherkin
@ADO#positive @ADO#smoke @capability#earlyTermination
Scenario Outline: [TC-TRADE-EARLY-TERMINATION-<product_type>-API-001] Maker terminates a live <product_type> trade early
```

- ID: `TC-{FEATURE-MODULE}[-{PRODUCT}]-{API|UI}-{NNN}`, inside `[...]` at the start of the scenario name. The case ID is
  what binds the scenario to its test data; it is never a tag (`@TC-...`).
- Product Outline: `<product_type>` in the ID. Product-independent case: no product segment
  (`TC-TRADE-CREATION-API-004`). Numbered dataset Outline: `-API-<case>` at the end.
- `NNN` is three digits, unique per full prefix, continuing the highest number found in the features **and** the case
  rows (`TestDataTool check` does not catch a duplicate):

  ```shell
  grep -rhoE "TC-TRADE-EARLY-TERMINATION(-[A-Z_<>a-z]+)?-API-[0-9]{3}" src/test/resources/features src/test/resources/data | sort -u
  ```
- Title: what the actor does and what results, in business words, understandable without the code. One behavior, so no
  "and"; a negative title names the rejected condition (`...is rejected when the counterparty is missing`).

### 5.2 Tags

| Level | Tags |
|---|---|
| Feature | layer (`@api` / `@playwright`), `@ADO#{featureName}`, optional suite tag (`@ADO#trade_lifecycle`), optional `@expected#none` |
| Scenario | exactly one of `@ADO#positive` / `@ADO#negative`, exactly one of `@ADO#smoke` / `@ADO#regression` |
| Product Outline | additionally exactly one `@capability#<name>` (case-sensitive, a `Capability` constant) |

No story, AC or TP IDs as tags. `@wip` excludes a scenario from runs; it is not removed to force an incomplete case in.

## 6. Step Language

Feature files are business specifications: a reviewer who does not read Java must be able to approve them.

- **Allowed**: canonical actors (`maker`, `checker`, `admin`, `user`), business objects, business actions, business
  outcomes and states.
- **Forbidden**: endpoints, HTTP verbs, payloads, file names, selectors, element keys, page/component names, UI mechanics
  (`click`, `type`, `fill`, `select`), snippet or Java names, status codes, response matching.
- `Given` = business precondition; `When` = the business action under test; `Then` = the business outcome.
- **The Then test**: every `Then` answers *what business goal has been achieved?*

  | UI-level (rewrite) | Business outcome |
  |---|---|
  | the Save button is enabled | can submit the trade |
  | the error toast appears | the submission is rejected with a reason |
  | the Allocation tab is visible | can view trade allocations |

- **Reuse before inventing.** Use an existing public step when it expresses the same intent; a new synonym splits the
  vocabulary and the glue. Changing the business intent to fit an existing step is not allowed either. The vocabulary
  is the generated step index (`bash .claude/skills/qa-bdd-feature-authoring/scripts/gen-snippet-index.sh api|ui|glue`
  → `target/ai/*-step-index.md`), not other feature files, which may hold steps without a definition. A `@playwright`
  scenario uses only `ui` steps (flows and the UI provisioning steps), an `@api` scenario only `api` steps.

### 6.1 API steps

- Preconditions reuse the provisioning steps: `a live '<product_type>' trade is created via api`,
  `a '<product_type>' trade is submitted to pending approval via api`, `a dead ...`, `a live '<product_type>' trade with
  a pending Withdrawal is created via api` (`Amendment`), `a '<product_type>' trade with a rejected Withdrawal is
  created via api` (`Creation`, `Amendment`). An API precondition says what is made, `... is created via api`; `exists`
  is the UI's word (`... exists in the blotter`).
- Lifecycle events (`POST /trades/trigger-event`) use one set of steps, the event named as its `eventType`,
  but `Withdrawal`, the portal's name, whose `eventType` is still `Cancellation`
  (`api/trade_lifecycle_event.snippet`): the data, `maker has valid data for the 'EarlyTermination' event` (also
  `invalid`, `malformed`, `duplicate`, an optional `with '<what>'`, `... on the trade stored as '<key>'`,
  `maker has data for the '<event>' event on a trade that does not exist`); the call,
  `performs the 'EarlyTermination' event via api`; the outcome, `the 'EarlyTermination' event is submitted for checker
  approval`, `... is rejected with a validation error`, `... with permission denied`, `... as not found`,
  `... with a conflict`. Data and call stay two steps, as in every API feature: the data step is where two scenarios of
  a feature differ. The word
  before `data` says what the case row holds: `valid`, `invalid` or `malformed` (the input causes the failure),
  `duplicate` (the same event again); when two scenarios would still read the same, `with '<what>'` sets them apart
  (`invalid data with 'an empty sub-trade list'`). A forbidden state, a role or a duplicate comes from a precondition
  (`a dead ...`, an earlier `has valid data` + `performs`), and the data is then `valid`.
- Every lifecycle event waits for the checker, so its success goes on after `is submitted for checker approval`:
  `checker approves the pending task`, then `the trade is booked downstream and becomes 'Dead' with all its details`
  (`Live` for an event that keeps the trade). The recording is the trade then, so this already proves its new terms.
  An early termination and a step out in full leave the trade `Live`, as it was before them: their success also asserts
  its event status (`Terminated`, `Novated`).
  The trades an event creates (Allocation, a novation) are not checked: no response names them.
  An event that only prepares the one under test: `checker approves the pending task and the trade becomes '<status>'`.
  Every event has one rejection case, with `FX_TRF` alone (a rejection does not depend on the product): `checker rejects
  the pending task`, `maker retrieves the trade`, `the trade basic status is 'Live'`, tagged `@expected#none`.
  An event that keeps the trade Live once approved also proves that nothing changed: `the original notional of the trade
  is noted` before the event, `the trade is Live with its original notional` after the rejection (`portfolio`).
- Checker tasks (`/checker/tasks`) use `api/trade_approval_rejection.snippet`, the task kind named in the step:
  `checker has valid data for withdrawal approval` (`trade creation`, `amendment`; `rejection`; a maker approving
  their own task: `maker has valid data for ... self-approval`), then `performs the approval for the request`
  (`rejection`, `bulk approval`), then `the 'withdrawal approval' request is processed successfully` or
  `the 'withdrawal self-approval' request is rejected with permission denied`.
- Shared outcomes (`api/common_api.snippet`), one vocabulary for every API, the quoted subject for the reader and the
  outcome fixing the status: `the '<subject>' [request] is|are retrieved / created / updated / approved / processed /
  executed successfully` (200); `... is|are saved / published / re-published / imported successfully` (201, a new
  resource stored); `the '<subject>' request|event is rejected with a validation error` (400),
  `... with permission denied` (403), `... as not found` (404), `... with a conflict` (409). Choose the outcome by what
  the system answers, never by a synonym ("business rule violation" is 400 in one API and 409 in another: say
  `validation error` or `conflict`). They include the status code and the strict comparison with the case's recorded
  response, so neither appears as a step of its own; no feature gets a wrapper step that only renames one of them.
- Evidence beyond the response (state, persistence, audit, rejection reason) is its own business `Then`, written only
  when the TP asks for it: `maker retrieves the trade`, then `the trade basic status is '<status>'`;
  `exactly one new audit record exists for action 'SUBMIT' on the created trade`.
- Never invent a synonym of an outcome (`should be retrieved`, `is accepted`, `fails with a business rule violation`)
  or a domain step that only renames one. An outcome the vocabulary lacks is listed as a new step, worded like its
  neighbours.

### 6.2 UI steps

- Login: `maker is logged in to the trade portal` (also `checker`, `admin`, `user`). **Role names appear only in login
  steps**; other UI steps are role-agnostic and act as the last logged-in user. The checker's turn after the maker's in
  one scenario: `maker logs out and checker logs in to the trade portal` (the maker logs out first; never a
  second `is logged in`).
- Preconditions: `a Live '<product_type>' trade exists in the blotter` (also `Draft Pending Approval`, `Dead`,
  `saved Draft`: saved and never submitted), `a '<product_type>' trade in Pending Approval status with an Amendment
  task exists in the blotter` (also `a Withdrawal task`; `multiple '<product_type>' trades in Pending Approval status
  with Withdrawal tasks exist in the blotter`), `a '<product_type>' trade with a rejected Withdrawal exists in the
  blotter` (also `Creation`, `Amendment`: the step names what was rejected). They provision through the API and
  neither log in nor navigate; they are Java steps the scenario calls directly, listed in the `ui` step index with the
  flows.
- One step = one user intent or one business-visible assertion: `creates a new '<product_type>' trade`,
  `the trade is Live`.
- Outcome wording: `submitted successfully` (into pending approval only: `the amendment is ...`; every lifecycle event
  shares `the '<event>' event is submitted successfully`, `<event>` as the portal names it: `Withdrawal`,
  `Termination`), then `the trade is pending checker approval in trade details` (without `in trade details` when
  submitted from the portal);
  `approved successfully` / `rejected successfully` (checker decision; a rejected new trade is `Rejected`, a rejected
  amendment, withdrawal or other event leaves the trade as it was, `Live`); `request is rejected with an error`
  (negative execution).

### 6.3 Where the detail goes

Actors are only `maker`, `checker`, `admin`, `user`, one label per concept within a feature. When a step starts to
name fields, values or mechanics, compress it back to a business sentence and move the specifics down:

| Detail | Home | Not in |
|---|---|---|
| Request values, IDs, amounts, dates, counterparty, dat file | case data `data/{api,ui}/<event>.json` ([test data](../test-data.md)) | steps, `Examples` columns |
| Expected response | the recording `data/api/expected/<event>/<case ID>.json` | steps, comments |
| Data that prepares a precondition | `data/setup/<name>.json` | the case data |
| Endpoint, headers, HTTP verb | API snippets and configuration | feature files |
| Selector, page or component mechanics | element repository, page / component snippets | feature files, flows |
| Why a broad sentence was chosen, what the implementer must not miss | a `# handoff:` comment (§7) | the step text |

## 7. Traceability Comments

Every generated scenario carries its trace as Gherkin comments directly above its tags; a created file also carries
one feature-level block below the description. They are for reviewers, never read by the runtime.

```gherkin
  # tp: TP-003 | ac: AC-2
  # validationTarget: a live trade is terminated early
  # observableEvidence: trade status Live and event status Terminated
  # testDataIntent: a live trade with a positive termination amount
  @ADO#positive @ADO#regression @capability#earlyTermination
  Scenario Outline: ...
```

- Feature level: `businessDomain`, `validationScope`, `source` (story and design references). Scenario level: `tp`,
  `ac`, `validationTarget`, `observableEvidence`, `testDataIntent`.
- Values come from the approved TPs; never invent TP or AC IDs, and never name artifacts (classes, snippets, endpoints,
  files, tables) in them.
- `# handoff:` is optional and temporary: one short line for the implementer, directly above the scenario's tags or
  the one step it concerns, when the Gherkin leaves real ambiguity (the case data it needs, evidence the outcome must
  include, a precondition no step provides yet, async behavior). Never payloads, SQL, code, selectors or click
  sequences; never a feature-level block. It is removed once the automation runs.

## 8. Generation Context (returned with the files)

For each layer: file path and mode (`create` / `append` / `not generated`); how `featureName`, domain and ID prefix
were derived; the TP → scenario grouping with its reason; the AC coverage matrix; any reported gap or conflict.

## 9. Review Checklist

- [ ] Every approved TP is in exactly one scenario; no scenario without a TP; every AC of the TPs is covered.
- [ ] Each scenario proves one behavior (a user journey excepted, §2 rule 1); no positive/negative mix; grouping
  follows §2 rule 2.
- [ ] Every `Then` passes the business-outcome test and claims no more than is verified.
- [ ] Product coverage is a `@capability#` Outline; negative/permission cases use one product.
- [ ] Each scenario provisions its own state; no order dependency.
- [ ] Name, path and ID prefix follow §3; IDs are unique against features and case data; no `@TC-` tags.
- [ ] Exactly one polarity and one suite tag per scenario; no suite/polarity tags at feature level.
- [ ] No implementation detail in steps; role names only in UI login steps; existing steps reused.
- [ ] Append mode added scenarios only; numbering continues the prefix.
- [ ] No created or appended file runs more cases than its layer's limit (§3.3).
- [ ] Trace comments present and sourced from approved TPs.
