# Portfolio entitlement: planned E2E cases

Status: planned, nothing implemented. Users will need an entitlement to a portfolio to view, book and change its
trades. This file lists the E2E cases for it and what is still open; delete it once the cases are feature files.

## Scope

- **By entry point, not by event.** All lifecycle events go through one request (`POST /trades/trigger-event`), so one
  event stands for them all, provided the check is made there once (question 1).
- **One product (`FX_TRF`).** The check is about the user and the portfolio, not the product.
- **API only.** What the portfolio dropdown offers in the UI is left to the frontend's unit tests.
- **The entitled side needs no new case.** The existing cases already prove it: their maker books, amends and cancels.

## Cases

"Outsider" is a user with the Maker role but no entitlement to the portfolio the maker books in. A checker cannot play
this part: they would be refused for their role, which proves nothing about the entitlement.

| # | Case | Who | Entry point | Expected | Polarity |
|---|---|---|---|---|---|
| 1 | Book a new trade in the portfolio | outsider | `POST /trades/create` | rejected | negative |
| 2 | Amend a live trade of the portfolio | outsider | `/trades/{tradeId}/update` | rejected; the trade is still Live, its values unchanged | negative |
| 3 | Trigger a lifecycle event (Cancellation) on a live trade of the portfolio | outsider | `POST /trades/trigger-event` | rejected; the trade is still Live | negative |
| 4 | Reassign a live trade to a portfolio the maker has no entitlement to | maker | `POST /trades/trigger-event` (Portfolio Reassignment) | rejected; the trade is still Live, in its old portfolio | negative |
| 5 | View the details of a trade of the portfolio | outsider | `GET /trades/{id}` | refused | negative |
| 6 | Query the blotter | outsider | `POST /blotter/trades` | the portfolio's trades are not listed | negative |
| 7 | Get the portfolios one may book in | maker | `GET /me/portfolio-entitlements/writable-portfolios` | the entitled portfolio is listed, one without entitlement is not | positive |

- Cases 1 to 3 send the same request the maker sends with success, so only the missing entitlement can refuse it.
- Cases 2 to 4 read the trade again as the maker: a refusal alone does not prove that nothing changed.
- `POST /me/portfolio-entitlements/warmup` gets no case of its own.

## Questions to confirm

1. Is the check made once in `trigger-event`, or by each event? If by each event, case 3 is needed per event.
2. Is the request really blocked, or only recorded? What does it answer: 403, or 404 (above all for viewing a trade)?
3. Which portfolio is checked: the booking portfolio, the risk portfolio or both?
4. Do the checker's approve and reject need the entitlement too? If so, add a case for each.
5. How long does a changed entitlement take to apply, and does it need the warmup?
6. Are the existing maker and checker accounts entitled to the portfolio of every product, and to the target portfolio
   of the reassignment cases? If not, existing cases fail on the day the check goes live.

## Needed before implementing

| What | For |
|---|---|
| An outsider account, and its role in `TestUser` | cases 1, 2, 3, 5, 6 |
| The request of a Portfolio Reassignment, and a portfolio the maker has no entitlement to | case 4 |
| The request of `POST /blotter/trades` | case 6 |
| A portfolio with and one without the entitlement | case 7 |

A draft of cases 1 to 5 and 7 (feature, data, steps) is in commit `b855314`, reverted since; reverting that revert
brings it back.
