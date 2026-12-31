# Grocery Tracker

An Android-only, local-first grocery price tracker. Credit-card statements show
the total at Costco or Walmart; this app keeps the item-level breakdown, so you
can answer "what did chicken cost per kg the last few times, and where was it
cheapest?"

Native Kotlin + Jetpack Compose. No account, no server, no cloud OCR.

## What it does

- **Scan or import receipt photos.** On-device ML Kit OCR reads one or more
  images (multi-photo import handles long Costco receipts). Rows are rebuilt
  from OCR fragment positions so the price column aligns with item names.
  Nothing leaves the phone.
- **Review before saving.** OCR is a draft, never a silent save. The review
  screen shows every parsed item, highlights low-confidence rows, and checks
  that items + tax reconcile with the printed receipt total.
- **Manual entry** for a whole receipt or a single quick item.
- **Canonical products.** Raw receipt names (`KS CHKN BRST`) map to a
  normalized product (`Chicken Breast`). Corrections are remembered per
  store chain and product number (when the receipt prints one), so they
  apply at every location of that chain — every Costco, not just one —
  even if OCR garbles the name; the same number at another chain never
  matches. Store + receipt-name matching is the fallback.
  In the review screen, each item also has two override options: apply the
  product/category to **all existing items** with that product, and/or
  remember it for **all future items** read in as that product, from any
  store or receipt wording. A store-specific correction still wins over
  the global product rule.
- **Honest unit prices.** Quantity + unit (each/kg/lb/L) are stored with every
  line, so price history compares $/kg, not just pack totals. The review
  screen has a regular price-per-unit field ($/kg, $/lb, …) kept in sync
  with the gross line total both ways, and switching an item between kg and lb converts
  quantity and price so the total holds. History always normalizes weight
  to $/kg (1 kg = 2.20462 lb), so kg and lb purchases of a product form
  one comparable series.
- **Categories and stores on every item** — Meat, Produce, Dairy & Eggs,
  Bakery, Pantry, Frozen, Beverages, Snacks, Household, Personal Care, Other,
  plus any custom category you save. Lists filter by store/category and sort
  by date, total, spend, latest unit price, or price change.
- **Dashboard home page** with Week / Month / Year / All filters: total spent,
  trips, average trip, change vs. the previous period, a spending-over-time
  bar chart, category and store breakdowns, top products, recent price
  increases, and recent receipts.
- **Gross vs. final price.** Each item records the printed (regular)
  price, any linked discount, and the final amount paid. Coupon lines
  that reference a product number (Costco's `0000390243 / 137959 5.00-`)
  fold into that item instead of becoming separate Discount rows;
  unlinked discounts stay as negative rows so totals reconcile.
  Dashboard, category, and store totals use final paid.
- **Duplicate lines.** When two lines on one receipt share a product
  number and unit, the review screen offers to merge the later line into
  the earlier one (quantity, gross, discount, and final sum; the duplicate
  row is removed). If the later line is a discount line, quantity and
  gross stay unchanged and only the target's discount and final update. Nothing merges automatically: the offer shows a
  preview, asks for confirmation when the rows differ in name, category,
  or unit price, can be dismissed with Keep separate, and can be undone
  before saving.
- **Product price history**: search "chicken" for every purchase, latest /
  lowest / average unit price, best store so far, and a unit-price chart.
  History defaults to **regular price**, with a Sale price toggle showing
  final paid unit prices — so a "sale" can be checked against the regular
  trend. Price-increase detection uses regular price.
- **Export / import.** Export CSV (one row per item) or a JSON backup, and
  import a JSON backup on another device. Import previews the backup, then
  merges by receipt ID — receipts already present are kept as they are, so
  importing the same backup twice adds nothing. Remembered name corrections
  and custom categories merge too. Receipt photos are not part of the JSON
  backup, so imported receipts arrive without photos. Data otherwise lives
  only on the phone, in the app's private storage, with receipt photos
  copied alongside; there is no account or sync.

## Design decisions

| Decision | Choice | Why |
|---|---|---|
| Platform | Android-only native Kotlin | The primary user is on Android; best camera/OCR access, simplest maintenance, APK distribution via GitHub. iOS would be a second app (or a Flutter rewrite) and only makes sense with a real second user — and shared household data would need a sync backend either way. |
| OCR | ML Kit Text Recognition, on-device | Free, offline, private. Cloud document OCR parses better but costs per page, sends receipt images off-device, and needs a backend to hold the API key safely. |
| Parsing | Store-aware rules (Costco/Walmart) + generic fallback | Leading item numbers, coupon lines, weight detail lines (`1.440 kg @ 13.00/kg`), quantity lines (`2 @ 3.99`), and tax-code letters are handled explicitly; anything uncertain is flagged for review instead of guessed. |
| Money | Integer cents everywhere | No floating-point drift in totals or reconciliation. |
| Storage | Single JSON document + copied receipt images | Plain, inspectable, and the export format is the storage format. A later move to Room/SQLite can import it without loss. |
| Tax | Kept separate from item totals | Category/product totals stay pre-tax and comparable; the dashboard shows tax separately. |

## Project layout

```
app/src/main/java/com/ehmarquez/grocerytracker/
  MainActivity.kt    App shell, Add screen, OCR flow, receipt review/edit
  Screens.kt         Dashboard, receipts, items, product detail, charts
  ReceiptParser.kt   OCR text -> draft receipt (pure Kotlin, unit-tested)
  OcrLayout.kt       OCR fragments -> aligned receipt rows (unit-tested)
  Models.kt          Receipt / LineItem / categories / money helpers
  Repository.kt      Local JSON persistence, CSV/JSON export, backup parsing
  DataMerge.kt       Import merge rules (pure Kotlin, unit-tested)
app/src/test/...     Parser and merge tests (Costco, Walmart, aliases, import)
```

## Building

GitHub Actions (`.github/workflows/build.yml`) runs the unit tests and builds
a debug APK on every push to `main`; download the `app-debug` artifact from
the run. Locally, open the project in Android Studio or run
`gradle assembleDebug` with JDK 17.

### Consistent debug signing (optional)

Each CI run otherwise signs with a throwaway debug key, so a new APK may not
install over the previous one. To make builds update in place, generate a
keystore once, then add these repository secrets (never commit the keystore
or passwords):

- `DEBUG_KEYSTORE_BASE64` — `base64 -w0 debug.keystore`
- `DEBUG_KEYSTORE_PASSWORD`
- `DEBUG_KEY_ALIAS`
- `DEBUG_KEY_PASSWORD`

The workflow restores the keystore only when the secret exists; forks and
pull requests do not receive repository secrets. The first build signed with
the new key needs one uninstall of the old version.

## Roadmap ideas

- Document-scanner capture (edge detection / dewarp) for better OCR.
- Duplicate-receipt detection (same store/date/total).
- Shopping list with last-known prices and estimated total.
- Price alerts when a staple jumps.
- Optional household sync (would need a backend + accounts).
- Review/edit: pinned receipt-photo strip (starts on, drag to resize, toggle in title), tap photo for full-screen pinch-zoom viewer, sticky save bar with reconciliation, jump chips to sections/flagged rows, collapsible item cards (flagged rows start expanded). Android back navigates within the app (draft → detail → Dashboard) instead of exiting.
