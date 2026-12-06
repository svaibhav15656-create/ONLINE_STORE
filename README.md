# Order Bug Hunt

A small online-store order backend with **10 planted bugs**. Your job: reproduce each bug, find the cause, fix it, and learn the concept behind it.

Bugs are ordered easy (1-3), medium (4-7), advanced (8-10). Fix them in any order; each is independent.

## What the app does

Customers place orders for products, view and page through their orders, apply coupons, pay, cancel, and remove items from a pending order. Identity is faked with an `X-User-Id` header (no password, no token).

**Architecture:** `Controller -> Service -> Repository -> H2 (in-memory)`, with DTOs, a mapper, and a `@RestControllerAdvice` that turns exceptions into JSON errors.

**Stack:** Java 17, Spring Boot 3.2, Spring Data JPA / Hibernate, Bean Validation, H2, Maven wrapper.

**Run it:**

```
./mvnw spring-boot:run          # Windows PowerShell: .\mvnw.cmd spring-boot:run
```

- API: http://localhost:8080
- H2 console: http://localhost:8080/h2-console  (JDBC URL `jdbc:h2:mem:storedb`, user `sa`, empty password)
- Every SQL statement Hibernate runs is printed in the server console.
- The database lives in memory: **restart the app to reset all data**.

Error responses look like: `{"status":409,"message":"...","timestamp":"..."}`.

## Seed data

**Users:** 1 = Alice, 2 = Bob

| Product id | Name | Price | Stock |
|---|---|---|---|
| 1 | Laptop Stand | 49.99 | 25 |
| 2 | USB-C Cable | 9.99 | 100 |
| 3 | Mechanical Keyboard | 89.50 | 5 |
| 4 | Wireless Mouse | 24.99 | 1 |
| 5 | HD Webcam | 59.00 | 0 |

**Coupons:** `SAVE10` = 10% off, `FLAT20` = 20.00 off.

**Pricing rule:** total = (subtotal - coupon discount) + 10% tax, rounded to cents (half-up).

| Order | Owner | Status | Items (product x qty) | Total | Payment |
|---|---|---|---|---|---|
| 1 | Alice | PENDING | 1x2, 2x3 (item ids 1, 2) | 142.95 | - |
| 2 | Alice | PAID | 3x1, 2x1 (item ids 3, 4) | 109.44 | CARD |
| 3 | Bob | PAID | 1x1, 2x2 (item ids 5, 6) | 76.97 | CASH |
| 4 | Bob | PENDING | 3x1 (item id 7) | 98.45 | - |
| 5 | Alice | PENDING | 2x2 (item id 8) | 21.98 | - |
| 6 | Alice | CANCELLED | 1x1 (item id 9) | 54.99 | - |

## API and expected behavior

All order endpoints need the header `X-User-Id: <1 or 2>`.

| Endpoint | Expected behavior |
|---|---|
| `GET /api/products` | 200, list of products with current stock. |
| `POST /api/orders` | Body `{"items":[{"productId":1,"quantity":2}]}`. 201 with the new order. Stock is reduced. Not enough stock: 409 with a clear message. Unknown product: 404. Bad body: 400. |
| `GET /api/orders/{id}` | 200 with the order, its items and its payments, only if it is yours. Someone else's order: 403. Unknown id: 404. |
| `GET /api/orders?page=0&size=2` | 200, your orders only, newest first, paged (page starts at 0). |
| `POST /api/orders/{id}/cancel` | Yours only. Stock is returned, a paid card payment is refunded. Cash payments cannot be refunded online: 409 and **nothing at all changes**. Already cancelled: 409. |
| `POST /api/orders/{id}/coupon` | Body `{"code":"SAVE10"}`. Yours only, PENDING only, one coupon per order. Discount comes off the subtotal first, then tax is added. Unknown code: 404. |
| `POST /api/orders/{id}/pay` | Body `{"method":"CARD","cardLast4":"4242"}` (method is `CARD` or `CASH`). Yours only, PENDING only. Success: payment PAID, order PAID. Card ending `0000` is declined: 402, and a FAILED payment attempt is recorded on the order. |
| `DELETE /api/orders/{id}/items/{itemId}` | Yours only, PENDING only. Permanently removes the item, returns its stock, recalculates the total. The last remaining item cannot be removed (409). |

