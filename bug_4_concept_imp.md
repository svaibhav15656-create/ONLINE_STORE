NOTES: Lazy loading bug (Bug 4 - viewing an order crashes)
===========================================================

WHAT THE USER SEES
- GET /api/orders/{id} returns HTTP 500 with the vague message
  "Something went wrong".
- It happens for every order, even the user's own.
- The order LIST endpoint still works, so the data is fine.
- Expected: HTTP 200 with the order, its items and its payments.

THE BUG IN SIMPLE LANGUAGE
Think of a restaurant.
The waiter brings your main course right away and says, "I'll fetch your
dessert when you ask for it." That promise only works while the kitchen is
open. If you ask after closing time, nobody can fetch it.

In the app:
  main course        = the order and its items (loaded straight away)
  dessert            = the payments (lazy: only promised, loaded later)
  kitchen open       = the Hibernate session is open
  kitchen closes     = the session closes when the repository call returns
                       (because spring.jpa.open-in-view=false)
  asking for dessert = the mapper reading order.getPayments()

The mapper asked too late, so the app crashed.
A transaction keeps the "kitchen" open until the method finishes.

KEY TERMS
- Lazy loading : Hibernate loads related data only when you first read it.
- Session      : the connection Hibernate needs open to do that loading.
- Transaction  : what normally keeps the session open for a whole method.
- open-in-view : if true, Spring keeps the session open until the HTTP
                 response is written. Here it is false, on purpose.

WHY CREATE WORKED BUT VIEW FAILED
- createOrder runs inside one transaction, so the session stays open while
  the mapper builds the response.
- getOrder had no transaction. The session closed right after the
  repository call, before the mapper read the payments.

HOW TO RECOGNIZE THIS TYPE OF BUG
1. The error name:
   - LazyInitializationException
   - "could not initialize proxy - no Session"
   - "failed to lazily initialize a collection of role ..."
2. The symptom pattern:
   - 500 on a read with a vague message
   - the list endpoint works but the detail endpoint fails (or the reverse)
   - it fails only when one particular field is touched
   - the data in the database is fine
3. Read the server console, not the response. The generic message hides the
   real cause. The stack trace names the entity and field, for example
   PurchaseOrder.payments.
4. Ask about the failing code:
   - Is the field a lazy collection or association?
   - Is there a @Transactional on the method?
   - Which code touches the field: service, mapper or controller?
     Is that code inside the transaction?
5. Compare with a similar method that works. The difference (here, a
   transaction) is often the answer.

DEBUGGING ROUTINE
1. Reproduce the failure and read the console error.
2. Find the exact field named in the message.
3. Find the line that reads that field.
4. Check whether a session is open at that line.
5. Fix the timing: keep the session open, or load the data up front.

THE FIX (for my own reference)
- Put @Transactional(readOnly = true) on getOrder in OrderService, so the
  session stays open until the mapper finishes.
- Alternative: fetch-join the payments in the query. Not ideal here,
  because fetching two List collections at once causes a
  MultipleBagFetchException.

HOW I VERIFIED IT
- Call GET /api/orders/1 "1"  -> HTTP OK, "payments": []
- Call GET /api/orders/2 "1"  -> HTTP OK, one CARD payment of 109.44
- No LazyInitializationException in the server console.