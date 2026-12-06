# How to verify each fix

Restart the app (`./mvnw spring-boot:run`) before each check so the in-memory data is fresh. Open the H2 console at http://localhost:8080/h2-console (JDBC URL `jdbc:h2:mem:storedb`, user `sa`, empty password). The PowerShell `Call` helper is the one defined in README.md.

---

## Bug 1 - 404 returned as 400
1. `Call GET /api/orders/9999` (or `curl -i http://localhost:8080/api/orders/9999 -H 'X-User-Id: 1'`).
2. Pass: status is **404** and the message is `Order 9999 not found`. Unknown coupon (`POST /api/orders/1/coupon` with code `NOPE`) is also 404.
3. SQL log: one `select ... from orders` that returns nothing. H2 check: `SELECT COUNT(*) FROM orders WHERE id = 9999;` = 0.

## Bug 2 - Custom exception becomes a 500
1. `Call POST /api/orders "1" '{"items":[{"productId":5,"quantity":1}]}'`
2. Pass: status **409**, message `Not enough stock for HD Webcam`. Also test 6 keyboards (product 3, stock 5): 409.
3. Server console must **not** show `Unhandled exception` or a stack trace.
4. H2: `SELECT id, stock FROM products ORDER BY id;` stock values unchanged (25, 100, 5, 1, 0) and `SELECT COUNT(*) FROM orders;` still 6.

## Bug 3 - Missing ownership check
1. As Alice: `Call POST /api/orders/4/coupon "1" '{"code":"SAVE10"}'`
2. Pass: status **403**, message `You do not own order 4`.
3. H2: `SELECT id, user_id, coupon_code, total FROM orders WHERE id = 4;` gives `coupon_code = NULL`, `total = 98.45`.
4. Control: as Bob (`"2"`) the same call must still succeed (200).

## Bug 4 - Lazy collection read after the session closed
1. `Call GET /api/orders/1 "1"` returns HTTP OK with `"payments": []`.
2. `Call GET /api/orders/2 "1"` returns one payment (`CARD`, `PAID`, 109.44).
3. Pass: no `LazyInitializationException` and no `Unhandled exception` in the console.
4. SQL log: the order is loaded, then the payments are selected in the same request (`select ... from payments ... where order_id=?`).
5. H2: `SELECT * FROM payments WHERE order_id = 2;` matches what the API returned.

## Bug 5 - orphanRemoval missing
1. `Call DELETE /api/orders/1/items/2 "1"` returns one item.
2. `Call GET "/api/orders?page=0&size=10" "1"`: order 1 now shows **one** item.
3. SQL log: a `delete from order_items where id=?` statement appears after the DELETE call.
4. H2: `SELECT id, order_id FROM order_items WHERE order_id = 1;` returns only row `1`.
5. Repeat the DELETE: 409 (`An order must keep at least one item`), not 200. Stock check: `SELECT id, stock FROM products WHERE id = 2;` is 103 (item 2 was 3 cables), not 106.

## Bug 6 - Multi-step write without a transaction
1. Note stock: `SELECT id, stock FROM products ORDER BY id;` (25, 100, 5, 1, 0).
2. Twice: `Call POST /api/orders/3/cancel "2"`. Both return 409 `Cash payments must be refunded at the counter`.
3. Pass: the same SELECT still shows 25, 100, 5, 1, 0. `SELECT status FROM orders WHERE id = 3;` is `PAID`.
4. Control (happy path): `Call POST /api/orders/2/cancel "1"` returns CANCELLED. Then `SELECT status FROM payments WHERE order_id = 2;` is `REFUNDED`, product 3 stock is 6 and product 2 stock is 101.

## Bug 7 - Money maths
Pass criteria (all three):
1. New order with items `1x2, 2x3` returns `"total": 142.95`.
2. `POST /api/orders/1/coupon` with `FLAT20` returns `"total": 120.95`.
3. After a restart, Bob (`"2"`) applying `SAVE10` to order 4 returns `"total": 88.61`.
4. H2: `SELECT id, total, coupon_code FROM orders WHERE id IN (1, 4);` shows the same stored values.
5. Code check: `PricingService` contains no `double` and no `RoundingMode.DOWN` (`grep -n "double\|DOWN" src/main/java/com/example/store/service/PricingService.java` prints nothing).

## Bug 8 - N+1 queries and in-memory pagination
1. Clear the console, then `Call GET "/api/orders?page=0&size=2" "1"`.
2. Pass, part 1 (database-side paging): the first SELECT on `orders` ends with `fetch first ? rows only` (H2's flavour of LIMIT). For `page=1` it contains `offset ? rows fetch first ? rows only`. A separate `select count(...)` appears.
3. Pass, part 2 (no N+1): count the SELECTs. Roughly 5 or 6 in total, and the number stays the same for `size=1`, `size=2` and `size=4`. Items, products and payments are loaded with `... in (?, ?)` style batches.
4. The console must not print a warning mentioning `firstResult/maxResults specified with collection fetch; applying in memory`.
5. JSON check: `totalElements` is 4 and `totalPages` is 2 for `size=2`. The first order is order 6 (newest).

## Bug 9 - Stock race condition
1. Run the Bug 9 script from README.md (PowerShell or bash).
2. Pass: exactly **one** `CREATED` and five `REFUSED 409` (or five `409` lines in bash).
3. `Call GET /api/products`: product 4 stock is `0`, never negative.
4. H2: `SELECT COUNT(*) FROM order_items WHERE product_id = 4 AND order_id > 6;` returns **1**. Before the fix it returns 2 or more.
5. SQL log: with a pessimistic lock you will see `... from products p1_0 where p1_0.id=? for update`. With `@Version` you will see `update products set ... where id=? and version=?`. Run the script 3 times (restart between runs) to be confident.

## Bug 10 - @Transactional self-invocation
1. Add `logging.level.org.springframework.transaction.interceptor=TRACE` to `application.properties` and restart.
2. `Call POST /api/orders/1/pay "1" '{"method":"CARD","cardLast4":"0000"}'` returns 402 `Card was declined`.
3. Pass: `Call GET "/api/orders?page=0&size=10" "1"` shows order 1 with one payment whose `status` is `FAILED`.
4. H2: `SELECT id, order_id, status, amount FROM payments WHERE order_id = 1;` returns one `FAILED` row. `SELECT status FROM orders WHERE id = 1;` is still `PENDING`.
5. Console: you now see a `Getting transaction for [...recordFailedAttempt]` line (separate from the one for `payOrder`). Before the fix that line never appears for the inner method.
6. Control: `Call POST /api/orders/5/pay "1" '{"method":"CARD","cardLast4":"4242"}'` makes the payment `PAID` and `SELECT status FROM orders WHERE id = 5;` is `PAID`.