## Setup for the commands below

**PowerShell** (paste once per window). It prints `HTTP OK` for any 2xx and `HTTP <code>` plus the error body otherwise:

```powershell
$Base = "http://localhost:8080"
function Call {
  param([string]$Method, [string]$Path, [string]$User = "1", [string]$Body = $null)
  $p = @{ Method = $Method; Uri = "$Base$Path"; Headers = @{ "X-User-Id" = $User }; ContentType = "application/json" }
  if ($Body) { $p.Body = $Body }
  try   { $r = Invoke-RestMethod @p; "HTTP OK"; $r | ConvertTo-Json -Depth 8 }
  catch { "HTTP $([int]$_.Exception.Response.StatusCode)"; $_.ErrorDetails.Message }
}
```

**curl** examples use bash-style quoting (Git Bash, WSL, macOS, Linux). Add `-i` to see the exact status code. In Windows `cmd.exe`, swap the outer `'` for `"` and escape the inner quotes.

## Bug symptoms and reproduction

Restart the app before each bug unless told otherwise.

### Bug 1 - Asking for something that does not exist gives the wrong kind of error
Ask for an order that does not exist. The response says "bad request" instead of "not found".
```powershell
Call GET /api/orders/9999
```
```
curl -i http://localhost:8080/api/orders/9999 -H 'X-User-Id: 1'
```
Expected: HTTP 404. Try also an unknown coupon code on order 1.

### Bug 2 - Ordering too much gives a useless error
Order the out-of-stock webcam (product 5).
```powershell
Call POST /api/orders "1" '{"items":[{"productId":5,"quantity":1}]}'
```
```
curl -i -X POST http://localhost:8080/api/orders -H 'X-User-Id: 1' -H 'Content-Type: application/json' -d '{"items":[{"productId":5,"quantity":1}]}'
```
Expected: HTTP 409 with a message saying there is not enough stock. Also try 6 keyboards (product 3).

### Bug 3 - Alice can touch Bob's order
Cancelling and paying other people's orders is correctly refused. Now, as **Alice**, apply a coupon to **Bob's** order 4.
```powershell
Call POST /api/orders/4/cancel "1"
Call POST /api/orders/4/coupon "1" '{"code":"SAVE10"}'
```
```
curl -i -X POST http://localhost:8080/api/orders/4/cancel -H 'X-User-Id: 1'
curl -i -X POST http://localhost:8080/api/orders/4/coupon -H 'X-User-Id: 1' -H 'Content-Type: application/json' -d '{"code":"SAVE10"}'
```
Expected: both calls refused with HTTP 403.

### Bug 4 - Viewing an order crashes
View one of your own orders.
```powershell
Call GET /api/orders/1
```
```
curl -i http://localhost:8080/api/orders/1 -H 'X-User-Id: 1'
```
Expected: HTTP 200 with the order. Look at the server console too. (While this bug exists, use the list endpoint `GET /api/orders?size=10` to see order contents.)

### Bug 5 - A removed item comes back
Remove item 2 from Alice's order 1, then list her orders.
```powershell
Call DELETE /api/orders/1/items/2 "1"
Call GET "/api/orders?page=0&size=10" "1"
```
```
curl -i -X DELETE http://localhost:8080/api/orders/1/items/2 -H 'X-User-Id: 1'
curl -s 'http://localhost:8080/api/orders?page=0&size=10' -H 'X-User-Id: 1'
```
The delete response says the item is gone and the total dropped, but the list still shows the item. Running the same delete a second time succeeds again. Expected: the item is gone for good, so a second delete is refused instead of succeeding.

