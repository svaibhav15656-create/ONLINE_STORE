# Bonus improvements (after all 10 bugs are fixed)

1. **Tests.** Write a `@SpringBootTest` + `MockMvc` test per bug (404, 403, 409, 200 with payments), and a concurrency test for stock using an `ExecutorService` and a `CountDownLatch`.
2. **Real authentication.** Replace the `X-User-Id` header with a signed JWT (Spring Security resource server), and read the user id from the token so callers can't simply claim to be someone else.
3. **Caching.** Cache `GET /api/products` with `@Cacheable` (Caffeine) and evict it when stock changes; discuss what could go stale.
4. **Database migrations.** Replace `ddl-auto=create-drop` and `data.sql` with Flyway migrations, add proper constraints (`CHECK (stock >= 0)`, unique payment references) so the database itself rejects overselling.
5. **Idempotent payments and better errors.** Add an `Idempotency-Key` header to `/pay` so a retried request can't charge twice, and switch error bodies to RFC 7807 `ProblemDetail`.
