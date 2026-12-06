INSERT INTO users (name, email) VALUES ('Alice', 'alice@example.com');
INSERT INTO users (name, email) VALUES ('Bob', 'bob@example.com');

INSERT INTO products (name, price, stock) VALUES ('Laptop Stand', 49.99, 25);
INSERT INTO products (name, price, stock) VALUES ('USB-C Cable', 9.99, 100);
INSERT INTO products (name, price, stock) VALUES ('Mechanical Keyboard', 89.50, 5);
INSERT INTO products (name, price, stock) VALUES ('Wireless Mouse', 24.99, 1);
INSERT INTO products (name, price, stock) VALUES ('HD Webcam', 59.00, 0);

INSERT INTO coupons (code, discount_type, amount) VALUES ('SAVE10', 'PERCENT', 10.00);
INSERT INTO coupons (code, discount_type, amount) VALUES ('FLAT20', 'FIXED', 20.00);

INSERT INTO orders (user_id, status, total, coupon_code, created_at) VALUES (1, 'PENDING',   142.95, NULL, '2024-05-01 10:00:00');
INSERT INTO orders (user_id, status, total, coupon_code, created_at) VALUES (1, 'PAID',      109.44, NULL, '2024-05-02 10:00:00');
INSERT INTO orders (user_id, status, total, coupon_code, created_at) VALUES (2, 'PAID',       76.97, NULL, '2024-05-03 10:00:00');
INSERT INTO orders (user_id, status, total, coupon_code, created_at) VALUES (2, 'PENDING',    98.45, NULL, '2024-05-04 10:00:00');
INSERT INTO orders (user_id, status, total, coupon_code, created_at) VALUES (1, 'PENDING',    21.98, NULL, '2024-05-05 10:00:00');
INSERT INTO orders (user_id, status, total, coupon_code, created_at) VALUES (1, 'CANCELLED',  54.99, NULL, '2024-05-06 10:00:00');

INSERT INTO order_items (order_id, product_id, quantity, unit_price) VALUES (1, 1, 2, 49.99);
INSERT INTO order_items (order_id, product_id, quantity, unit_price) VALUES (1, 2, 3, 9.99);
INSERT INTO order_items (order_id, product_id, quantity, unit_price) VALUES (2, 3, 1, 89.50);
INSERT INTO order_items (order_id, product_id, quantity, unit_price) VALUES (2, 2, 1, 9.99);
INSERT INTO order_items (order_id, product_id, quantity, unit_price) VALUES (3, 1, 1, 49.99);
INSERT INTO order_items (order_id, product_id, quantity, unit_price) VALUES (3, 2, 2, 9.99);
INSERT INTO order_items (order_id, product_id, quantity, unit_price) VALUES (4, 3, 1, 89.50);
INSERT INTO order_items (order_id, product_id, quantity, unit_price) VALUES (5, 2, 2, 9.99);
INSERT INTO order_items (order_id, product_id, quantity, unit_price) VALUES (6, 1, 1, 49.99);

INSERT INTO payments (order_id, amount, method, status, created_at) VALUES (2, 109.44, 'CARD', 'PAID', '2024-05-02 10:05:00');
INSERT INTO payments (order_id, amount, method, status, created_at) VALUES (3,  76.97, 'CASH', 'PAID', '2024-05-03 10:05:00');