### Bug 6 - A failed cancellation still changes things
Look at stock, then try to cancel Bob's order 3 (paid in cash) a couple of times.
```powershell
Call GET /api/products
Call POST /api/orders/3/cancel "2"
Call POST /api/orders/3/cancel "2"
Call GET /api/products
```
```
curl -s http://localhost:8080/api/products
curl -i -X POST http://localhost:8080/api/orders/3/cancel -H 'X-User-Id: 2'
curl -i -X POST http://localhost:8080/api/orders/3/cancel -H 'X-User-Id: 2'
curl -s http://localhost:8080/api/products
```
Each cancel fails with a 409 (correct), yet product stock has gone up each time. Expected: a refused cancellation changes nothing.

### Bug 7 - The money does not add up
(a) Alice orders what seed order 1 contains. The total should be 142.95.
```powershell
Call POST /api/orders "1" '{"items":[{"productId":1,"quantity":2},{"productId":2,"quantity":3}]}'
```
```
curl -s -X POST http://localhost:8080/api/orders -H 'X-User-Id: 1' -H 'Content-Type: application/json' -d '{"items":[{"productId":1,"quantity":2},{"productId":2,"quantity":3}]}'
```
(b) Apply the 20.00-off coupon to order 1 (subtotal 129.95). By the pricing rule the total should be **120.95**.
```powershell
Call POST /api/orders/1/coupon "1" '{"code":"FLAT20"}'
```
```
curl -s -X POST http://localhost:8080/api/orders/1/coupon -H 'X-User-Id: 1' -H 'Content-Type: application/json' -d '{"code":"FLAT20"}'
```
(c) Restart, then as Bob apply `SAVE10` to order 4 (subtotal 89.50). Expected total **88.61**.

Totals are off by a cent here and there, and the flat coupon takes far less off than it should.

### Bug 8 - Listing orders is busier than it should be
List Alice's first page, with the server console in view.
```powershell
Call GET "/api/orders?page=0&size=2" "1"
```
```
curl -s 'http://localhost:8080/api/orders?page=0&size=2' -H 'X-User-Id: 1'
```
The JSON is correct, but the console fills with SELECT statements. Compare `size=1` and `size=4`. Also look at the very first SELECT: does it ask the database for only one page?

### Bug 9 - The last mouse is sold twice
Product 4 (Wireless Mouse) has stock 1. Six people try to buy it at the same instant. PowerShell script (works in Windows PowerShell 5.1 and 7; the jobs wait for a shared start time so the requests really overlap):
```powershell
$start = (Get-Date).AddSeconds(6)
$jobs = 1..6 | ForEach-Object {
  Start-Job -ScriptBlock {
    while ((Get-Date) -lt $using:start) { Start-Sleep -Milliseconds 2 }
    try { Invoke-RestMethod -Method Post -Uri "http://localhost:8080/api/orders" -Headers @{ "X-User-Id" = "1" } -ContentType "application/json" -Body '{"items":[{"productId":4,"quantity":1}]}' | ForEach-Object { "CREATED order " + $_.id } }
    catch { "REFUSED " + [int]$_.Exception.Response.StatusCode }
  }
}
$jobs | Wait-Job | Receive-Job
Call GET /api/products
```
bash version:
```
for i in 1 2 3 4 5 6; do
  curl -s -o /dev/null -w "%{http_code}\n" -X POST http://localhost:8080/api/orders -H 'X-User-Id: 1' -H 'Content-Type: application/json' -d '{"items":[{"productId":4,"quantity":1}]}' &
done; wait
curl -s http://localhost:8080/api/products
```
Expected: exactly one order succeeds and the other five are refused. You will see several succeed.

### Bug 10 - A declined payment leaves no trace
Alice pays order 1 with a card ending `0000`, then lists her orders.
```powershell
Call POST /api/orders/1/pay "1" '{"method":"CARD","cardLast4":"0000"}'
Call GET "/api/orders?page=0&size=10" "1"
```
```
curl -i -X POST http://localhost:8080/api/orders/1/pay -H 'X-User-Id: 1' -H 'Content-Type: application/json' -d '{"method":"CARD","cardLast4":"0000"}'
curl -s 'http://localhost:8080/api/orders?page=0&size=10' -H 'X-User-Id: 1'
```
The payment is refused with 402 (correct), but order 1 shows no payments at all. Expected: a FAILED payment attempt is listed on the order.
