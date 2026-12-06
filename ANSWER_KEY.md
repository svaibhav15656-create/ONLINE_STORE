# ANSWER KEY - do not open until you have tried!

Paths are relative to `src/main/java/com/example/store/`. Diffs show the minimal fix.

---

## Bug 1 - 404 returned as 400
**Root cause:** the handler for `ResourceNotFoundException` builds its response with `HttpStatus.BAD_REQUEST`.
**Where:** `exception/GlobalExceptionHandler.java`, `handleNotFound`.
```diff
 @ExceptionHandler(ResourceNotFoundException.class)
 public ResponseEntity<ApiError> handleNotFound(ResourceNotFoundException ex) {
-    return build(HttpStatus.BAD_REQUEST, ex.getMessage());
+    return build(HttpStatus.NOT_FOUND, ex.getMessage());
 }
```
**Concept - HTTP status codes are a contract.** 4xx means "you did something wrong", and each code says what. 400 = "I can't understand your request", 404 = "that thing doesn't exist".
**Analogy:** a post office that stamps "illegible address" on every returned letter, even when the address was perfect and nobody lives there. The sender can't tell whether to rewrite the address or give up.

## Bug 2 - Custom exception with no handler
**Root cause:** `InsufficientStockException` is thrown in `createOrder` but nothing handles it, so it lands in the catch-all `Exception` handler (500, generic message).
**Where:** `exception/GlobalExceptionHandler.java` (missing handler); thrown in `service/OrderService.createOrder`.
```diff
+    @ExceptionHandler(InsufficientStockException.class)
+    public ResponseEntity<ApiError> handleStock(InsufficientStockException ex) {
+        return build(HttpStatus.CONFLICT, ex.getMessage());
+    }
+
     @ExceptionHandler(Exception.class)
```
(Alternative: make `InsufficientStockException extends BusinessException`.)
**Concept - every exception you create deliberately needs a deliberate HTTP answer.** 5xx means "the server is broken"; here the client simply asked for too much.
**Analogy:** a shop assistant who answers "Sorry, something went wrong" when you ask for an item that's sold out, instead of "We're out of stock".

## Bug 3 - Missing ownership check (IDOR)
**Root cause:** `applyCoupon` never calls `checkOwner`. Cancel, pay, remove-item and get-order all do.
**Where:** `service/OrderService.applyCoupon`.
```diff
 Order order = findOrder(orderId);
+checkOwner(order, userId);
 requirePending(order);
```
**Concept - authentication vs authorization (Insecure Direct Object Reference).** Knowing *who* the caller is isn't enough; every method that touches a record must check the caller is *allowed* to touch that record. Guessable ids make it trivial to exploit.
**Analogy:** a hotel key card that opens any room if you type the room number. The card proves you're a guest, but not that it's your room.

## Bug 4 - LazyInitializationException
**Root cause:** `getOrder` has no transaction. The repository call opens and closes its own session, then the mapper touches the lazy `payments` list on a detached entity. `open-in-view=false` means nothing keeps the session open for the web layer. (The `items` are fine only because the query fetch-joins them.)
**Where:** `service/OrderService.getOrder`.
```diff
+@Transactional(readOnly = true)
 public OrderDto getOrder(Long userId, Long orderId) {
```
(Alternative: add `left join fetch o.payments` to the query. You'd hit `MultipleBagFetchException` because `items` and `payments` are both Lists, which is why the transaction is the simplest fix.)
**Concept - lazy loading needs an open session.** Hibernate loads related data only when you touch it, and it can only do that while the session (usually tied to a transaction) is open.
**Analogy:** a waiter brings your main course and promises to fetch dessert "when you ask". If the kitchen has closed by the time you ask, there's nobody to fetch it.

## Bug 5 - Missing orphanRemoval
**Root cause:** `Order.items` is the inverse (`mappedBy`) side. Removing an element from that Java list changes memory only. Without `orphanRemoval = true` Hibernate never issues the `DELETE`.
**Where:** `model/Order.java`, the `items` field.
```diff
-@OneToMany(mappedBy = "order", cascade = CascadeType.ALL)
+@OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
 private List<OrderItem> items = new ArrayList<>();
```
**Concept - cascade vs orphan removal.** `cascade` passes operations *on the parent* down to children. `orphanRemoval` says "a child removed from the parent's list no longer exists - delete it".
**Analogy:** crossing a guest off your printed party list doesn't cancel their hotel reservation. You have to tell the hotel too.

## Bug 6 - Multi-step write without @Transactional
**Root cause:** `cancelOrder` does several saves (restock each product, refund, change status). Without a transaction each `save` commits on its own, so when the refund step throws, the stock changes are already permanent.
**Where:** `service/OrderService.cancelOrder`.
```diff
+@Transactional
 public OrderSummaryDto cancelOrder(Long userId, Long orderId) {
```
A runtime exception now rolls everything back.
**Concept - atomicity (the "A" in ACID).** A group of changes either all happen or none do.
**Analogy:** a bank transfer where the money leaves account A, the system crashes, and it never arrives in account B.

## Bug 7 - Money maths
**Root cause (three mistakes in one):** (1) `double` can't represent values like 0.1 exactly; (2) `RoundingMode.DOWN` truncates instead of rounding to the nearest cent; (3) the coupon is subtracted *after* tax instead of before, so a fixed coupon doesn't also reduce the tax.
**Where:** `service/PricingService.calculateTotal`. Replace the body:
```diff
-private static final double TAX_RATE = 0.10;
+private static final BigDecimal TAX_RATE = new BigDecimal("0.10");

 public BigDecimal calculateTotal(Order order, Coupon coupon) {
-    double subtotal = 0;
+    BigDecimal subtotal = BigDecimal.ZERO;
     for (OrderItem item : order.getItems()) {
-        subtotal += item.getUnitPrice().doubleValue() * item.getQuantity();
+        subtotal = subtotal.add(item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity())));
     }
-    double total = subtotal + subtotal * TAX_RATE;
-    if (coupon != null) { ... }
-    return BigDecimal.valueOf(Math.max(total, 0)).setScale(2, RoundingMode.DOWN);
+    BigDecimal discount = discountFor(subtotal, coupon);
+    BigDecimal taxable = subtotal.subtract(discount);
+    BigDecimal tax = taxable.multiply(TAX_RATE).setScale(2, RoundingMode.HALF_UP);
+    return taxable.add(tax);
 }
+
+private BigDecimal discountFor(BigDecimal subtotal, Coupon coupon) {
+    if (coupon == null) return BigDecimal.ZERO;
+    if (coupon.getDiscountType() == DiscountType.PERCENT) {
+        return subtotal.multiply(coupon.getAmount()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
+    }
+    return coupon.getAmount().min(subtotal);   // never discount more than the subtotal
+}
```
**Concept - never use binary floating point for money; round deliberately; order of operations matters.**
**Analogy:** measuring a recipe in "about a pinch" and cutting every result's decimals off with scissors. Cents lost on each order add up. And taking the coupon off *after* tax is like asking for a discount on the bill after tipping.

## Bug 8 - N+1 queries and in-memory pagination
**Root cause:** `listMyOrders` loads *all* the user's orders (`List`), slices them in Java, then the mapper touches the lazy `items`, `product` and `payments` of each one, causing one extra query per order and per collection (1 + N). The database never sees `LIMIT`.
**Where:** `repository/OrderRepository.java`, `service/OrderService.listMyOrders`, `application.properties`.
```diff
 // OrderRepository
-List<Order> findByUserIdOrderByCreatedAtDesc(Long userId);
+Page<Order> findByUserId(Long userId, Pageable pageable);
```
```diff
 // OrderService.listMyOrders
-List<Order> all = orderRepository.findByUserIdOrderByCreatedAtDesc(userId);
-int from = Math.min(safePage * safeSize, all.size());
-int to = Math.min(from + safeSize, all.size());
-List<OrderDto> content = all.subList(from, to).stream().map(mapper::toDto).toList();
-int totalPages = (int) Math.ceil(all.size() / (double) safeSize);
-return new PageResponse<>(content, safePage, safeSize, all.size(), totalPages);
+Page<Order> result = orderRepository.findByUserId(userId,
+        PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt")));
+List<OrderDto> content = result.getContent().stream().map(mapper::toDto).toList();
+return new PageResponse<>(content, safePage, safeSize, result.getTotalElements(), result.getTotalPages());
```
Add imports `org.springframework.data.domain.Page`, `PageRequest`, `Sort`, and `org.springframework.data.domain.Pageable` in the repository.
```diff
 # application.properties
+spring.jpa.properties.hibernate.default_batch_fetch_size=20
```
Batch fetching turns "one query per order" into "one query for all orders on the page". (Don't `join fetch` a collection together with `Pageable`: Hibernate would silently paginate in memory again.)
**Concept - the N+1 problem and database-side pagination.** Let the database do filtering and paging; load related data in batches, not one row at a time.
**Analogy:** carrying every box in the warehouse to the loading dock, *then* choosing which 2 to ship. And for each box, walking back to the shelf to fetch its label.

## Bug 9 - Race condition on stock
**Root cause:** read-check-write is not atomic. Two requests both read `stock = 1`, both pass the check, both write `0`. (The 150 ms warehouse call just widens the window so you can reproduce it.)
**Where:** `service/OrderService.createOrder` and `repository/ProductRepository.java`.
Fix A (pessimistic lock):
```diff
 // ProductRepository
+@Lock(LockModeType.PESSIMISTIC_WRITE)
+@Query("select p from Product p where p.id = :id")
+Optional<Product> findByIdForUpdate(@Param("id") Long id);
```
```diff
 // OrderService.createOrder
-Product product = productRepository.findById(line.productId())
+Product product = productRepository.findByIdForUpdate(line.productId())
```
Imports: `jakarta.persistence.LockModeType`, `org.springframework.data.jpa.repository.Lock`, `Query`, `org.springframework.data.repository.query.Param`.
Fix B (optimistic lock):
```diff
 // Product.java
+@Version
+private Long version;
```
```diff
 -- data.sql: give existing rows a version
-INSERT INTO products (name, price, stock) VALUES ('Laptop Stand', 49.99, 25);
+INSERT INTO products (name, price, stock, version) VALUES ('Laptop Stand', 49.99, 25, 0);
 -- ...same for the other four products
```
and add a handler for `ObjectOptimisticLockingFailureException` returning 409 (the loser retries).
**Concept - concurrency and lost updates.** Pessimistic = lock the row up front ("I'm using this, wait"). Optimistic = don't lock, but at save time check that nobody changed it since you read it (`version`), and fail if they did.
**Analogy:** two shoppers reaching for the last concert ticket. Pessimistic: one stands at the counter and blocks the other until done. Optimistic: both take a ticket form; when handing it in, the clerk says "sorry, the ticket was just sold, please redo".

## Bug 10 - @Transactional self-invocation
**Root cause:** Spring applies `@Transactional` through a proxy wrapped around the bean. `payOrder` calls `recordFailedAttempt` with a plain `this.` call, which bypasses the proxy, so `REQUIRES_NEW` is silently ignored. The "failed attempt" row joins the outer transaction and is rolled back when `PaymentDeclinedException` is thrown.
**Where:** `service/OrderService.payOrder` / `recordFailedAttempt`.
Fix: move the method into another bean.
```java
// service/PaymentAttemptRecorder.java (new)
@Service
public class PaymentAttemptRecorder {
    private final OrderRepository orderRepository;
    private final PaymentRepository paymentRepository;

    public PaymentAttemptRecorder(OrderRepository orderRepository, PaymentRepository paymentRepository) {
        this.orderRepository = orderRepository;
        this.paymentRepository = paymentRepository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailedAttempt(Long orderId, BigDecimal amount, PaymentMethod method) {
        Order order = orderRepository.getReferenceById(orderId);
        paymentRepository.save(new Payment(order, amount, method, PaymentStatus.FAILED));
    }
}
```
```diff
 // OrderService
+private final PaymentAttemptRecorder attemptRecorder;   // add to constructor too
 ...
-recordFailedAttempt(order.getId(), order.getTotal(), request.method());
+attemptRecorder.recordFailedAttempt(order.getId(), order.getTotal(), request.method());
 ...
-@Transactional(propagation = Propagation.REQUIRES_NEW)
-public void recordFailedAttempt(...) { ... }     // delete this method
```
**Concept - Spring AOP proxies.** Annotations like `@Transactional` only work when the call passes *through the proxy*, i.e. when another bean calls you. Calls from inside the same class skip it.
**Analogy:** a company where every call goes through the receptionist, who connects you and logs it. If you shout across your own desk to a colleague in the same room, the receptionist never hears about it.
